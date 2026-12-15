package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves OID-preserving State Restore (ticket 25) through {@code OfflineHistory}
 * in a child JVM: a verified source state is installed into a new database
 * identity by one atomic initial import transaction, preserving live OIDs,
 * the OID and index high-water marks, complete catalogs and migration paths,
 * with semantically available indexes rebuilt and custom-tokenizer or
 * migration-dependent definitions retained pending.
 */
class OfflineRestoreAcceptanceTest {

    @TempDir
    static Path workspace;

    private static Map<IntegrityMode, Path> sources;

    @BeforeAll
    static void buildRestoreSources() throws Exception {
        Map<IntegrityMode, ModulePathProcess.Result> builds = ApplicationFixtureModes.runAll(
                workspace,
                workspace.resolve("built-restore"),
                (space, directory, options) -> runOffline(space, directory, options),
                "scenario=buildRestore");
        sources = new EnumMap<>(IntegrityMode.class);
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = workspace.resolve("built-restore").resolve(mode.name());
            sources.put(mode, database);
            assertEquals("1", builds.get(mode).property("br.a"), mode.name());
            assertEquals("3", builds.get(mode).property("br.counter"), mode.name());
            assertEquals("1", builds.get(mode).property("br.index1"), mode.name());
            assertEquals("2", builds.get(mode).property("br.index2"), mode.name());
            assertEquals("3", builds.get(mode).property("br.index3"), mode.name());
            assertEquals("4", builds.get(mode).property("br.c"), mode.name());
            assertEquals("4", builds.get(mode).property("br.tx4"), mode.name());
        }
    }

    @Test
    void aParentSyncFailureAfterPublicationIsAmbiguous() throws Exception {
        Path parent = Files.createDirectories(workspace.resolve("restore-sync-failure"));
        Path dest = parent.resolve("restored");
        ModulePathProcess.Result result = runOffline(
                workspace, sources.get(IntegrityMode.HASH_CHAIN),
                "scenario=restoreSyncFailure", "mode=HASH_CHAIN", "tx=4", "dest=" + dest);
        assertEquals("failed", result.property("restore.outcome"), result.output());
        assertEquals("PUBLICATION_FAILED", result.property("exception.code"), result.output());
        assertTrue(result.property("exception.message").contains("ambiguous"), result.output());
        assertEquals("false", result.property("dest.exists"), result.output());
        assertTrue(!Files.exists(dest), "The published destination was removed by the cleanup attempt");
        try (var stream = Files.list(parent)) {
            assertEquals(List.of(), stream.map(entry -> entry.getFileName().toString()).sorted().toList(),
                    "No staging residue remains beside the failed publication");
        }
    }

    @Test
    void restorePreservesStateInEveryMode() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path source = sources.get(mode);
            Map<String, String> before = snapshot(source);
            Path dest = workspace.resolve("restored-" + mode).resolve("database");
            Files.createDirectories(dest.getParent());

            ModulePathProcess.Result result = mode == IntegrityMode.SIGNED_HASH_CHAIN
                    ? runRestore(source, dest, mode, "tx=4", "check=full", "signer=fixture")
                    : runRestore(source, dest, mode, "tx=4", "check=full");

            assertEquals("restored", result.property("restore.outcome"), mode + ":\n" + result.output());
            assertEquals(mode.name(), result.property("restore.sourceMode"), mode.name());
            assertEquals(mode.name(), result.property("restore.targetMode"), mode.name());
            assertEquals("3", result.property("restore.counts.schemas"),
                    "Person v1 plus Counter v1 and v2 in " + mode);
            assertEquals("2", result.property("restore.counts.indexes"),
                    "The dropped index 3 is not live at the target in " + mode);
            assertEquals("3", result.property("restore.counts.objects"), mode.name());
            assertEquals("5", result.property("restore.oidHighWater"),
                    "OID 4 was allocated and deleted before the target in " + mode);
            assertEquals("4", result.property("restore.resolvedTx"), mode.name());
            assertEquals(dest.toString(), result.property("restore.destination"), mode.name());

            assertEquals("VALID", result.property("dest.status"), mode.name());
            assertNotEquals(result.property("restore.sourceUuid"), result.property("dest.uuid"),
                    "Restore mints a new database identity in " + mode);
            assertEquals("0", result.property("dest.tx0.objects"), mode.name());
            assertEquals("3", result.property("dest.tx1.objects"),
                    "The import is the restored database's transaction 1 in " + mode);
            assertEquals("5", result.property("dest.tx1.oidHighWater"), mode.name());
            assertEquals("1", result.property("dest.tx1.object3.version"),
                    "The counter stays stored at version 1 in " + mode);
            assertEquals("104", result.property("dest.tx1.object3.classId"), mode.name());
            assertEquals("1,2", result.property("dest.tx1.indexes"), mode.name());
            assertEquals("101,104", result.property("dest.tx1.classes"), mode.name());
            assertEquals("2", result.property("dest.tx1.counterCurrent"), mode.name());
            assertEquals("1", result.property("dest.tx1.personCurrent"), mode.name());
            assertEquals("A0", result.property("dest.tx1.object1.name"), mode.name());

            assertEquals("B0", result.property("live.eqNames"), mode.name());
            assertEquals("op=index-probe;used=1;fallback=;residual=true",
                    result.property("live.eqPlan"),
                    "The available single-field index rebuilds in " + mode);
            assertEquals("A0", result.property("live.builtinNames"), mode.name());
            assertEquals("op=scan;used=;fallback=pending-index;residual=true",
                    result.property("live.builtinPlan"),
                    "The custom-tokenizer index stays pending without its tokenizer in " + mode);
            assertEquals("UPCASTER_MISSING", result.property("live.counterCode"),
                    "The retained migration path has no executable bound in " + mode);
            assertEquals("5", result.property("live.newOid"),
                    "The preserved OID high-water allocates past the deleted OID 4 in " + mode);
            assertEquals("4", result.property("live.newIndexId"),
                    "The preserved index high-water allocates past the dropped Index ID 3 in " + mode);

            assertEquals("A0", result.property("bound.customNames"), mode.name());
            assertEquals("op=fulltext-probe;used=2;fallback=;residual=true",
                    result.property("bound.customPlan"),
                    "Registering the tokenizer completes the pending rebuild in " + mode);
            assertEquals("9", result.property("bound.counterValue"), mode.name());

            assertEquals(before, snapshot(source), "Restore never modifies the source in " + mode);
        }
    }

    @Test
    void genesisRestorePublishesAnEmptyNewDatabase() throws Exception {
        Path dest = workspace.resolve("restored-genesis").resolve("database");
        Files.createDirectories(dest.getParent());

        ModulePathProcess.Result result = runRestore(
                sources.get(IntegrityMode.HASH_CHAIN), dest, IntegrityMode.HASH_CHAIN, "tx=0", "check=genesis");

        assertEquals("restored", result.property("restore.outcome"), result.output());
        assertEquals("0", result.property("restore.counts.schemas"));
        assertEquals("0", result.property("restore.counts.indexes"));
        assertEquals("0", result.property("restore.counts.objects"));
        assertEquals("1", result.property("restore.oidHighWater"));
        assertEquals("0", result.property("dest.tx0.objects"));
        assertEquals("1", result.property("live.genesisNewOid"),
                "A genesis restore allocates OIDs from the preserved high-water 1");
        assertTrue(Files.isRegularFile(dest.resolve("MANIFEST")), "The destination is a database");
    }

    @Test
    void timestampTargetsResolveLikeReconstruction() throws Exception {
        Path afterHead = workspace.resolve("restored-ts-after").resolve("database");
        Files.createDirectories(afterHead.getParent());
        ModulePathProcess.Result after = runRestore(
                sources.get(IntegrityMode.HASH_CHAIN), afterHead, IntegrityMode.HASH_CHAIN,
                "atSec=4102444800", "check=none");
        assertEquals("restored", after.property("restore.outcome"), after.output());
        assertEquals("4", after.property("restore.resolvedTx"),
                "A timestamp after the head resolves to the head");
        assertEquals("3", after.property("restore.counts.objects"));

        Path beforeFirst = workspace.resolve("restored-ts-before").resolve("database");
        Files.createDirectories(beforeFirst.getParent());
        ModulePathProcess.Result before = runRestore(
                sources.get(IntegrityMode.HASH_CHAIN), beforeFirst, IntegrityMode.HASH_CHAIN,
                "atSec=0", "check=genesis");
        assertEquals("restored", before.property("restore.outcome"), before.output());
        assertEquals("0", before.property("restore.resolvedTx"),
                "A timestamp before the first commit resolves to genesis");
        assertEquals("0", before.property("restore.counts.objects"));
        assertEquals("1", before.property("live.genesisNewOid"));
    }

    @Test
    void explicitIntegrityOverridesAreHonored() throws Exception {
        ModulePathProcess.Result downgraded = restoreTo(
                "override-none", IntegrityMode.HASH_CHAIN, "tx=4", "check=full", "targetMode=NONE");
        assertEquals("HASH_CHAIN", downgraded.property("restore.sourceMode"));
        assertEquals("NONE", downgraded.property("restore.targetMode"));
        assertEquals("VALID", downgraded.property("dest.status"));
        assertEquals("5", downgraded.property("live.newOid"));

        ModulePathProcess.Result upgraded = restoreTo(
                "override-signed", IntegrityMode.NONE, "tx=4", "check=full",
                "targetMode=SIGNED_HASH_CHAIN", "signer=fixture");
        assertEquals("NONE", upgraded.property("restore.sourceMode"));
        assertEquals("SIGNED_HASH_CHAIN", upgraded.property("restore.targetMode"));
        assertEquals("VALID", upgraded.property("dest.status"));
        assertEquals("9", upgraded.property("bound.counterValue"));

        ModulePathProcess.Result signedToHash = restoreTo(
                "override-hash", IntegrityMode.SIGNED_HASH_CHAIN, "tx=4", "check=full",
                "targetMode=HASH_CHAIN");
        assertEquals("SIGNED_HASH_CHAIN", signedToHash.property("restore.sourceMode"));
        assertEquals("HASH_CHAIN", signedToHash.property("restore.targetMode"));
        assertEquals("VALID", signedToHash.property("dest.status"));
    }

    private ModulePathProcess.Result restoreTo(String name, IntegrityMode sourceMode, String... options)
            throws Exception {
        Path dest = workspace.resolve(name).resolve("database");
        Files.createDirectories(dest.getParent());
        return runRestore(sources.get(sourceMode), dest, sourceMode, options);
    }

    @Test
    void signedTargetWithoutSignerFailsBeforeAnyDestinationWork() throws Exception {
        assertSignedWithoutSignerFails(IntegrityMode.SIGNED_HASH_CHAIN, "signed-no-signer-inherit");
        assertSignedWithoutSignerFails(IntegrityMode.HASH_CHAIN, "signed-no-signer-override");
    }

    private void assertSignedWithoutSignerFails(IntegrityMode sourceMode, String name) throws Exception {
        Path source = sources.get(sourceMode);
        Map<String, String> before = snapshot(source);
        Path parent = workspace.resolve(name);
        Path dest = parent.resolve("database");
        Files.createDirectories(parent);
        String[] options = sourceMode == IntegrityMode.SIGNED_HASH_CHAIN
                ? new String[] {"tx=4", "check=none"}
                : new String[] {"tx=4", "check=none", "targetMode=SIGNED_HASH_CHAIN"};

        ModulePathProcess.Result result = runRestore(source, dest, sourceMode, options);

        assertEquals("failed", result.property("restore.outcome"), result.output());
        assertEquals("DESTINATION_IO_ERROR", result.property("restore.code"));
        assertEquals("restore", result.property("restore.operation"));
        assertEquals(dest.toString(), result.property("restore.context.destination"));
        assertTrue(Files.notExists(dest), "No partial destination is published");
        assertEquals(List.of(), directoryNames(parent), "No staging residue is left behind");
        assertEquals(before, snapshot(source), "The source is unmodified");
    }

    @Test
    void unknownTargetFailsWithoutTouchingDestination() throws Exception {
        Path parent = workspace.resolve("unknown-target");
        Path dest = parent.resolve("database");
        Files.createDirectories(parent);

        ModulePathProcess.Result result = runRestore(
                sources.get(IntegrityMode.HASH_CHAIN), dest, IntegrityMode.HASH_CHAIN, "tx=99", "check=none");

        assertEquals("failed", result.property("restore.outcome"), result.output());
        assertEquals("TARGET_NOT_FOUND", result.property("restore.code"));
        assertEquals("restore", result.property("restore.operation"));
        assertTrue(Files.notExists(dest));
        assertEquals(List.of(), directoryNames(parent));
    }

    @Test
    void destinationValidationRejectsUnsafeDestinations() throws Exception {
        Path source = sources.get(IntegrityMode.HASH_CHAIN);
        Map<String, String> sourceBefore = snapshot(source);

        Path nonemptyParent = workspace.resolve("dest-nonempty");
        Path nonempty = nonemptyParent.resolve("database");
        Files.createDirectories(nonempty);
        Files.writeString(nonempty.resolve("keep.txt"), "keep");
        assertRestoreFailsWith(source, nonempty, "DESTINATION_NOT_EMPTY");
        assertEquals("keep", Files.readString(nonempty.resolve("keep.txt")));
        assertEquals(List.of("database"), directoryNames(nonemptyParent));

        Path fileParent = workspace.resolve("dest-file");
        Path fileDest = fileParent.resolve("database");
        Files.createDirectories(fileParent);
        Files.writeString(fileDest, "keep");
        assertRestoreFailsWith(source, fileDest, "DESTINATION_NOT_EMPTY");
        assertEquals("keep", Files.readString(fileDest));

        Path linkParent = workspace.resolve("dest-symlink");
        Path linkTarget = linkParent.resolve("target");
        Path linkDest = linkParent.resolve("database");
        Files.createDirectories(linkTarget);
        Files.createSymbolicLink(linkDest, linkTarget);
        assertRestoreFailsWith(source, linkDest, "DESTINATION_NOT_EMPTY");
        assertEquals(List.of(), directoryNames(linkTarget), "The symlink target stays empty");
        assertEquals(List.of("database", "target"), directoryNames(linkParent));

        Path missingParent = workspace.resolve("dest-missing-parent");
        Path missingDest = missingParent.resolve("missing").resolve("database");
        Files.createDirectories(missingParent);
        assertRestoreFailsWith(source, missingDest, "DESTINATION_IO_ERROR");
        assertTrue(Files.notExists(missingParent.resolve("missing")), "Missing parents are not created");

        Path insideDest = source.resolve("restored-inside");
        assertRestoreFailsWith(source, insideDest, "DESTINATION_IO_ERROR");
        assertTrue(Files.notExists(insideDest));

        assertRestoreFailsWith(source, source, "DESTINATION_IO_ERROR");

        Path ancestor = source.getParent();
        assertRestoreFailsWith(source, ancestor, "DESTINATION_IO_ERROR");

        assertEquals(sourceBefore, snapshot(source), "The source is unmodified by every rejection");
    }

    private void assertRestoreFailsWith(Path source, Path dest, String code) {
        ModulePathProcess.Result result = runRestore(
                source, dest, IntegrityMode.HASH_CHAIN, "tx=4", "check=none");
        assertEquals("failed", result.property("restore.outcome"), dest + ":\n" + result.output());
        assertEquals(code, result.property("restore.code"), dest.toString());
        assertEquals("restore", result.property("restore.operation"));
        assertEquals(dest.toAbsolutePath().normalize().toString(),
                result.property("restore.context.destination"));
    }

    @Test
    void existingEmptyDestinationIsPublishedInto() throws Exception {
        Path parent = workspace.resolve("dest-empty");
        Path dest = parent.resolve("database");
        Files.createDirectories(dest);

        ModulePathProcess.Result result = runRestore(
                sources.get(IntegrityMode.HASH_CHAIN), dest, IntegrityMode.HASH_CHAIN, "tx=4", "check=full");

        assertEquals("restored", result.property("restore.outcome"), result.output());
        assertEquals("VALID", result.property("dest.status"));
        assertTrue(Files.isRegularFile(dest.resolve("MANIFEST")));
        assertEquals(List.of("database"), directoryNames(parent), "No staging residue remains");
    }

    @Test
    void windowsPreflightFailsBeforeCreatingAnything() throws Exception {
        Path parent = workspace.resolve("dest-windows");
        Path dest = parent.resolve("database");
        Files.createDirectories(parent);
        Path source = sources.get(IntegrityMode.HASH_CHAIN);

        ModulePathProcess.Result result = ClassPathFixture.run(
                workspace,
                "offline-history",
                OfflineHistoryFixtureSources.mainClass(),
                OfflineHistoryFixtureSources::sources,
                source,
                List.of("-Dos.name=Windows 11"),
                "scenario=restore",
                "dest=" + dest,
                "mode=HASH_CHAIN",
                "tx=4",
                "check=none");

        assertEquals("durability", result.property("restore.outcome"), result.output());
        assertEquals("DURABILITY_UNSUPPORTED", result.property("restore.code"));
        assertEquals("restore", result.property("restore.operation"));
        assertTrue(Files.notExists(dest), "No destination is created on the Windows preflight path");
        assertEquals(List.of(), directoryNames(parent), "No staging residue is created");
    }

    private static java.util.List<String> directoryNames(Path directory) throws IOException {
        try (var stream = Files.list(directory)) {
            return stream.map(entry -> entry.getFileName().toString()).sorted().toList();
        }
    }

    private static ModulePathProcess.Result runRestore(
            Path source, Path dest, IntegrityMode sourceMode, String... options) {
        String[] all = new String[options.length + 3];
        all[0] = "scenario=restore";
        all[1] = "dest=" + dest;
        all[2] = "mode=" + sourceMode.name();
        System.arraycopy(options, 0, all, 3, options.length);
        ModulePathProcess.Result result = runOffline(workspace, source, all);
        assertEquals(sourceMode.name(), result.property("mode.name"),
                "The fixture must echo the source mode it actually ran");
        return result;
    }

    private static ModulePathProcess.Result runOffline(Path space, Path directory, String... options) {
        return ClassPathFixture.run(
                space,
                "offline-history",
                OfflineHistoryFixtureSources.mainClass(),
                OfflineHistoryFixtureSources::sources,
                directory,
                options);
    }

    private static Map<String, String> snapshot(Path database) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (var stream = Files.walk(database)) {
            for (Path file : stream.filter(Files::isRegularFile).toList()) {
                files.put(
                        database.relativize(file).toString().replace('\\', '/'),
                        LogBytes.hex(LogBytes.sha256(Files.readAllBytes(file))));
            }
        }
        return files;
    }
}
