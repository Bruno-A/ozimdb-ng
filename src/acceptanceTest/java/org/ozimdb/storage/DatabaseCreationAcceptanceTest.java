package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the path classification and the creation sequence of {@code Database.open}.
 *
 * <p>Every case runs the real engine in a child JVM on a real module path because
 * the acceptance suite class path does not include the engine jar.</p>
 */
class DatabaseCreationAcceptanceTest {

    @TempDir(cleanup = org.junit.jupiter.api.io.CleanupMode.NEVER)
    static Path workspace;

    @Test
    void anAbsentDirectoryUnderAnExistingParentIsCreatedAndPublished() throws IOException {
        Path parent = Files.createDirectories(workspace.resolve("case-create"));
        Path database = parent.resolve("database");

        ModulePathProcess.Result result = CreationFixture.run(workspace, database);

        assertEquals("opened", result.property("outcome"));
        assertTrue(Files.isDirectory(database));
        assertEquals("database", result.property("parent.entries"),
                "Only the final directory is created, never the parent");
        assertEquals("LOCK,MANIFEST,checkpoints,mutations", result.property("directory.entries"),
                "A created database holds exactly the lock, the manifest, and the two layout directories");
        assertEquals("", result.property("mutations.entries"), "No segment is created before the first write");
        assertEquals(
                "checkpoint-0000000000000001.bin",
                result.property("checkpoints.entries"),
                "The genesis checkpoint is generation 1");
        assertEquals("true", result.property("lock.exists"));
        assertEquals("true", result.property("manifest.exists"));
    }

    @Test
    void anExistingEmptyDirectoryIsInitializedInPlace() throws IOException {
        Path database = Files.createDirectories(workspace.resolve("case-empty"));

        ModulePathProcess.Result result = CreationFixture.run(workspace, database);

        assertEquals("opened", result.property("outcome"));
        assertEquals("LOCK,MANIFEST,checkpoints,mutations", result.property("directory.entries"));
    }

    @Test
    void aMissingParentFailsWithoutCreatingAnything() {
        Path database = workspace.resolve("case-missing").resolve("absent-parent").resolve("database");

        ModulePathProcess.Result result = CreationFixture.run(workspace, database);

        assertEquals("failed", result.property("outcome"));
        assertEquals("INVALID_DATABASE_DIRECTORY", result.property("exception.code"));
        assertEquals("open", result.property("exception.operation"));
        assertFalse(Files.exists(database));
        assertFalse(Files.exists(database.getParent()));
    }

    @Test
    void aNonDirectoryFinalPathFails() throws IOException {
        Path database = workspace.resolve("case-file");
        Files.writeString(database, "not a database");

        ModulePathProcess.Result result = CreationFixture.run(workspace, database);

        assertEquals("failed", result.property("outcome"));
        assertEquals("INVALID_DATABASE_DIRECTORY", result.property("exception.code"));
        assertEquals("not a database", Files.readString(database), "The final path is not modified");
    }

    @Test
    void aFinalSymlinkFails() throws IOException {
        Path target = Files.createDirectories(workspace.resolve("case-symlink-target"));
        Path database = workspace.resolve("case-symlink");
        Files.createSymbolicLink(database, target);

        ModulePathProcess.Result result = CreationFixture.run(workspace, database);

        assertEquals("failed", result.property("outcome"));
        assertEquals("INVALID_DATABASE_DIRECTORY", result.property("exception.code"));
        assertTrue(names(target).length == 0, "A final symlink is rejected before anything is written through it");
    }

    @Test
    void aSymlinkedAncestorIsAllowed() throws IOException {
        Path realParent = Files.createDirectories(workspace.resolve("case-ancestor-real"));
        Path link = workspace.resolve("case-ancestor-link");
        Files.createSymbolicLink(link, realParent);
        Path database = link.resolve("database");

        ModulePathProcess.Result result = CreationFixture.run(workspace, database);

        assertEquals("opened", result.property("outcome"));
        assertTrue(Files.isDirectory(realParent.resolve("database")),
                "The database is created through the symlinked ancestor");
    }

    @Test
    void anUnrelatedFileInTheDirectoryFails() throws IOException {
        Path database = Files.createDirectories(workspace.resolve("case-unrelated"));
        Files.writeString(database.resolve("notes.txt"), "unrelated");

        ModulePathProcess.Result result = CreationFixture.run(workspace, database);

        assertEquals("failed", result.property("outcome"));
        assertEquals("INVALID_DATABASE_DIRECTORY", result.property("exception.code"));
        assertEquals("LOCK,notes.txt", result.property("directory.entries"),
                "Only the lease's diagnostic LOCK may appear next to the unrelated entry");
        assertEquals("unrelated", Files.readString(database.resolve("notes.txt")));
    }

    @Test
    void aValidDatabaseReopensWithoutRecreatingGenesis() {
        Path database = workspace.resolve("case-reopen");
        ModulePathProcess.Result created = CreationFixture.run(workspace, database);
        assertEquals("opened", created.property("outcome"));
        String manifest = created.property("manifest.hex");
        String checkpoint = created.property("checkpoint.checkpoint-0000000000000001.bin.hex");

        ModulePathProcess.Result reopened = CreationFixture.run(workspace, database, "reopen=true");

        assertEquals("opened", reopened.property("outcome"));
        assertEquals("opened", reopened.property("reopen.outcome"));
        assertEquals(manifest, reopened.property("manifest.hex"),
                "The authoritative manifest is never recreated");
        assertEquals(checkpoint, reopened.property("checkpoint.checkpoint-0000000000000001.bin.hex"),
                "The genesis checkpoint generation is never recreated");
        assertEquals("LOCK,MANIFEST,checkpoints,mutations", reopened.property("directory.entries"));
    }

    private static String[] names(Path directory) throws IOException {
        try (var entries = Files.list(directory)) {
            return entries.map(path -> path.getFileName().toString()).sorted().toArray(String[]::new);
        }
    }
}
