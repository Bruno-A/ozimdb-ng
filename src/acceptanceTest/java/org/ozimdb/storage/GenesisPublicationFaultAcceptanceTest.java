package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the genesis publication boundaries fail closed.
 *
 * <p>The fixture drives the production publication classes through the
 * deterministic fault driver, so CR-04 to CR-07 are exercised directly: a failed
 * temporary write or force never renames, a failed move leaves no final artifact,
 * a move that took effect before the exception leaves a complete artifact, and a
 * failed Manifest replacement preserves the previous Manifest.</p>
 */
class GenesisPublicationFaultAcceptanceTest {

    @TempDir
    static Path directory;

    private static ModulePathProcess.Result result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModule.run("genesis-faults", directory);
    }

    @Test
    void aCheckpointTemporaryFailureNeverPublishesAGeneration() {
        assertCheckpoint("write-before", "absent", "0");
        assertCheckpoint("write-after", "absent", "1");
        assertCheckpoint("force-before", "absent", "1");
        assertCheckpoint("move-before", "absent", "1");
    }

    @Test
    void aCheckpointMoveThatTookEffectLeavesACompleteGeneration() {
        assertCheckpoint("move-after", "present", "0");
        assertCheckpoint("sync-before", "present", "0");
    }

    @Test
    void aManifestTemporaryFailureNeverPublishesAManifest() {
        assertManifest("write-before", "absent", "0");
        assertManifest("write-after", "absent", "1");
        assertManifest("force-before", "absent", "1");
        assertManifest("move-before", "absent", "1");
    }

    @Test
    void aManifestMoveThatTookEffectLeavesAValidManifest() {
        assertManifest("move-after", "present", "0");
        assertManifest("sync-before", "present", "0");
    }

    @Test
    void aFailedReplacementPreservesThePreviousManifest() {
        assertEquals("AMBIGUOUS_DURABLE_OUTCOME", result.property("case.replace.outcome"));
        assertEquals("unchanged", result.property("case.replace.manifest"),
                "No copy, delete, or partial replacement may be observable");
    }

    private static void assertCheckpoint(String name, String presence, String temps) {
        String prefix = "case.checkpoint." + name + ".";
        assertEquals("AMBIGUOUS_DURABLE_OUTCOME", result.property(prefix + "outcome"));
        assertEquals(presence, result.property(prefix + "checkpoint"));
        assertEquals(temps, result.property(prefix + "temps"));
        if ("present".equals(presence)) {
            CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(result.property(prefix + "hex")));
            assertEquals(1, checkpoint.sequence());
            assertTrue(checkpoint.blocks().size() >= 3);
        }
    }

    private static void assertManifest(String name, String presence, String temps) {
        String prefix = "case.manifest." + name + ".";
        assertEquals("AMBIGUOUS_DURABLE_OUTCOME", result.property(prefix + "outcome"));
        assertEquals(presence, result.property(prefix + "manifest"));
        assertEquals(temps, result.property(prefix + "temps"));
        if ("present".equals(presence)) {
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property(prefix + "hex")));
            assertEquals(1, manifest.checkpointSequence());
            assertEquals(0, manifest.transactionId());
        }
    }
}
