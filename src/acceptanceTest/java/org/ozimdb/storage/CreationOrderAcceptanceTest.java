package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the durable-operation order a real creation performs.
 *
 * <p>The engine is decorated with the recording seam through the test-support
 * façade, so the observed trace is the ordering the crash matrix injects at:
 * the capability probe, the {@code LOCK} metadata, the checkpoint temporary and
 * its immutable name, the manifest temporary and its replacement, and the
 * creation-time durability confirmation.</p>
 */
class CreationOrderAcceptanceTest {

    private static final String CHECKPOINT = "checkpoints/checkpoint-0000000000000001.bin";

    @TempDir
    static Path workspace;

    private static List<Operation> operations;

    @BeforeAll
    static void create() {
        ModulePathProcess.Result result = CreationFixture.run(
                workspace, workspace.resolve("database"), "watch=true");
        assertEquals("opened", result.property("outcome"));
        operations = operations(result);
    }

    @Test
    void theCapabilityProbeRunsBeforeTheLeaseMetadataAndGenesis() {
        int probeWrite = first(operation -> operation.kind().equals("WRITE")
                && operation.artifact().matches("probe-[0-9a-f-]{36}"));
        int probeTemporary = first(operation -> operation.kind().equals("WRITE")
                && operation.artifact().matches("\\.probe-[0-9a-f-]{36}\\.tmp-[0-9a-f-]{36}"));
        int probeForce = first(operation -> operation.kind().equals("FORCE")
                && operation.artifact().startsWith(".probe-"));
        int probeMove = first(operation -> operation.kind().equals("ATOMIC_MOVE")
                && operation.artifact().matches("probe-[0-9a-f-]{36}"));
        int probeSync = indexOf(probeMove, operation -> operation.kind().equals("SYNC_DIRECTORY")
                && operation.artifact().equals("."));
        int lockWrite = first(operation -> operation.kind().equals("WRITE")
                && operation.artifact().equals("LOCK"));
        int lockTruncate = first(operation -> operation.kind().equals("TRUNCATE")
                && operation.artifact().equals("LOCK"));
        int lockForce = first(operation -> operation.kind().equals("FORCE")
                && operation.artifact().equals("LOCK"));

        assertTrue(probeWrite >= 0, "The probe target is written");
        assertTrue(probeTemporary > probeWrite, "The probe temporary follows the target");
        assertTrue(probeForce > probeTemporary, "The probe temporary is forced");
        assertTrue(probeMove > probeForce, "The probe atomically replaces its target");
        assertTrue(probeSync > probeMove, "The probe directory is synchronized");
        assertTrue(lockWrite > probeSync, "LOCK metadata follows a successful probe");
        assertTrue(lockTruncate > lockWrite, "The LOCK metadata is truncated to its exact layout");
        assertTrue(lockForce > lockTruncate, "The LOCK metadata is forced");
    }

    @Test
    void theCheckpointIsPublishedBeforeTheManifestThatBindsIt() {
        int checkpointWrite = first(operation -> operation.kind().equals("WRITE")
                && operation.artifact().matches("checkpoints/\\.checkpoint-0000000000000001\\.bin\\.tmp-[0-9a-f-]{36}"));
        int checkpointForce = first(operation -> operation.kind().equals("FORCE")
                && operation.artifact().contains(".checkpoint-0000000000000001.bin.tmp-"));
        int checkpointMove = first(operation -> operation.kind().equals("ATOMIC_MOVE")
                && operation.artifact().equals(CHECKPOINT));
        int checkpointSync = indexOf(checkpointMove, operation -> operation.kind().equals("SYNC_DIRECTORY")
                && operation.artifact().equals("checkpoints"));
        int manifestWrite = first(operation -> operation.kind().equals("WRITE")
                && operation.artifact().matches("\\.MANIFEST\\.tmp-[0-9a-f-]{36}"));
        int manifestForce = first(operation -> operation.kind().equals("FORCE")
                && operation.artifact().startsWith(".MANIFEST.tmp-"));
        int manifestMove = first(operation -> operation.kind().equals("ATOMIC_MOVE")
                && operation.artifact().equals("MANIFEST"));

        assertTrue(checkpointWrite >= 0, "The checkpoint temporary is written");
        assertTrue(checkpointForce > checkpointWrite, "The temporary is forced before the move");
        assertTrue(checkpointMove > checkpointForce, "The checkpoint is moved to its immutable name");
        assertTrue(checkpointSync > checkpointMove, "The checkpoint directory is synchronized after the rename");
        assertTrue(manifestWrite > checkpointSync, "The manifest is written only after the checkpoint name is durable");
        assertTrue(manifestForce > manifestWrite, "The manifest temporary is forced");
        assertTrue(manifestMove > manifestForce, "The manifest atomically replaces MANIFEST");
        int databaseSync = indexOf(manifestMove, operation -> operation.kind().equals("SYNC_DIRECTORY")
                && operation.artifact().equals("."));
        assertTrue(databaseSync > manifestMove, "The database directory is synchronized after the replacement");
    }

    @Test
    void theGenesisPairIsConfirmedDurableBeforeTheHandleReturns() {
        int manifestMove = first(operation -> operation.kind().equals("ATOMIC_MOVE")
                && operation.artifact().equals("MANIFEST"));
        int confirmedCheckpoint = indexOf(manifestMove, operation -> operation.kind().equals("FORCE")
                && operation.artifact().equals(CHECKPOINT));
        int confirmedCheckpoints = indexOf(confirmedCheckpoint, operation -> operation.kind().equals("SYNC_DIRECTORY")
                && operation.artifact().equals("checkpoints"));
        int confirmedManifest = indexOf(confirmedCheckpoints, operation -> operation.kind().equals("FORCE")
                && operation.artifact().equals("MANIFEST"));
        int confirmedDatabase = indexOf(confirmedManifest, operation -> operation.kind().equals("SYNC_DIRECTORY")
                && operation.artifact().equals("."));

        assertTrue(confirmedCheckpoint > manifestMove, "The checkpoint is re-forced after publication");
        assertTrue(confirmedCheckpoints > confirmedCheckpoint, "The checkpoint directory is re-confirmed");
        assertTrue(confirmedManifest > confirmedCheckpoints, "The manifest is re-forced");
        assertTrue(confirmedDatabase > confirmedManifest, "The database directory is re-confirmed last");
    }

    @Test
    void noCopyDeleteOrUnexpectedOperationIsUsed() {
        List<String> kinds = operations.stream().map(Operation::kind).distinct().toList();
        for (String kind : kinds) {
            assertTrue(
                    List.of("WRITE", "TRUNCATE", "FORCE", "ATOMIC_MOVE", "SYNC_DIRECTORY", "PUBLISH_COMMIT", "RELEASE_LOCK")
                            .contains(kind),
                    "Unexpected seam operation: " + kind);
        }
        long truncations = operations.stream().filter(operation -> operation.kind().equals("TRUNCATE")).count();
        assertEquals(1, truncations, "Only the diagnostic LOCK metadata is truncated");
        assertTrue(
                operations.stream().allMatch(operation -> operation.kind().equals("TRUNCATE")
                        ? operation.artifact().equals("LOCK")
                        : true),
                "No authoritative artifact is truncated during creation");
    }

    private static int first(Predicate<Operation> predicate) {
        for (Operation operation : operations) {
            if (predicate.test(operation)) {
                return operation.index();
            }
        }
        return -1;
    }

    private static int indexOf(int after, Predicate<Operation> predicate) {
        for (Operation operation : operations) {
            if (operation.index() > after && predicate.test(operation)) {
                return operation.index();
            }
        }
        return -1;
    }

    private static List<Operation> operations(ModulePathProcess.Result result) {
        int count = Integer.parseInt(result.property("op.count"));
        List<Operation> operations = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            String offset = result.property("op." + index + ".offset");
            operations.add(new Operation(
                    index,
                    result.property("op." + index + ".kind"),
                    result.property("op." + index + ".artifact"),
                    offset == null || offset.equals("null") ? null : Long.parseLong(offset)));
        }
        return operations;
    }

    private record Operation(int index, String kind, String artifact, Long offset) {
    }
}
