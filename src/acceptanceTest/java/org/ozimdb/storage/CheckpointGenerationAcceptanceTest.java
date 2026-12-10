package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves monotonic generation gaps and fail-closed sequence exhaustion. */
class CheckpointGenerationAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void theNextSequenceExceedsEveryRetainedFinalIncludingUnreferencedGenerations() {
        ModulePathProcess.Result result = CheckpointFixture.run(
                workspace, workspace.resolve("gap-database"), "scenario=gap");

        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("3", result.property("checkpoint.count"));
        CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(result.property("checkpoint.8.hex")));
        ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
        assertEquals(8, checkpoint.sequence(), "A retained generation gap is never reused");
        assertEquals(8, manifest.checkpointSequence());
        assertEquals(1, manifest.transactionId());
    }

    @Test
    void sequenceOverflowFailsBeforeEncodingWithoutPoisoningTheHandle() {
        ModulePathProcess.Result result = CheckpointFixture.run(
                workspace, workspace.resolve("overflow-database"), "scenario=overflow");

        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("PUBLICATION_FAILED", result.property("overflow.code"));
        assertEquals("opened", result.property("overflow.session"));
        assertEquals("2", result.property("checkpoint.count"),
                "The exhausted maximum and genesis remain; no wrapped generation is created");
        ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
        assertEquals(1, manifest.checkpointSequence());
    }
}
