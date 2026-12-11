package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.module.ModuleDescriptor;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Proves that the test-support contracts stay out of the public API.
 *
 * <p>The fault-driver contracts are test infrastructure. They may be used by
 * tests, they may not become part of the compatibility surface, and no
 * production module may depend on them.</p>
 */
class TestSupportIsolationAcceptanceTest {

    private static final List<String> PRODUCTION_MODULES = List.of(
            "ozimdb.api",
            "ozimdb.internal.schema",
            "ozimdb.internal.storage",
            "ozimdb.internal.query",
            "ozimdb.internal.history",
            "ozimdb.internal.crypto",
            "ozimdb.internal.engine",
            "ozimdb",
            "ozimdb.cli");

    private static final List<String> FAULT_EVENTS = List.of(
            "BEFORE_WRITE",
            "AFTER_PARTIAL_WRITE",
            "AFTER_FULL_WRITE",
            "BEFORE_TRUNCATE",
            "AFTER_PARTIAL_TRUNCATE",
            "AFTER_FULL_TRUNCATE",
            "BEFORE_FORCE",
            "FORCE_FAILED",
            "AFTER_FORCE",
            "BEFORE_ATOMIC_MOVE",
            "ATOMIC_MOVE_FAILED",
            "AFTER_ATOMIC_MOVE",
            "BEFORE_DIRECTORY_SYNC",
            "DIRECTORY_SYNC_FAILED",
            "AFTER_DIRECTORY_SYNC",
            "BEFORE_COMMIT_PUBLICATION",
            "AFTER_COMMIT_PUBLICATION",
            "BEFORE_LOCK_RELEASE",
            "AFTER_LOCK_RELEASE",
            "BEFORE_READ");

    @Test
    void noProductionModuleDependsOnTheTestSupportModule() {
        for (String moduleName : PRODUCTION_MODULES) {
            ModuleDescriptor descriptor = NamedModules.descriptor(moduleName);
            assertFalse(descriptor.requires().stream()
                            .anyMatch(requirement -> requirement.name().equals("ozimdb.test.support")),
                    moduleName + " must not depend on the test-support module");
            assertFalse(descriptor.exports().stream()
                            .anyMatch(export -> export.source().startsWith("org.ozim.db.test.support")),
                    moduleName + " must not export test-support packages");
        }
    }

    @Test
    void theTestSupportModuleReadsOnlyTheApiAndTheDurableStorageSeam() {
        ModuleDescriptor descriptor = NamedModules.descriptor("ozimdb.test.support");
        List<String> required = descriptor.requires().stream()
                .map(ModuleDescriptor.Requires::name)
                .sorted()
                .toList();

        assertEquals(
                List.of("java.base", "ozimdb.api", "ozimdb.internal.storage"),
                required,
                "the fault driver decorates the production seam, and the dependency is one-way");
    }

    @Test
    void thePublicApiManifestContainsNoTestSupportType() throws IOException {
        String manifest = Files.readString(evidenceDirectory().resolve("api-manifest.json"));

        assertFalse(manifest.contains("org.ozim.db.test.support"),
                "the public API manifest must not mention test-support types");
        assertFalse(manifest.contains("org.ozim.db.api.internal"),
                "the public API manifest must not mention the internal bootstrap package");
    }

    @Test
    void theFaultDriverContractCoversEveryDurableBoundary() {
        List<String> events = enumConstants("org.ozim.db.test.support.fault.FaultEvent");

        assertEquals(FAULT_EVENTS.size(), events.size(),
                "the fault driver must cover every boundary of the crash-test matrix: " + events);
        assertTrue(events.containsAll(FAULT_EVENTS),
                "the fault driver must cover every boundary of the crash-test matrix: " + events);
    }

    @Test
    void theInjectionModesAreTheAcceptedOnes() {
        List<String> modes = enumConstants("org.ozim.db.test.support.fault.InjectionMode");

        assertEquals(List.of("BEFORE", "AFTER", "PARTIAL", "CRASH"), modes,
                "the fault driver must expose the accepted injection modes");
    }

    @Test
    void theVisibleAndDurableStatesAreDistinct() {
        List<String> visible = enumConstants("org.ozim.db.test.support.fault.VisibleState");
        List<String> durable = enumConstants("org.ozim.db.test.support.fault.DurableState");

        assertTrue(visible.contains("PARTIAL") && visible.contains("COMPLETE"), visible.toString());
        assertTrue(durable.contains("UNCHANGED_OR_COMPLETE"),
                "a boundary may permit more than one durable image: " + durable);
        assertFalse(visible.equals(durable), "the visible state and the durable state stay distinct");
    }

    private static List<String> enumConstants(String className) {
        Path artifact = NamedModules.artifact("ozimdb-test-support");
        try (URLClassLoader loader = new URLClassLoader(
                new URL[] {artifact.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            Class<?> type = Class.forName(className, false, loader);
            Object[] constants = type.getEnumConstants();
            return Arrays.stream(constants)
                    .map(constant -> ((Enum<?>) constant).name())
                    .toList();
        } catch (ClassNotFoundException | IOException exception) {
            throw new AssertionError("Cannot inspect the test-support contract " + className, exception);
        }
    }

    private static Path evidenceDirectory() {
        return Path.of(System.getProperty("ozimdb.evidenceDirectory", "build/evidence"));
    }
}
