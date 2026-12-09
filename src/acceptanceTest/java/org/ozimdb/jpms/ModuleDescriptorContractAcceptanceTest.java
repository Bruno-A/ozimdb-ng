package org.ozimdb.jpms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.module.ModuleDescriptor;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.ozimdb.buildsupport.NamedModules;

/**
 * Proves that the module graph matches the accepted JPMS contract exactly.
 *
 * <p>The accepted contract fixes the exported packages, the qualified internal
 * export, the single service use and provide, and the non-exporting aggregate.
 * A descriptor that drifts from that contract is a compatibility break even when
 * every type still compiles.</p>
 */
class ModuleDescriptorContractAcceptanceTest {

    private static final List<String> PUBLIC_PACKAGES = List.of(
            "org.ozim.db.api",
            "org.ozim.db.api.config",
            "org.ozim.db.api.query",
            "org.ozim.db.api.schema",
            "org.ozim.db.api.adapter",
            "org.ozim.db.api.index",
            "org.ozim.db.api.integrity",
            "org.ozim.db.api.history",
            "org.ozim.db.api.exception");

    @Test
    void apiExportsExactlyTheAcceptedPublicPackages() {
        ModuleDescriptor descriptor = NamedModules.descriptor("ozimdb.api");
        Set<String> exported = new TreeSet<>();
        descriptor.exports().stream()
                .filter(export -> export.targets().isEmpty())
                .forEach(export -> exported.add(export.source()));

        assertEquals(new TreeSet<>(PUBLIC_PACKAGES), exported,
                "ozimdb.api must export exactly the accepted public packages");
        for (ModuleDescriptor.Exports export : descriptor.exports()) {
            if (export.targets().isEmpty()) {
                continue;
            }
            assertEquals("org.ozim.db.api.internal", export.source(),
                    "only the internal bootstrap package may be qualified-exported");
            assertEquals(Set.of("ozimdb.internal.engine"), export.targets(),
                    "the internal bootstrap package must be qualified-exported to the engine only");
        }
    }

    @Test
    void apiRequiresOnlyJavaBase() {
        ModuleDescriptor descriptor = NamedModules.descriptor("ozimdb.api");
        List<String> required = descriptor.requires().stream()
                .map(ModuleDescriptor.Requires::name)
                .sorted()
                .toList();

        assertEquals(List.of("java.base"), required, "ozimdb.api must require only java.base");
    }

    @Test
    void internalApiPackageIsQualifiedExportedToTheEngineOnly() {
        ModuleDescriptor descriptor = NamedModules.descriptor("ozimdb.api");
        ModuleDescriptor.Exports internal = descriptor.exports().stream()
                .filter(export -> export.source().equals("org.ozim.db.api.internal"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("ozimdb.api must export the internal bootstrap package"));

        assertEquals(Set.of("ozimdb.internal.engine"), internal.targets(),
                "the internal bootstrap package must be qualified-exported to the engine only");
    }

    @Test
    void apiDeclaresTheSoleEngineProviderUse() {
        ModuleDescriptor descriptor = NamedModules.descriptor("ozimdb.api");

        assertEquals(List.of("org.ozim.db.api.internal.EngineProvider"), descriptor.uses().stream().sorted().toList(),
                "ozimdb.api must use exactly the engine provider service");
    }

    @Test
    void engineProvidesTheSoleEngineProvider() {
        ModuleDescriptor descriptor = NamedModules.descriptor("ozimdb.internal.engine");
        List<ModuleDescriptor.Provides> provides = descriptor.provides().stream().sorted(
                java.util.Comparator.comparing(ModuleDescriptor.Provides::service)).toList();

        assertEquals(1, provides.size(), "the engine must provide exactly one service");
        assertEquals("org.ozim.db.api.internal.EngineProvider", provides.get(0).service());
        assertEquals(List.of("org.ozim.db.internal.engine.EngineProviderImpl"),
                provides.get(0).providers().stream().sorted().toList());
    }

    @Test
    void theModuleGraphDeclaresExactlyOneUseAndOneProvide() {
        int uses = 0;
        int provides = 0;
        for (String moduleName : NamedModules.projectModules().values()) {
            ModuleDescriptor descriptor = NamedModules.descriptor(moduleName);
            uses += descriptor.uses().size();
            provides += descriptor.provides().size();
        }

        assertEquals(1, uses, "exactly one service use may exist across the module graph");
        assertEquals(1, provides, "exactly one service provide may exist across the module graph");
    }

    @Test
    void aggregateExportsNothingAndRequiresTheApiTransitively() {
        ModuleDescriptor descriptor = NamedModules.descriptor("ozimdb");

        assertTrue(descriptor.exports().isEmpty(), "the aggregate module must export nothing");
        assertTrue(descriptor.opens().isEmpty(), "the aggregate module must not open anything");
        ModuleDescriptor.Requires api = descriptor.requires().stream()
                .filter(requirement -> requirement.name().equals("ozimdb.api"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("the aggregate module must require ozimdb.api"));
        assertTrue(api.modifiers().contains(ModuleDescriptor.Requires.Modifier.TRANSITIVE),
                "the aggregate module must require ozimdb.api transitively");
        assertTrue(descriptor.requires().stream()
                        .anyMatch(requirement -> requirement.name().equals("ozimdb.internal.engine")),
                "the aggregate module must require the engine");
    }

    @Test
    void internalModulesExportOnlyTheAcceptedQualifiedPackages() {
        for (String moduleName : List.of("ozimdb.internal.query", "ozimdb.internal.history")) {
            ModuleDescriptor descriptor = NamedModules.descriptor(moduleName);
            assertTrue(descriptor.exports().isEmpty(), moduleName + " must export nothing");
            assertTrue(descriptor.uses().isEmpty(), moduleName + " must not use a service");
            assertTrue(descriptor.provides().isEmpty(), moduleName + " must not provide a service");
        }

        ModuleDescriptor storage = NamedModules.descriptor("ozimdb.internal.storage");
        assertEquals(3, storage.exports().size(), "the storage module must export exactly three packages");
        assertEquals(
                Set.of("ozimdb.internal.engine", "ozimdb.test.support"),
                exportTargets(storage, "org.ozim.db.internal.storage.seam"),
                "the durable-storage seam is implemented by the engine and decorated by the fault driver");
        assertEquals(
                Set.of("ozimdb.internal.engine"),
                exportTargets(storage, "org.ozim.db.internal.storage.log"),
                "the version-1 mutation log is readable by the engine only");
        assertEquals(
                Set.of("ozimdb.internal.engine"),
                exportTargets(storage, "org.ozim.db.internal.storage.publication"),
                "the checkpoint and Manifest envelopes are composed by the engine only");
        assertTrue(storage.uses().isEmpty(), "the storage module must not use a service");
        assertTrue(storage.provides().isEmpty(), "the storage module must not provide a service");

        ModuleDescriptor engine = NamedModules.descriptor("ozimdb.internal.engine");
        assertTrue(engine.exports().isEmpty(), "the engine exports nothing");
        assertTrue(engine.uses().isEmpty(), "the engine must not use a service");
        assertEquals(1, engine.provides().size(), "the engine provides the sole engine provider");

        ModuleDescriptor crypto = NamedModules.descriptor("ozimdb.internal.crypto");
        assertEquals(1, crypto.exports().size(), "the crypto module must export exactly one package");
        assertEquals(
                Set.of("ozimdb.internal.engine"),
                exportTargets(crypto, "org.ozim.db.internal.crypto.integrity"),
                "the integrity primitives are composed by the engine only");
        assertTrue(crypto.uses().isEmpty(), "the crypto module must not use a service");
        assertTrue(crypto.provides().isEmpty(), "the crypto module must not provide a service");

        ModuleDescriptor schema = NamedModules.descriptor("ozimdb.internal.schema");
        assertEquals(3, schema.exports().size(), "the schema module must export exactly three packages");
        assertEquals(
                Set.of("ozimdb.internal.engine"),
                exportTargets(schema, "org.ozim.db.internal.schema.accessor"),
                "the accessor package must be qualified-exported to the engine only");
        assertEquals(
                Set.of("ozimdb.internal.engine"),
                exportTargets(schema, "org.ozim.db.internal.schema.codec"),
                "the scalar schema and value codec is composed by the engine only");
        assertEquals(
                Set.of("ozimdb.internal.engine"),
                exportTargets(schema, "org.ozim.db.internal.schema.runtime"),
                "the scalar runtime binding and hydration surface is composed by the engine only");
    }

    private static Set<String> exportTargets(ModuleDescriptor descriptor, String source) {
        return descriptor.exports().stream()
                .filter(export -> export.source().equals(source))
                .findFirst()
                .map(ModuleDescriptor.Exports::targets)
                .orElseThrow(() -> new AssertionError("Missing export " + source + " in " + descriptor.name()));
    }

    @Test
    void noLibraryModuleDeclaresOpens() {
        for (String moduleName : List.of(
                "ozimdb.api",
                "ozimdb.internal.schema",
                "ozimdb.internal.storage",
                "ozimdb.internal.query",
                "ozimdb.internal.history",
                "ozimdb.internal.crypto",
                "ozimdb.internal.engine",
                "ozimdb",
                "ozimdb.cli",
                "ozimdb.test.support")) {
            ModuleDescriptor descriptor = NamedModules.descriptor(moduleName);
            assertFalse(descriptor.isOpen(), moduleName + " must not be an open module");
            assertTrue(descriptor.opens().isEmpty(),
                    moduleName + " must not declare an opens directive; openings are mediated by the API");
        }
    }

    @Test
    void theExampleApplicationOpensOnlyToTheApiModule() {
        ModuleDescriptor descriptor = NamedModules.descriptor("ozimdb.examples");

        for (ModuleDescriptor.Opens opens : descriptor.opens()) {
            assertEquals(Set.of("ozimdb.api"), opens.targets(),
                    "an example application may open only to the API module");
            assertFalse(opens.isQualified() && opens.targets().isEmpty(),
                    "an example application opening must stay qualified to ozimdb.api");
        }
    }

    @Test
    void internalModulesRequireOnlyTheApi() {
        for (String moduleName : List.of(
                "ozimdb.internal.storage",
                "ozimdb.internal.query",
                "ozimdb.internal.history",
                "ozimdb.internal.crypto",
                "ozimdb.internal.schema")) {
            ModuleDescriptor descriptor = NamedModules.descriptor(moduleName);
            List<String> required = descriptor.requires().stream()
                    .map(ModuleDescriptor.Requires::name)
                    .sorted()
                    .toList();
            assertEquals(List.of("java.base", "ozimdb.api"), required,
                    moduleName + " must require only ozimdb.api besides the implicit java.base");
        }
    }
}
