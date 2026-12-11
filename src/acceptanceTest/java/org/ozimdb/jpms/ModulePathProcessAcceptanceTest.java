package org.ozimdb.jpms;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Proves the fixture harness kills a child that never exits.
 *
 * <p>The timeout is not decoration: before this test, the harness drained the
 * child's output to EOF before waiting, so a deadlocked fixture hung the whole
 * acceptance gate instead of failing it. Symmetrically, waiting for a line from
 * a child that has already ended fails fast instead of burning the whole wait
 * budget on output that will never arrive.</p>
 */
class ModulePathProcessAcceptanceTest {

    @TempDir
    Path workspace;

    @Test
    void aChildThatNeverExitsIsKilledAtTheConfiguredTimeout() throws Exception {
        Path marker = workspace.resolve("finished.marker");
        String previous = System.getProperty("ozimdb.fixtureTimeoutSeconds");
        System.setProperty("ozimdb.fixtureTimeoutSeconds", "1");
        try {
            long start = System.nanoTime();
            IllegalStateException failure = assertThrows(
                    IllegalStateException.class,
                    () -> ModulePathProcess.runClassPath(
                            List.of(),
                            classPath(),
                            HangingFixture.class.getName(),
                            List.of("10000", marker.toString()),
                            List.of()));
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000;

            assertTrue(
                    failure.getMessage().contains("did not finish in 1 seconds"),
                    "The timeout failure names the budget: " + failure.getMessage());
            assertTrue(elapsedMillis < 6_000, "The harness waited " + elapsedMillis + " ms instead of timing out");
            assertFalse(Files.exists(marker), "The child was killed before it could finish");
        } finally {
            if (previous == null) {
                System.clearProperty("ozimdb.fixtureTimeoutSeconds");
            } else {
                System.setProperty("ozimdb.fixtureTimeoutSeconds", previous);
            }
        }
    }

    @Test
    void waitingForALineFromAChildThatHasEndedFailsFast() throws Exception {
        Path marker = workspace.resolve("exited.marker");
        try (ModulePathProcess.Running child = ModulePathProcess.runClassPathAsync(
                List.of(),
                classPath(),
                HangingFixture.class.getName(),
                List.of("0", marker.toString()),
                List.of())) {
            assertTrue(child.awaitLine("sleeping=true", 60_000),
                    "A line the child printed before ending is still awaitable");

            long start = System.nanoTime();
            boolean appeared = child.awaitLine("ready=true", 60_000);
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000;

            assertFalse(appeared, "The child never prints the awaited line");
            assertTrue(elapsedMillis < 30_000,
                    "Waiting stopped when the child ended (" + elapsedMillis
                            + " ms) instead of burning the whole 60 s budget");
        }
    }

    private static List<Path> classPath() {
        return Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator))
                .map(Path::of)
                .toList();
    }
}
