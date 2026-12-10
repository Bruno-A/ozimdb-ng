package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves read-only open classification, eligible repair, and every confirmation barrier. */
class RecoveryConfirmationAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void aCleanReopenConfirmsSegmentsThenCheckpointThenManifestBeforeActivation() throws Exception {
        ModulePathProcess.Result result = RecoveryFixture.run(
                workspace, database("clean"), "scenario=confirm-clean");

        assertEquals("A|1", result.property("state"));
        assertEquals("6", result.property("open.op.count"));
        assertOrder(result, "open", List.of(
                "FORCE:mutations/segment-0000000000000001.log",
                "SYNC_DIRECTORY:mutations",
                "FORCE:checkpoints/checkpoint-0000000000000001.bin",
                "SYNC_DIRECTORY:checkpoints",
                "FORCE:MANIFEST",
                "SYNC_DIRECTORY:."));
    }

    @Test
    void repairFinishesBeforeTheFullConfirmationPassAndTheNextAppend() throws Exception {
        ModulePathProcess.Result result = RecoveryFixture.run(
                workspace, database("repair"), "scenario=confirm-repair");

        assertEquals("A|1", result.property("state"), "The committed prefix survives the aborted tail");
        assertEquals("3", result.property("nextTransaction"), "The repaired reservation ID stays consumed");
        assertEquals("10", result.property("open.op.count"));
        assertEquals("TRUNCATE,FORCE,WRITE,FORCE", kinds(result, "open", 0, 4));
        assertOrder(result, "open", List.of(
                "FORCE:mutations/segment-0000000000000001.log",
                "SYNC_DIRECTORY:mutations",
                "FORCE:checkpoints/checkpoint-0000000000000001.bin",
                "SYNC_DIRECTORY:checkpoints",
                "FORCE:MANIFEST",
                "SYNC_DIRECTORY:."));
    }

    @Test
    void aCompleteEmptyRotatedSegmentIsAcceptedAndConfirmed() throws Exception {
        ModulePathProcess.Result result = RecoveryFixture.run(
                workspace, database("empty-segment"), "scenario=confirm-empty-segment");

        assertEquals("A|1", result.property("state"));
        assertEquals("7", result.property("open.op.count"));
        assertOrder(result, "open", List.of(
                "FORCE:mutations/segment-0000000000000001.log",
                "FORCE:mutations/segment-0000000000000002.log",
                "SYNC_DIRECTORY:mutations",
                "FORCE:checkpoints/checkpoint-0000000000000001.bin",
                "SYNC_DIRECTORY:checkpoints",
                "FORCE:MANIFEST",
                "SYNC_DIRECTORY:."));
    }

    @Test
    void definitiveCorruptionIsClassifiedWithoutAnyDurableMutation() throws Exception {
        ModulePathProcess.Result result = RecoveryFixture.run(
                workspace, database("fatal"), "scenario=fatal-classification");

        assertEquals("CORRUPTION_DETECTED", result.property("failure.code"));
        assertEquals("true", result.property("failure.unchanged"));
        assertEquals("1", result.property("open.op.count"));
        assertEquals("RELEASE_LOCK", result.property("open.op.0.kind"));
    }

    @Test
    void aConfirmationFailureReturnsNoHandleAndALaterOpenRepeatsTheBarriers() throws Exception {
        ModulePathProcess.Result result = RecoveryFixture.run(
                workspace, database("confirmation-failure"), "scenario=confirmation-failure");

        assertEquals("UNKNOWN_PUBLICATION_OUTCOME", result.property("failure.code"));
        assertTrue(Integer.parseInt(result.property("failure.faults")) > 0);
        assertEquals("A|1", result.property("retry.state"));
    }

    @Test
    void aValidCrcDoesNotHideABrokenHashChainLink() throws Exception {
        ModulePathProcess.Result result = RecoveryFixture.run(
                workspace, database("chain"), "scenario=corrupt-chain", "mode=HASH_CHAIN");

        assertEquals("CORRUPTION_DETECTED", result.property("failure.code"));
        assertEquals("true", result.property("failure.unchanged"));
        assertEquals("RELEASE_LOCK", result.property("open.op.0.kind"));
    }

    @Test
    void aValidCrcDoesNotHideABrokenSignedCommit() throws Exception {
        ModulePathProcess.Result result = RecoveryFixture.run(
                workspace, database("signature"), "scenario=corrupt-signature", "mode=SIGNED_HASH_CHAIN");

        assertEquals("VERIFICATION_FAILED", result.property("failure.code"));
        assertEquals("true", result.property("failure.unchanged"));
        assertEquals("RELEASE_LOCK", result.property("open.op.0.kind"));
    }

    private static void assertOrder(ModulePathProcess.Result result, String prefix, List<String> expected) {
        int previous = -1;
        for (String entry : expected) {
            int separator = entry.indexOf(':');
            String kind = entry.substring(0, separator);
            String artifact = entry.substring(separator + 1);
            int found = -1;
            for (int index = previous + 1; index < Integer.parseInt(result.property(prefix + ".op.count")); index++) {
                if (kind.equals(result.property(prefix + ".op." + index + ".kind"))
                        && artifact.equals(result.property(prefix + ".op." + index + ".artifact"))) {
                    found = index;
                    break;
                }
            }
            assertTrue(found > previous, "Missing or out-of-order operation " + entry);
            previous = found;
        }
    }

    private static String kinds(ModulePathProcess.Result result, String prefix, int start, int count) {
        List<String> kinds = new ArrayList<>();
        for (int index = start; index < start + count; index++) {
            kinds.add(result.property(prefix + ".op." + index + ".kind"));
        }
        return String.join(",", kinds);
    }

    private static Path database(String name) throws IOException {
        return Files.createDirectories(workspace.resolve(name)).resolve("database");
    }
}
