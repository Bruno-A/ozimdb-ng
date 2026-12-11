package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the path classification and the creation sequence of {@code Database.open}.
 *
 * <p>Every case runs the real engine in a child JVM on a real module path because
 * the acceptance suite class path does not include the engine jar. The fixture
 * takes the Integrity Mode under test, so every case proves the same outcome in
 * all three modes.</p>
 */
class DatabaseCreationAcceptanceTest {

    @TempDir(cleanup = org.junit.jupiter.api.io.CleanupMode.NEVER)
    static Path workspace;

    @Test
    void anAbsentDirectoryUnderAnExistingParentIsCreatedAndPublished() throws IOException {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("case-create"),
                (space, directory, options) -> CreationFixture.run(
                        space, directory.resolve("database"), options));

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("opened", result.property("outcome"));
            assertTrue(Files.isDirectory(database("case-create", mode)));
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
        });
    }

    @Test
    void anExistingEmptyDirectoryIsInitializedInPlace() throws IOException {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("case-empty"),
                (space, directory, options) -> CreationFixture.run(
                        space, directory.resolve("database"), options));

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("opened", result.property("outcome"));
            assertEquals("LOCK,MANIFEST,checkpoints,mutations", result.property("directory.entries"));
        });
    }

    @Test
    void aMissingParentFailsWithoutCreatingAnything() {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            ModulePathProcess.Result result = ApplicationFixtureModes.runWithoutDirectory(
                    workspace, workspace.resolve("case-missing").resolve("absent-parent"), mode,
                    (space, directory, options) -> CreationFixture.run(
                            space, directory.resolve("database"), options));

            assertEquals("failed", result.property("outcome"), mode.name());
            assertEquals("INVALID_DATABASE_DIRECTORY", result.property("exception.code"), mode.name());
            assertEquals("open", result.property("exception.operation"), mode.name());
            assertFalse(Files.exists(
                    workspace.resolve("case-missing").resolve("absent-parent").resolve(mode.name())));
            assertFalse(Files.exists(workspace.resolve("case-missing").resolve("absent-parent")));
        }
    }

    @Test
    void aNonDirectoryFinalPathFails() throws IOException {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = database("case-file", mode);
            Files.createDirectories(database.getParent());
            Files.writeString(database, "not a database");

            ModulePathProcess.Result result = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("case-file"), mode,
                    (space, directory, options) -> CreationFixture.run(
                            space, directory.resolve("database"), options));

            assertEquals("failed", result.property("outcome"), mode.name());
            assertEquals("INVALID_DATABASE_DIRECTORY", result.property("exception.code"), mode.name());
            assertEquals("not a database", Files.readString(database),
                    "The final path is not modified in " + mode);
        }
    }

    @Test
    void aFinalSymlinkFails() throws IOException {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path target = Files.createDirectories(workspace.resolve("case-symlink-target").resolve(mode.name()));
            Path database = database("case-symlink", mode);
            Files.createDirectories(database.getParent());
            Files.createSymbolicLink(database, target);

            ModulePathProcess.Result result = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("case-symlink"), mode,
                    (space, directory, options) -> CreationFixture.run(
                            space, directory.resolve("database"), options));

            assertEquals("failed", result.property("outcome"), mode.name());
            assertEquals("INVALID_DATABASE_DIRECTORY", result.property("exception.code"), mode.name());
            assertTrue(names(target).length == 0,
                    "A final symlink is rejected before anything is written through it in " + mode);
        }
    }

    @Test
    void aSymlinkedAncestorIsAllowed() throws IOException {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path realParent = Files.createDirectories(
                    workspace.resolve("case-ancestor-real").resolve(mode.name()));
            Path link = workspace.resolve("case-ancestor-link").resolve(mode.name());
            Files.createDirectories(link.getParent());
            Files.createSymbolicLink(link, realParent);

            ModulePathProcess.Result result = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("case-ancestor-link"), mode,
                    (space, directory, options) -> CreationFixture.run(
                            space, directory.resolve("database"), options));

            assertEquals("opened", result.property("outcome"), mode.name());
            assertTrue(Files.isDirectory(realParent.resolve("database")),
                    "The database is created through the symlinked ancestor in " + mode);
        }
    }

    @Test
    void anUnrelatedFileInTheDirectoryFails() throws IOException {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = database("case-unrelated", mode);
            Files.createDirectories(database);
            Files.writeString(database.resolve("notes.txt"), "unrelated");

            ModulePathProcess.Result result = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("case-unrelated"), mode,
                    (space, directory, options) -> CreationFixture.run(
                            space, directory.resolve("database"), options));

            assertEquals("failed", result.property("outcome"), mode.name());
            assertEquals("INVALID_DATABASE_DIRECTORY", result.property("exception.code"), mode.name());
            assertEquals("LOCK,notes.txt", result.property("directory.entries"),
                    "Only the lease's diagnostic LOCK may appear next to the unrelated entry");
            assertEquals("unrelated", Files.readString(database.resolve("notes.txt")));
        }
    }

    @Test
    void aValidDatabaseReopensWithoutRecreatingGenesis() {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            ModulePathProcess.Result created = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("case-reopen"), mode,
                    (space, directory, options) -> CreationFixture.run(
                            space, directory.resolve("database"), options));
            assertEquals("opened", created.property("outcome"), mode.name());
            String manifest = created.property("manifest.hex");
            String checkpoint = created.property("checkpoint.checkpoint-0000000000000001.bin.hex");

            ModulePathProcess.Result reopened = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("case-reopen"), mode,
                    (space, directory, options) -> CreationFixture.run(
                            space, directory.resolve("database"), options),
                    "reopen=true");

            assertEquals("opened", reopened.property("outcome"), mode.name());
            assertEquals("opened", reopened.property("reopen.outcome"), mode.name());
            assertEquals(manifest, reopened.property("manifest.hex"),
                    "The authoritative manifest is never recreated in " + mode);
            assertEquals(checkpoint, reopened.property("checkpoint.checkpoint-0000000000000001.bin.hex"),
                    "The genesis checkpoint generation is never recreated in " + mode);
            assertEquals("LOCK,MANIFEST,checkpoints,mutations", reopened.property("directory.entries"));
        }
    }

    private static Path database(String name, IntegrityMode mode) {
        return workspace.resolve(name).resolve(mode.name()).resolve("database");
    }

    private static String[] names(Path directory) throws IOException {
        try (var entries = Files.list(directory)) {
            return entries.map(path -> path.getFileName().toString()).sorted().toArray(String[]::new);
        }
    }
}
