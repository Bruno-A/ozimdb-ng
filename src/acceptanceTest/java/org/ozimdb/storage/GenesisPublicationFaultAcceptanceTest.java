package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the genesis publication boundaries fail closed.
 *
 * <p>The fixture drives the production publication classes through the
 * deterministic fault driver, so CR-04 to CR-07 are exercised directly: a failed
 * temporary write or force never renames, a failed move leaves no final artifact,
 * a move that took effect before the exception leaves a complete artifact, and a
 * failed Manifest replacement preserves the previous Manifest. The fixture takes
 * the Integrity Mode under test, so every boundary proves the same outcome in
 * all three modes.</p>
 */
class GenesisPublicationFaultAcceptanceTest {

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("genesis-faults", directory);
    }

    @Test
    void aCheckpointTemporaryFailureNeverPublishesAGeneration() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertCheckpoint(output, mode, "write-before", "absent", "0");
            assertCheckpoint(output, mode, "write-after", "absent", "1");
            assertCheckpoint(output, mode, "force-before", "absent", "1");
            assertCheckpoint(output, mode, "move-before", "absent", "1");
        });
    }

    @Test
    void aCheckpointMoveThatTookEffectLeavesACompleteGeneration() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertCheckpoint(output, mode, "move-after", "present", "0");
            assertCheckpoint(output, mode, "sync-before", "present", "0");
        });
    }

    @Test
    void aManifestTemporaryFailureNeverPublishesAManifest() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertManifest(output, mode, "write-before", "absent", "0");
            assertManifest(output, mode, "write-after", "absent", "1");
            assertManifest(output, mode, "force-before", "absent", "1");
            assertManifest(output, mode, "move-before", "absent", "1");
        });
    }

    @Test
    void aManifestMoveThatTookEffectLeavesAValidManifest() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertManifest(output, mode, "move-after", "present", "0");
            assertManifest(output, mode, "sync-before", "present", "0");
        });
    }

    @Test
    void aFailedReplacementPreservesThePreviousManifest() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("AMBIGUOUS_DURABLE_OUTCOME", output.property("case.replace.outcome"), "in " + mode);
            assertEquals("unchanged", output.property("case.replace.manifest"),
                    "No copy, delete, or partial replacement may be observable in " + mode);
        });
    }

    private static void assertCheckpoint(
            ModulePathProcess.Result output, IntegrityMode mode, String name, String presence, String temps) {
        String prefix = "case.checkpoint." + name + ".";
        assertEquals("AMBIGUOUS_DURABLE_OUTCOME", output.property(prefix + "outcome"), "in " + mode);
        assertEquals(presence, output.property(prefix + "checkpoint"), "in " + mode);
        assertEquals(temps, output.property(prefix + "temps"), "in " + mode);
        if ("present".equals(presence)) {
            CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(output.property(prefix + "hex")));
            assertEquals(1, checkpoint.sequence(), "in " + mode);
            assertTrue(checkpoint.blocks().size() >= 3, "in " + mode);
        }
    }

    private static void assertManifest(
            ModulePathProcess.Result output, IntegrityMode mode, String name, String presence, String temps) {
        String prefix = "case.manifest." + name + ".";
        assertEquals("AMBIGUOUS_DURABLE_OUTCOME", output.property(prefix + "outcome"), "in " + mode);
        assertEquals(presence, output.property(prefix + "manifest"), "in " + mode);
        assertEquals(temps, output.property(prefix + "temps"), "in " + mode);
        if ("present".equals(presence)) {
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(output.property(prefix + "hex")));
            assertEquals(1, manifest.checkpointSequence(), "in " + mode);
            assertEquals(0, manifest.transactionId(), "in " + mode);
        }
    }
}
