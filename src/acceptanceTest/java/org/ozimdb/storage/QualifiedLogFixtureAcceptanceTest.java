package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.buildsupport.NamedModules;
import org.ozimdb.jpms.ModulePathProcess;
import org.ozimdb.jpms.ModulePaths;

/**
 * Proves the storage-level qualified workload mechanics on the host: the oversized-record
 * workload parks at the planned boundary in the narrow-segment mutation log, the harness
 * ends the process without cleanup (the host stand-in for the rig's power-off), and the
 * recovery phase reopens the log and reports the recovered committed prefix. Real
 * power-loss semantics belong to the VirtualBox rig; this suite proves the runner,
 * targeting, and recovery reporting for RT-06.
 *
 * <p>Mode scope: this case runs in {@code NONE} only to tune occurrence numbers against
 * the deterministic fixture. Frame/operation counts per artifact are mode-independent
 * (segment rotation in these scenarios is size-driven), and the VM rig trials RT-06 in
 * all three Integrity Modes. It does not claim mode-specific verdicts.</p>
 */
class QualifiedLogFixtureAcceptanceTest {

    private static final String MAIN = "org.ozimdb.fixture.QualifiedLogMain";
    private static final String MODULE = "ozimdb.internal.engine";

    @TempDir
    Path workspace;

    @Test
    void oversizedBoundaryParksAndRecoveryKeepsOnlyTheSeedTransaction() throws Exception {
        Path trial = Files.createDirectory(workspace.resolve("oversized"));
        Path output = trial.resolve("workload-output.txt");
        Process workload = startWorkload(trial, output);
        try {
            long deadline = System.nanoTime() + 120_000_000_000L;
            while (!Files.exists(trial.resolve("boundary.marker"))) {
                if (!workload.isAlive()) {
                    throw new AssertionError("workload ended before its boundary:\n"
                            + Files.readString(output));
                }
                if (System.nanoTime() > deadline) {
                    throw new AssertionError("workload never parked:\n" + Files.readString(output));
                }
                Thread.sleep(100);
            }
            String captured = Files.readString(output);
            assertTrue(captured.contains("fixture.mode=NONE"), captured);
            assertTrue(captured.contains("boundary.reached=AFTER_PARTIAL_WRITE"), captured);
        } finally {
            workload.destroyForcibly();
            workload.waitFor();
        }

        ModulePathProcess.Result recovery = ModulePathProcess.run(
                storageModulePath(),
                List.of(),
                MODULE,
                MAIN,
                List.of(trial.toString(), "NONE", "recovery", "oversized", "NONE", "none", "0",
                        "minusOne", "256"),
                List.of());
        assertEquals(0, recovery.exitCode(), recovery.output());
        assertEquals("true", recovery.property("scenario.ok"), recovery.output());
        assertEquals("NONE", recovery.property("fixture.mode"), recovery.output());
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
        assertEquals("true", recovery.property("recovered.lockRetained"), recovery.output());
        assertTrue(recovery.property("profile.javaVersion").startsWith("17"), recovery.output());
    }

    private Process startWorkload(Path trial, Path output) throws IOException {
        String executable = System.getProperty("ozimdb.javaExecutable");
        assertNotNull(executable, "ozimdb.javaExecutable");
        List<Path> modulePath = storageModulePath();
        List<String> command = new ArrayList<>(List.of(
                executable,
                "--module-path", ModulePaths.join(modulePath),
                "--module", MODULE + "/" + MAIN,
                trial.toString(), "NONE", "workload", "oversized",
                "AFTER_PARTIAL_WRITE", "segment-0000000000000002.log", "1", "minusOne", "256"));
        return new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(output.toFile())
                .start();
    }

    private static List<Path> storageModulePath() {
        List<Path> path = new ArrayList<>(NamedModules.artifactsExcept(
                "ozimdb-internal-engine", "ozimdb", "ozimdb-cli", "ozimdb-examples"));
        String fixtureClasses = System.getProperty("ozimdb.logFixtureClasses");
        assertNotNull(fixtureClasses, "ozimdb.logFixtureClasses");
        path.add(Path.of(fixtureClasses));
        return path;
    }
}
