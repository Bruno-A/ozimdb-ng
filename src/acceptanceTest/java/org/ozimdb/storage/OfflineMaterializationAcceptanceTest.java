package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves explicit-binding offline materialization (ticket 24, closing the
 * ticket-17 deferred offline half) through {@code OfflineHistory.materialize}
 * in a child JVM: identity and cycles are preserved, migration executes the
 * supplied upcasters, and every missing capability fails all-or-nothing while
 * raw reconstruction of the same target keeps working.
 */
class OfflineMaterializationAcceptanceTest {

    @TempDir
    static Path workspace;

    private static Map<IntegrityMode, Path> databases;

    @BeforeAll
    static void buildDatabases() throws Exception {
        ApplicationFixtureModes.runAll(
                workspace,
                workspace.resolve("built"),
                (space, directory, options) -> runOffline(space, directory, options),
                "scenario=build");
        databases = new EnumMap<>(IntegrityMode.class);
        for (IntegrityMode mode : IntegrityModes.ALL) {
            databases.put(mode, workspace.resolve("built").resolve(mode.name()));
        }
    }

    @Test
    void materializationPreservesIdentityCyclesAndValuesInEveryMode() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            ModulePathProcess.Result result = materialize(databases.get(mode), mode, "tx=7", "ok");
            assertEquals("reconstructed", result.property("raw.outcome"), mode + ":\n" + result.output());
            assertEquals("materialized", result.property("mat.outcome"), mode + ":\n" + result.output());
            assertEquals("8", result.property("mat.objects.count"), mode.name());
            assertEquals("A0", result.property("mat.person1.name"), mode.name());
            assertEquals("1", result.property("mat.person1.age"), mode.name());
            assertEquals("lk", result.property("mat.link.label"), mode.name());
            assertEquals("true", result.property("mat.link.self"),
                    "The self-cycle closes on one shell in " + mode);
            assertEquals("true", result.property("mat.link.friendSame"), mode.name());
            assertEquals("true", result.property("mat.holder.shared0"), mode.name());
            assertEquals("true", result.property("mat.holder.shared1"), mode.name());
            assertEquals("2", result.property("mat.holder.peopleSize"), mode.name());
            assertEquals("9", result.property("mat.counter.value"),
                    "The supplied upcaster migrates the stored v1 counter in " + mode);
            assertEquals("1", result.property("mat.counter.upcasterExecutions"),
                    "The upcaster runs once per object in " + mode);
            assertEquals("true", result.property("mat.types.flag"), mode.name());
            assertEquals("-42", result.property("mat.types.num"), mode.name());
            assertEquals("Z", result.property("mat.types.letter"), mode.name());
            assertEquals("GREEN", result.property("mat.types.shade"), mode.name());
            assertEquals("2599", result.property("mat.types.money"), mode.name());
            assertEquals("[a, b, c]", result.property("mat.types.tags"),
                    "Sets store in canonical order regardless of insertion order in " + mode);
            assertEquals("Optional[v]", result.property("mat.types.maybe"), mode.name());
            assertEquals("true", result.property("mat.types.emptyEmpty"), mode.name());
            assertEquals("[3, 1, 2]", result.property("mat.types.numbers"), mode.name());
            assertEquals("true", result.property("mat.types.preciseNaN"), mode.name());
            assertEquals("r0", result.property("mat.rec.name"), mode.name());
            assertEquals("7", result.property("mat.rec.age"), mode.name());
            assertEquals("b0", result.property("mat.boom.label"), mode.name());
        }
    }

    @Test
    void earlierTargetMaterializesAgainstItsOwnCatalog() throws Exception {
        ModulePathProcess.Result result = materialize(
                databases.get(IntegrityMode.HASH_CHAIN), IntegrityMode.HASH_CHAIN, "tx=2", "okEarly");
        assertEquals("materialized", result.property("mat.outcome"), result.output());
        assertEquals("4", result.property("mat.objects.count"), result.output());
        assertEquals("1", result.property("mat.person1.age"), result.output());
        assertEquals("true", result.property("mat.link.self"), result.output());
        assertEquals("true", result.property("mat.holder.shared0"), result.output());
    }

    @Test
    void genesisMaterializesEmptyWithoutBindings() throws Exception {
        ModulePathProcess.Result result = materialize(
                databases.get(IntegrityMode.HASH_CHAIN), IntegrityMode.HASH_CHAIN, "tx=0", "noBindings");
        assertEquals("materialized", result.property("mat.outcome"), result.output());
        assertEquals("0", result.property("mat.objects.count"), result.output());
    }

    @Test
    void missingUpcasterFailsMaterializationWhileRawSurvives() throws Exception {
        ModulePathProcess.Result result = materialize(
                databases.get(IntegrityMode.HASH_CHAIN), IntegrityMode.HASH_CHAIN, "tx=7", "noUpcaster");
        assertEquals("reconstructed", result.property("raw.outcome"), result.output());
        assertEquals("failed", result.property("mat.outcome"), result.output());
        assertEquals("UPCASTER_MISSING", result.property("mat.code"), result.output());
        assertEquals("5", result.property("mat.oid"), result.output());
        assertEquals("104", result.property("mat.classId"), result.output());
        assertEquals("1", result.property("mat.sourceVersion"), result.output());
        assertEquals("2", result.property("mat.targetVersion"), result.output());
        assertEquals("counter-1-2", result.property("mat.upcasterId"), result.output());
    }

    @Test
    void missingBindingFailsClassUnavailable() throws Exception {
        ModulePathProcess.Result result = materialize(
                databases.get(IntegrityMode.HASH_CHAIN), IntegrityMode.HASH_CHAIN, "tx=7", "noBindings");
        assertEquals("reconstructed", result.property("raw.outcome"), result.output());
        assertEquals("CLASS_UNAVAILABLE", result.property("mat.code"), result.output());
        assertEquals("1", result.property("mat.oid"), result.output());
        assertEquals("101", result.property("mat.classId"), result.output());
    }

    @Test
    void incompleteAndMispinnedBindingsFailAtomically() throws Exception {
        Path database = databases.get(IntegrityMode.HASH_CHAIN);
        ModulePathProcess.Result missingField = materialize(database, IntegrityMode.HASH_CHAIN, "tx=7", "missingField");
        assertEquals("INVALID_SCHEMA_DEFINITION", missingField.property("mat.code"), missingField.output());
        assertEquals("101", missingField.property("mat.classId"), missingField.output());
        assertEquals("2", missingField.property("mat.fieldId"), missingField.output());

        ModulePathProcess.Result wrongTarget = materialize(database, IntegrityMode.HASH_CHAIN, "tx=7", "wrongTarget");
        assertEquals("SCHEMA_VERSION_CONFLICT", wrongTarget.property("mat.code"), wrongTarget.output());
        assertEquals("101", wrongTarget.property("mat.classId"), wrongTarget.output());
        assertEquals("1", wrongTarget.property("mat.sourceVersion"), wrongTarget.output());
        assertEquals("99", wrongTarget.property("mat.targetVersion"), wrongTarget.output());
    }

    @Test
    void missingAndMismatchedAdaptersFail() throws Exception {
        Path database = databases.get(IntegrityMode.HASH_CHAIN);
        ModulePathProcess.Result missing = materialize(database, IntegrityMode.HASH_CHAIN, "tx=7", "adapterMissing");
        assertEquals("ADAPTER_UNAVAILABLE", missing.property("mat.code"), missing.output());
        assertEquals("105", missing.property("mat.classId"), missing.output());
        assertEquals("19", missing.property("mat.fieldId"), missing.output());

        ModulePathProcess.Result wrongVersion =
                materialize(database, IntegrityMode.HASH_CHAIN, "tx=7", "adapterWrongVersion");
        assertEquals("ADAPTER_VERSION_MISMATCH", wrongVersion.property("mat.code"), wrongVersion.output());
        assertEquals("105", wrongVersion.property("mat.classId"), wrongVersion.output());
        assertEquals("19", wrongVersion.property("mat.fieldId"), wrongVersion.output());
    }

    @Test
    void finalPojoFieldAndConstructorRejectionFailAllOrNothing() throws Exception {
        Path database = databases.get(IntegrityMode.HASH_CHAIN);
        ModulePathProcess.Result finalField = materialize(database, IntegrityMode.HASH_CHAIN, "tx=7", "finalField");
        assertEquals("reconstructed", finalField.property("raw.outcome"), finalField.output());
        assertEquals("FINAL_POJO_FIELD_UNSUPPORTED", finalField.property("mat.code"), finalField.output());
        assertEquals("101", finalField.property("mat.classId"), finalField.output());
        assertEquals("1", finalField.property("mat.fieldId"), finalField.output());

        ModulePathProcess.Result boom = materialize(database, IntegrityMode.HASH_CHAIN, "tx=7", "boom");
        assertEquals("reconstructed", boom.property("raw.outcome"), boom.output());
        assertEquals("failed", boom.property("mat.outcome"), boom.output());
        assertEquals("CONSTRUCTOR_REJECTED", boom.property("mat.code"), boom.output());
        assertEquals("107", boom.property("mat.classId"), boom.output());
    }

    @Test
    void windowsReadOnlyMaterializationSucceedsWithoutTouchingTheSource() throws Exception {
        // Ticket 26: the Windows read-only exception, proven under a faked
        // os.name in a child JVM on this Linux host. This exercises the
        // preflight code path; it is not real Windows execution evidence.
        Path database = copyOf("windows-materialize", databases.get(IntegrityMode.HASH_CHAIN));
        Map<String, String> before = snapshot(database);
        ModulePathProcess.Result result = ClassPathFixture.run(
                workspace,
                "offline-history",
                OfflineHistoryFixtureSources.mainClass(),
                OfflineHistoryFixtureSources::sources,
                database,
                List.of("-Dos.name=Windows 11"),
                "scenario=materialize",
                "mode=" + IntegrityMode.HASH_CHAIN.name(),
                "tx=7",
                "variant=ok");
        assertEquals("materialized", result.property("mat.outcome"), result.output());
        assertEquals("8", result.property("mat.objects.count"), result.output());
        assertEquals(before, snapshot(database),
                "Windows read-only materialization modifies nothing and claims no durability");
    }

    private static Path copyOf(String name, Path source) throws IOException {
        Path target = workspace.resolve("cases").resolve(name).resolve("database");
        Files.createDirectories(target.getParent());
        try (var stream = Files.walk(source)) {
            for (Path file : stream.toList()) {
                Path destination = target.resolve(source.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(destination);
                } else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(file, destination);
                }
            }
        }
        return target;
    }

    private static Map<String, String> snapshot(Path database) throws IOException {
        Map<String, String> files = new java.util.TreeMap<>();
        try (var stream = Files.walk(database)) {
            for (Path file : stream.filter(Files::isRegularFile).toList()) {
                files.put(
                        database.relativize(file).toString().replace('\\', '/'),
                        LogBytes.hex(LogBytes.sha256(Files.readAllBytes(file))));
            }
        }
        return files;
    }

    private static ModulePathProcess.Result materialize(
            Path database, IntegrityMode mode, String targetOption, String variant) throws Exception {
        return runOffline(
                workspace,
                database,
                "scenario=materialize",
                "mode=" + mode.name(),
                targetOption,
                "variant=" + variant);
    }

    private static ModulePathProcess.Result runOffline(Path space, Path directory, String... options) {
        List<String> arguments = new ArrayList<>(List.of(options));
        return ClassPathFixture.run(
                space,
                "offline-history",
                OfflineHistoryFixtureSources.mainClass(),
                OfflineHistoryFixtureSources::sources,
                directory,
                arguments.toArray(new String[0]));
    }
}
