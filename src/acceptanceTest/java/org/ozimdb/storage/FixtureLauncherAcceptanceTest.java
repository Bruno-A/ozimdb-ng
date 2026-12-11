package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Proves the fixture launcher behind the {@code runFixture} task.
 *
 * <p>The launcher is the fast way to exercise a scenario while building it, so
 * both first-argument shapes it dispatches must keep working: a fixture whose
 * first argument is a database directory receives {@code <workspace>/database}
 * (which does not exist yet), and the workspace-root fixture receives the
 * workspace itself. Nothing else in the gate drives the launcher, so a wrong
 * shape here would break the dev path silently.</p>
 */
class FixtureLauncherAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void aDatabaseDirectoryFixtureReceivesTheDatabasePathUnderTheWorkspace() throws Exception {
        Path root = Files.createDirectories(workspace.resolve("lease"));

        String output = runLauncher("lease", root, "open", "1000", "mode=SIGNED_HASH_CHAIN");

        assertTrue(output.contains("mode=SIGNED_HASH_CHAIN"), output);
        assertTrue(output.contains("outcome=opened"), output);
        assertTrue(output.contains("scenario.ok=true"), output);
        assertTrue(Files.isRegularFile(root.resolve("database").resolve("LOCK")),
                "The database was created at <workspace>/database:\n" + output);
    }

    @Test
    void aWorkspaceRootFixtureReceivesTheWorkspaceItself() throws Exception {
        Path root = Files.createDirectories(workspace.resolve("crash"));

        String output = runLauncher("crash", root, "NONE", "tx-begin-force-before", "run");

        assertTrue(output.contains("scenario.ok=true"), output);
    }

    private static String runLauncher(String fixture, Path root, String... arguments) throws Exception {
        PrintStream original = System.out;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
        try {
            String[] launcherArguments = new String[arguments.length + 2];
            launcherArguments[0] = fixture;
            launcherArguments[1] = root.toString();
            System.arraycopy(arguments, 0, launcherArguments, 2, arguments.length);
            FixtureLauncher.main(launcherArguments);
        } finally {
            System.setOut(original);
        }
        return captured.toString(StandardCharsets.UTF_8);
    }
}
