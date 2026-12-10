package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves single-flight publication, writer release, and dirty coalescing. */
class CheckpointSingleFlightAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void concurrentTriggersProduceOneFollowUpAndNeverMoveTheManifestBackward() {
        ModulePathProcess.Result result = CheckpointFixture.run(
                workspace, workspace.resolve("database"), "scenario=coalesce", "watch=true");

        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("A3|3", result.property("coalesce.committedDuringIo"),
                "Checkpoint file I/O does not hold the serialized writer position");
        assertEquals("A3|3", result.property("coalesce.fresh"));
        assertEquals("3", result.property("checkpoint.count"),
                "Genesis, the in-flight generation, and exactly one coalesced follow-up are retained");
        assertNull(result.property("checkpoint.4.hex"), "Additional triggers do not create additional flights");

        CheckpointView first = CheckpointView.parse(LogBytes.unhex(result.property("checkpoint.2.hex")));
        CheckpointView followUp = CheckpointView.parse(LogBytes.unhex(result.property("checkpoint.3.hex")));
        ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
        assertEquals(1, first.transactionId(), "The first capture froze the pre-publication state");
        assertEquals(4, followUp.transactionId(), "The one follow-up captures the latest advanced state");
        assertEquals(3, manifest.checkpointSequence(), "An older capture never replaces a newer Manifest");
        assertEquals(4, manifest.transactionId());
    }
}
