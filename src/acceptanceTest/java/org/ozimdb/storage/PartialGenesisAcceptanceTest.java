package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves that every partial-genesis form fails closed and only recognized
 * residue is retryable.
 *
 * <p>The fixtures are built by the suite from a real created database, so the
 * engine classifies actual corrupt, truncated, and mismatched artifacts rather
 * than simulated ones.</p>
 */
class PartialGenesisAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void aTruncatedManifestFailsWithCreationIncomplete() throws IOException {
        Path database = copy(created("truncated"), "truncated-copy");
        Path manifest = database.resolve("MANIFEST");
        byte[] bytes = Files.readAllBytes(manifest);
        Files.write(manifest, java.util.Arrays.copyOf(bytes, bytes.length - 3));

        assertFailure(database, "CREATION_INCOMPLETE");
    }

    @Test
    void aMissingReferencedCheckpointFailsWithCreationIncomplete() throws IOException {
        Path database = copy(created("missing-checkpoint"), "missing-checkpoint-copy");
        Files.delete(database.resolve("checkpoints").resolve("checkpoint-0000000000000001.bin"));

        assertFailure(database, "CREATION_INCOMPLETE");
    }

    @Test
    void aCheckpointWithoutAManifestFailsWithCreationIncomplete() throws IOException {
        Path database = copy(created("missing-manifest"), "missing-manifest-copy");
        Files.delete(database.resolve("MANIFEST"));

        assertFailure(database, "CREATION_INCOMPLETE");
    }

    @Test
    void anInvalidManifestWithMutationHistoryFailsWithCorruption() throws IOException {
        Path database = copy(created("corrupt-manifest"), "corrupt-manifest-copy");
        byte[] manifest = Files.readAllBytes(database.resolve("MANIFEST"));
        manifest[20] ^= 0x01;
        Files.write(database.resolve("MANIFEST"), manifest);
        Files.write(database.resolve("mutations").resolve("segment-0000000000000001.log"), new byte[0]);

        assertFailure(database, "CORRUPTION_DETECTED");
    }

    @Test
    void aConfigurationModeMismatchFailsWithoutChangingTheIdentity() throws IOException {
        Path database = copy(created("mode-mismatch"), "mode-mismatch-copy");
        byte[] before = Files.readAllBytes(database.resolve("MANIFEST"));

        ModulePathProcess.Result result = CreationFixture.run(workspace, database, "mode=HASH_CHAIN");

        assertEquals("failed", result.property("outcome"));
        assertEquals("INVALID_INTEGRITY_CONFIGURATION", result.property("exception.code"));
        assertTrue(java.util.Arrays.equals(before, Files.readAllBytes(database.resolve("MANIFEST"))),
                "The existing manifest is never rewritten");
    }

    @Test
    void recognizedResidueOnlyIsRetryable() throws IOException {
        Path database = Files.createDirectories(workspace.resolve("residue").resolve("database"));
        Files.write(database.resolve("LOCK"), new byte[30]);
        String probe = "probe-" + UUID.randomUUID();
        String temporary = ".MANIFEST.tmp-" + UUID.randomUUID();
        Files.writeString(database.resolve(probe), "residue");
        Files.writeString(database.resolve(temporary), "residue");

        ModulePathProcess.Result result = CreationFixture.run(workspace, database);
        String entries = result.property("directory.entries");

        assertEquals("opened", result.property("outcome"));
        assertTrue(entries.contains("LOCK") && entries.contains("MANIFEST"));
        assertTrue(entries.contains("checkpoints") && entries.contains("mutations"));
        assertTrue(entries.contains(probe), "Recognized probe residue is retained, never deleted");
        assertTrue(entries.contains(temporary), "Recognized temporary residue is retained, never deleted");
    }

    @Test
    void anUnrelatedFileInAValidDatabaseFails() throws IOException {
        Path database = copy(created("unrelated"), "unrelated-copy");
        Files.writeString(database.resolve("notes.txt"), "unrelated");

        assertFailure(database, "INVALID_DATABASE_DIRECTORY");
    }

    private Path created(String name) throws IOException {
        Path database = workspace.resolve(name).resolve("database");
        Files.createDirectories(database.getParent());
        assertEquals("opened", CreationFixture.run(workspace, database).property("outcome"));
        return database;
    }

    private static void assertFailure(Path database, String code) {
        ModulePathProcess.Result result = CreationFixture.run(workspace, database);
        assertEquals("failed", result.property("outcome"));
        assertEquals(code, result.property("exception.code"));
    }

    private static Path copy(Path source, String name) throws IOException {
        Path target = Files.createDirectories(workspace.resolve(name).resolve("database"));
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
