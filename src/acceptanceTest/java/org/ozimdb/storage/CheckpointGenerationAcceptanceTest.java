package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves monotonic generation gaps and fail-closed sequence exhaustion. */
class CheckpointGenerationAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void theNextSequenceExceedsEveryRetainedFinalIncludingUnreferencedGenerations() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("gap-database"),
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory, options),
                "scenario=gap"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());
            assertEquals("3", result.property("checkpoint.count"));
            CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(result.property("checkpoint.8.hex")));
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
            assertEquals(8, checkpoint.sequence(), "A retained generation gap is never reused");
            assertEquals(8, manifest.checkpointSequence());
            assertEquals(1, manifest.transactionId());
        });

    }

    @Test
    void sequenceOverflowFailsBeforeEncodingWithoutPoisoningTheHandle() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("overflow-database"),
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory, options),
                "scenario=overflow"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());
            assertEquals("PUBLICATION_FAILED", result.property("overflow.code"));
            assertEquals("opened", result.property("overflow.session"));
            assertEquals("2", result.property("checkpoint.count"),
                    "The exhausted maximum and genesis remain; no wrapped generation is created");
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
            assertEquals(1, manifest.checkpointSequence());
        });

    }
}
