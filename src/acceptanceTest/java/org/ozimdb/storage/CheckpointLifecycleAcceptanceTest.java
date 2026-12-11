package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves the capture terminal cut and close joining of automatic checkpoints. */
class CheckpointLifecycleAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void captureWaitsForTheActiveTerminalAndNeverIncludesItsOverlay() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("capture-wait-database"),
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory, options),
                "scenario=capture-wait"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());
            assertEquals("false", result.property("captureWait.beforeTerminal"),
                    "No generation is published while a write transaction is active");
            assertEquals("A0|0", result.property("captureWait.fresh"),
                    "The rolled-back overlay never enters the frozen state");
            CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(result.property("checkpoint.2.hex")));
            assertEquals(1, checkpoint.transactionId());
            assertEquals(2, checkpoint.transactionHighWater(),
                    "Capture resumes after the ABORT and includes its allocator reservation");
        });

    }

    @Test
    void automaticCadencePublishesAndCloseJoinsTheInFlightWork() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("automatic-close-database"),
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory, options),
                "scenario=automatic-close",
                "cadence=2",
                "watch=true"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());
            assertEquals("false", result.property("automaticClose.doneBeforeRelease"),
                    "Close waits rather than releasing the lease underneath publication");
            assertEquals("true", result.property("automaticClose.joined"));
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
            assertEquals(2, manifest.checkpointSequence());
            assertEquals(2, manifest.transactionId(), "The second committed transaction triggers the fixture cadence");
        });

    }
}
