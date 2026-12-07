package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.ozim.db.test.support.fault.DurableState;
import org.ozim.db.test.support.fault.FaultEvent;
import org.ozim.db.test.support.fault.FaultPlan;
import org.ozim.db.test.support.fault.FaultRecord;
import org.ozim.db.test.support.fault.FaultRecorder;
import org.ozim.db.test.support.fault.InjectionMode;
import org.ozim.db.test.support.fault.VisibleState;
import org.ozim.db.test.support.storage.DurableStorageFaultDriver;
import org.ozim.db.test.support.storage.RecordingDurableStorage;

/**
 * Proves the deterministic injection semantics of the fault driver.
 *
 * <p>The driver decorates the production durable-storage seam and injects
 * exactly one planned failure while keeping the evidence of every boundary it
 * reached: the visible state, the durable states a crash may contain, and the
 * next permitted operation.</p>
 */
class FaultDriverContractAcceptanceTest {

    private static final Path ARTIFACT = Path.of("segment-0001.log");

    @Test
    void aFaultBeforeTheOperationLeavesTheArtifactUnchanged() {
        RecordingDurableStorage seam = new RecordingDurableStorage();
        FaultRecorder recorder = new FaultRecorder();
        DurableStorageFaultDriver driver = new DurableStorageFaultDriver(
                seam, FaultPlan.at(FaultEvent.BEFORE_FORCE, InjectionMode.BEFORE), recorder, () -> {
        });

        assertThrows(IOException.class, () -> driver.force(ARTIFACT));

        assertTrue(seam.of(RecordingDurableStorage.Kind.FORCE).isEmpty(), "the real force must not run");
        FaultRecord record = single(recorder, FaultEvent.BEFORE_FORCE);
        assertEquals(VisibleState.UNCHANGED, record.visibleState());
        assertEquals(List.of(DurableState.UNCHANGED), record.durableStates());
        assertEquals("retry the force", record.expectedNextPermittedOperation());
    }

    @Test
    void aPartialWriteStopsAtTheDeclaredByteCount() throws IOException {
        RecordingDurableStorage seam = new RecordingDurableStorage();
        FaultRecorder recorder = new FaultRecorder();
        DurableStorageFaultDriver driver = new DurableStorageFaultDriver(
                seam,
                FaultPlan.at(FaultEvent.AFTER_PARTIAL_WRITE, InjectionMode.PARTIAL).withPartialByteCount(3),
                recorder,
                () -> {
                });

        driver.write(ARTIFACT, new byte[] {1, 2, 3, 4, 5}, 0);

        assertEquals(1, seam.of(RecordingDurableStorage.Kind.WRITE).size(), "the write must reach the seam exactly once");
        assertArrayEquals(new byte[] {1, 2, 3}, seam.writtenContent().get(0),
                "the write must stop at the declared partial byte count");
        FaultRecord record = single(recorder, FaultEvent.AFTER_PARTIAL_WRITE);
        assertEquals(VisibleState.PARTIAL, record.visibleState());
        assertEquals(List.of(DurableState.PARTIAL, DurableState.UNCHANGED), record.durableStates());
    }

    @Test
    void aPartialTruncationStopsAtTheDeclaredByteCount() throws IOException {
        RecordingDurableStorage seam = new RecordingDurableStorage();
        FaultRecorder recorder = new FaultRecorder();
        DurableStorageFaultDriver driver = new DurableStorageFaultDriver(
                seam,
                FaultPlan.at(FaultEvent.AFTER_PARTIAL_TRUNCATE, InjectionMode.PARTIAL).withPartialByteCount(7),
                recorder,
                () -> {
                });

        driver.truncate(ARTIFACT, 100);

        List<RecordingDurableStorage.Operation> truncations = seam.of(RecordingDurableStorage.Kind.TRUNCATE);
        assertEquals(1, truncations.size(), "the truncation must reach the seam exactly once");
        assertEquals(7L, truncations.get(0).length(), "the truncation must stop at the declared byte count");
        FaultRecord record = single(recorder, FaultEvent.AFTER_PARTIAL_TRUNCATE);
        assertEquals(VisibleState.PARTIAL, record.visibleState());
    }

    @Test
    void anAmbiguousFailureKeepsTheEffectAndFailsTheCaller() throws IOException {
        RecordingDurableStorage seam = new RecordingDurableStorage();
        FaultRecorder recorder = new FaultRecorder();
        DurableStorageFaultDriver driver = new DurableStorageFaultDriver(
                seam, FaultPlan.at(FaultEvent.AFTER_FULL_WRITE, InjectionMode.AFTER), recorder, () -> {
        });

        assertThrows(IOException.class, () -> driver.write(ARTIFACT, new byte[] {1, 2, 3}, 0));

        assertEquals(1, seam.of(RecordingDurableStorage.Kind.WRITE).size(), "the write must take effect before the ambiguous failure");
        FaultRecord record = single(recorder, FaultEvent.AFTER_FULL_WRITE);
        assertEquals(VisibleState.COMPLETE, record.visibleState());
        assertEquals(List.of(DurableState.COMPLETE, DurableState.UNCHANGED), record.durableStates());
    }

    @Test
    void aCrashBoundaryEndsTheProcessWithoutCleanupPaths() throws IOException {
        RecordingDurableStorage seam = new RecordingDurableStorage();
        FaultRecorder recorder = new FaultRecorder();
        List<String> crashes = new ArrayList<>();
        DurableStorageFaultDriver driver = new DurableStorageFaultDriver(
                seam,
                FaultPlan.at(FaultEvent.BEFORE_COMMIT_PUBLICATION, InjectionMode.CRASH),
                recorder,
                () -> crashes.add("halted"));

        assertThrows(RuntimeException.class, () -> driver.publishCommit(ARTIFACT, 7));

        assertEquals(List.of("halted"), crashes, "the crash action must run");
        assertTrue(seam.of(RecordingDurableStorage.Kind.PUBLISH_COMMIT).isEmpty(), "the publication must not run after the crash");
        assertEquals(1, recorder.records(FaultEvent.BEFORE_COMMIT_PUBLICATION).size());
    }

    @Test
    void anEmptyPlanLetsEveryOperationThrough() throws IOException {
        RecordingDurableStorage seam = new RecordingDurableStorage();
        FaultRecorder recorder = new FaultRecorder();
        DurableStorageFaultDriver driver = new DurableStorageFaultDriver(seam, FaultPlan.none(), recorder, () -> {
        });

        driver.write(ARTIFACT, new byte[] {1}, 0);
        driver.force(ARTIFACT);
        driver.syncDirectory(ARTIFACT.getParent());
        driver.releaseLock(ARTIFACT);

        assertEquals(1, seam.of(RecordingDurableStorage.Kind.WRITE).size());
        assertEquals(1, seam.of(RecordingDurableStorage.Kind.FORCE).size());
        assertEquals(1, seam.of(RecordingDurableStorage.Kind.SYNC_DIRECTORY).size());
        assertEquals(1, seam.of(RecordingDurableStorage.Kind.RELEASE_LOCK).size());
    }

    private static FaultRecord single(FaultRecorder recorder, FaultEvent event) {
        List<FaultRecord> records = recorder.records(event);
        assertEquals(1, records.size(), "the boundary must be recorded exactly once");
        return records.get(0);
    }
}
