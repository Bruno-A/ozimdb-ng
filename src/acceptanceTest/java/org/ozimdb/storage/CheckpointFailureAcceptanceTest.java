package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves bounded failure, ambiguous poison, and old/new Manifest behavior. */
class CheckpointFailureAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void aSecondKnownFailureStopsTheLoopAndALaterTriggerStartsANewGeneration() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("double-failure-database"),
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory, options),
                "scenario=double-failure",
                "watch=true"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());
            assertEquals("PUBLICATION_FAILED", result.property("doubleFailure.firstCode"));
            assertEquals("opened", result.property("doubleFailure.session"));
            ManifestView old = ManifestView.parse(LogBytes.unhex(result.property("doubleFailure.oldManifest")));
            assertEquals(1, old.checkpointSequence(), "Two pre-Manifest failures leave genesis authoritative");
            ManifestView current = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
            assertEquals(3, current.checkpointSequence(),
                    "A later trigger leaves the failed immutable generation behind and advances");
            assertEquals("3", result.property("checkpoint.count"));
            assertEquals(4, countOperations(result, "ATOMIC_MOVE", "MANIFEST"),
                    "Genesis, exactly two failed attempts, and the later trigger; there is no retry loop");
        });

    }

    @Test
    void anAmbiguousCheckpointMovePoisonsWithoutRetryOrManifestReplacement() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("ambiguous-database"),
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory, options),
                "scenario=ambiguous",
                "watch=true"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());
            assertEquals("UNKNOWN_PUBLICATION_OUTCOME", result.property("ambiguous.code"));
            assertEquals("TRANSACTION_POISONED", result.property("ambiguous.session"));
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
            assertEquals(1, manifest.checkpointSequence(), "The old Manifest remains authoritative");
            CheckpointView orphan = CheckpointView.parse(LogBytes.unhex(result.property("checkpoint.2.hex")));
            assertEquals(1, orphan.transactionId(), "The complete final generation is retained");
            assertEquals(1, countOperations(result, "ATOMIC_MOVE", "checkpoints/checkpoint-0000000000000002.bin"),
                    "An ambiguous outcome has no same-handle retry");
            assertEquals(1, countOperations(result, "ATOMIC_MOVE", "MANIFEST"),
                    "Only genesis replaced the Manifest; the poisoned checkpoint stops before replacement");
        });

    }

    private static int countOperations(ModulePathProcess.Result result, String kind, String artifact) {
        int matches = 0;
        int operations = Integer.parseInt(result.property("op.count"));
        for (int index = 0; index < operations; index++) {
            if (result.property("op." + index + ".kind").equals(kind)
                    && result.property("op." + index + ".artifact").equals(artifact)) {
                matches++;
            }
        }
        return matches;
    }
}
