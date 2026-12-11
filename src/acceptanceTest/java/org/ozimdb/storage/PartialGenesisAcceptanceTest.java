package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves that every partial-genesis form fails closed and only recognized
 * residue is retryable.
 *
 * <p>The fixtures are built by the suite from a real created database, so the
 * engine classifies actual corrupt, truncated, and mismatched artifacts rather
 * than simulated ones. The fixture takes the Integrity Mode under test, so
 * every case proves the same outcome in all three modes.</p>
 */
class PartialGenesisAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void aTruncatedManifestFailsWithCreationIncomplete() throws IOException {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = copy(created("truncated", mode), "truncated-copy", mode);
            Path manifest = database.resolve("MANIFEST");
            byte[] bytes = Files.readAllBytes(manifest);
            Files.write(manifest, java.util.Arrays.copyOf(bytes, bytes.length - 3));

            assertFailure(database, "CREATION_INCOMPLETE", mode);
        }
    }

    @Test
    void aMissingReferencedCheckpointFailsWithCreationIncomplete() throws IOException {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = copy(created("missing-checkpoint", mode), "missing-checkpoint-copy", mode);
            Files.delete(database.resolve("checkpoints").resolve("checkpoint-0000000000000001.bin"));

            assertFailure(database, "CREATION_INCOMPLETE", mode);
        }
    }

    @Test
    void aCheckpointWithoutAManifestFailsWithCreationIncomplete() throws IOException {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = copy(created("missing-manifest", mode), "missing-manifest-copy", mode);
            Files.delete(database.resolve("MANIFEST"));

            assertFailure(database, "CREATION_INCOMPLETE", mode);
        }
    }

    @Test
    void anInvalidManifestWithMutationHistoryFailsWithCorruption() throws IOException {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = copy(created("corrupt-manifest", mode), "corrupt-manifest-copy", mode);
            byte[] manifest = Files.readAllBytes(database.resolve("MANIFEST"));
            manifest[20] ^= 0x01;
            Files.write(database.resolve("MANIFEST"), manifest);
            Files.write(database.resolve("mutations").resolve("segment-0000000000000001.log"), new byte[0]);

            assertFailure(database, "CORRUPTION_DETECTED", mode);
        }
    }

    @Test
    void aConfigurationModeMismatchFailsWithoutChangingTheIdentity() throws IOException {
        Path database = created("mode-mismatch", IntegrityMode.NONE);
        byte[] before = Files.readAllBytes(database.resolve("MANIFEST"));

        ModulePathProcess.Result result = CreationFixture.run(workspace, database, "mode=HASH_CHAIN");

        assertEquals("failed", result.property("outcome"));
        assertEquals("INVALID_INTEGRITY_CONFIGURATION", result.property("exception.code"));
        assertTrue(java.util.Arrays.equals(before, Files.readAllBytes(database.resolve("MANIFEST"))),
                "The existing manifest is never rewritten");
    }

    @Test
    void recognizedResidueOnlyIsRetryable() throws IOException {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = workspace.resolve("residue").resolve(mode.name()).resolve("database");
            Files.createDirectories(database);
            Files.write(database.resolve("LOCK"), new byte[30]);
            String probe = "probe-" + UUID.randomUUID();
            String temporary = ".MANIFEST.tmp-" + UUID.randomUUID();
            Files.writeString(database.resolve(probe), "residue");
            Files.writeString(database.resolve(temporary), "residue");

            ModulePathProcess.Result result = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("residue"), mode,
                    PartialGenesisAcceptanceTest::create);
            String entries = result.property("directory.entries");

            assertEquals("opened", result.property("outcome"), mode.name());
            assertTrue(entries.contains("LOCK") && entries.contains("MANIFEST"));
            assertTrue(entries.contains("checkpoints") && entries.contains("mutations"));
            assertTrue(entries.contains(probe), "Recognized probe residue is retained, never deleted");
            assertTrue(entries.contains(temporary), "Recognized temporary residue is retained, never deleted");
        }
    }

    @Test
    void anUnrelatedFileInAValidDatabaseFails() throws IOException {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = copy(created("unrelated", mode), "unrelated-copy", mode);
            Files.writeString(database.resolve("notes.txt"), "unrelated");

            assertFailure(database, "INVALID_DATABASE_DIRECTORY", mode);
        }
    }

    private Path created(String name, IntegrityMode mode) throws IOException {
        ModulePathProcess.Result result = ApplicationFixtureModes.run(
                workspace, workspace.resolve(name), mode, PartialGenesisAcceptanceTest::create);
        assertEquals("opened", result.property("outcome"), mode.name());
        return workspace.resolve(name).resolve(mode.name()).resolve("database");
    }

    private static void assertFailure(Path database, String code, IntegrityMode mode) {
        ModulePathProcess.Result result = ApplicationFixtureModes.run(
                workspace, database.getParent().getParent(), mode,
                PartialGenesisAcceptanceTest::create);
        assertEquals("failed", result.property("outcome"), mode.name());
        assertEquals(code, result.property("exception.code"), mode.name());
    }

    private static ModulePathProcess.Result create(Path workspace, Path directory, String... options) {
        return CreationFixture.run(workspace, directory.resolve("database"), options);
    }

    private static Path copy(Path source, String name, IntegrityMode mode) throws IOException {
        Path target = Files.createDirectories(
                workspace.resolve(name).resolve(mode.name()).resolve("database"));
        try (var paths = Files.walk(source)) {
            for (Path path : paths.toList()) {
                Path destination = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination);
                } else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(path, destination);
                }
            }
        }
        return target;
    }
}
