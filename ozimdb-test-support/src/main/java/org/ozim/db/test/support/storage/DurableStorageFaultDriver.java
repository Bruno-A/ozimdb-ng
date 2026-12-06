package org.ozim.db.test.support.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.ozim.db.internal.storage.seam.DurableStorage;
import org.ozim.db.test.support.fault.DurableState;
import org.ozim.db.test.support.fault.FaultCrashException;
import org.ozim.db.test.support.fault.FaultDriver;
import org.ozim.db.test.support.fault.FaultEvent;
import org.ozim.db.test.support.fault.FaultPlan;
import org.ozim.db.test.support.fault.FaultPoint;
import org.ozim.db.test.support.fault.FaultRecord;
import org.ozim.db.test.support.fault.FaultRecorder;
import org.ozim.db.test.support.fault.InjectionMode;
import org.ozim.db.test.support.fault.VisibleState;

/**
 * The deterministic fault driver that decorates the narrow durable-storage seam.
 *
 * <p>The driver injects exactly one planned failure and keeps the evidence of
 * every boundary it reached. A read after a failed force proves nothing about
 * durability, so the driver records the visible state and the durable states a
 * crash image may contain separately.</p>
 *
 * <p>This class is not compatibility API. It is test infrastructure.</p>
 */
public final class DurableStorageFaultDriver implements DurableStorage, FaultDriver {

    private final DurableStorage delegate;
    private final FaultPlan plan;
    private final FaultRecorder recorder;
    private final Runnable crashAction;

    /**
     * Creates a driver.
     *
     * @param delegate the seam that performs the real operation
     * @param plan the planned injection
     * @param recorder the recorder that keeps the reached boundaries
     * @param crashAction the action that ends the process at a crash boundary
     */
    public DurableStorageFaultDriver(
            DurableStorage delegate, FaultPlan plan, FaultRecorder recorder, Runnable crashAction) {
        this.delegate = Objects.requireNonNull(delegate, "Delegate seam cannot be null");
        this.plan = Objects.requireNonNull(plan, "Fault plan cannot be null");
        this.recorder = Objects.requireNonNull(recorder, "Fault recorder cannot be null");
        this.crashAction = Objects.requireNonNull(crashAction, "Crash action cannot be null");
    }

    /**
     * Creates a driver that raises a crash failure inside the test process.
     *
     * @param delegate the seam that performs the real operation
     * @param plan the planned injection
     * @param recorder the recorder that keeps the reached boundaries
     */
    public DurableStorageFaultDriver(DurableStorage delegate, FaultPlan plan, FaultRecorder recorder) {
        this(delegate, plan, recorder, () -> {
        });
    }

    /**
     * Returns the recorder that keeps the reached boundaries.
     *
     * @return the recorder
     */
    public FaultRecorder recorder() {
        return recorder;
    }

    @Override
    public void reached(FaultEvent event, FaultPoint point) throws IOException {
        Objects.requireNonNull(event, "Fault event cannot be null");
        Objects.requireNonNull(point, "Fault point cannot be null");
        inject(event, point, plan.modeAt(event).orElse(null));
    }

    @Override
    public void write(Path artifact, byte[] content, long offset) throws IOException {
        FaultPoint point = new FaultPoint(artifact, offset, (long) content.length, null);
        inject(FaultEvent.BEFORE_WRITE, point, plan.modeAt(FaultEvent.BEFORE_WRITE).orElse(null));

        InjectionMode partial = plan.modeAt(FaultEvent.AFTER_PARTIAL_WRITE).orElse(null);
        if (partial == InjectionMode.PARTIAL || partial == InjectionMode.CRASH) {
            long declared = Math.min(plan.partialByteCount(), content.length);
            delegate.write(artifact, Arrays.copyOf(content, (int) declared), offset);
            after(FaultEvent.AFTER_PARTIAL_WRITE, partial, point, VisibleState.PARTIAL,
                    List.of(DurableState.PARTIAL, DurableState.UNCHANGED));
            return;
        }

        delegate.write(artifact, content, offset);
        after(FaultEvent.AFTER_FULL_WRITE, plan.modeAt(FaultEvent.AFTER_FULL_WRITE).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE, DurableState.UNCHANGED));
    }

    @Override
    public void truncate(Path artifact, long length) throws IOException {
        FaultPoint point = new FaultPoint(artifact, length, null, null);
        inject(FaultEvent.BEFORE_TRUNCATE, point, plan.modeAt(FaultEvent.BEFORE_TRUNCATE).orElse(null));

        InjectionMode partial = plan.modeAt(FaultEvent.AFTER_PARTIAL_TRUNCATE).orElse(null);
        if (partial == InjectionMode.PARTIAL || partial == InjectionMode.CRASH) {
            long declared = Math.min(plan.partialByteCount(), length);
            delegate.truncate(artifact, declared);
            after(FaultEvent.AFTER_PARTIAL_TRUNCATE, partial, point, VisibleState.PARTIAL,
                    List.of(DurableState.PARTIAL, DurableState.UNCHANGED));
            return;
        }

        delegate.truncate(artifact, length);
        after(FaultEvent.AFTER_FULL_TRUNCATE, plan.modeAt(FaultEvent.AFTER_FULL_TRUNCATE).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE, DurableState.UNCHANGED));
    }

    @Override
    public void force(Path artifact) throws IOException {
        FaultPoint point = new FaultPoint(artifact, null, null, null);
        inject(FaultEvent.BEFORE_FORCE, point, plan.modeAt(FaultEvent.BEFORE_FORCE).orElse(null));

        try {
            delegate.force(artifact);
        } catch (IOException failure) {
            record(FaultEvent.FORCE_FAILED, InjectionMode.AFTER, point, VisibleState.COMPLETE,
                    List.of(DurableState.COMPLETE, DurableState.UNCHANGED));
            throw failure;
        }
        after(FaultEvent.AFTER_FORCE, plan.modeAt(FaultEvent.AFTER_FORCE).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE));
    }

    @Override
    public void atomicMove(Path source, Path target) throws IOException {
        FaultPoint point = new FaultPoint(target, null, null, null);
        inject(FaultEvent.BEFORE_ATOMIC_MOVE, point, plan.modeAt(FaultEvent.BEFORE_ATOMIC_MOVE).orElse(null));

        delegate.atomicMove(source, target);
        after(FaultEvent.AFTER_ATOMIC_MOVE, plan.modeAt(FaultEvent.AFTER_ATOMIC_MOVE).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE, DurableState.UNCHANGED));
    }

    @Override
    public void syncDirectory(Path directory) throws IOException {
        FaultPoint point = new FaultPoint(directory, null, null, null);
        inject(FaultEvent.BEFORE_DIRECTORY_SYNC, point,
                plan.modeAt(FaultEvent.BEFORE_DIRECTORY_SYNC).orElse(null));

        delegate.syncDirectory(directory);
        after(FaultEvent.AFTER_DIRECTORY_SYNC, plan.modeAt(FaultEvent.AFTER_DIRECTORY_SYNC).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE, DurableState.UNCHANGED));
    }

    @Override
    public void publishCommit(Path artifact, long sequence) throws IOException {
        FaultPoint point = new FaultPoint(artifact, sequence, null, null);
        inject(FaultEvent.BEFORE_COMMIT_PUBLICATION, point,
                plan.modeAt(FaultEvent.BEFORE_COMMIT_PUBLICATION).orElse(null));

        delegate.publishCommit(artifact, sequence);
        after(FaultEvent.AFTER_COMMIT_PUBLICATION, plan.modeAt(FaultEvent.AFTER_COMMIT_PUBLICATION).orElse(null),
                point, VisibleState.COMPLETE, List.of(DurableState.COMPLETE));
    }

    @Override
    public void releaseLock(Path artifact) throws IOException {
        FaultPoint point = new FaultPoint(artifact, null, null, null);
        inject(FaultEvent.BEFORE_LOCK_RELEASE, point, plan.modeAt(FaultEvent.BEFORE_LOCK_RELEASE).orElse(null));

        delegate.releaseLock(artifact);
        after(FaultEvent.AFTER_LOCK_RELEASE, plan.modeAt(FaultEvent.AFTER_LOCK_RELEASE).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE));
    }

    private void inject(FaultEvent event, FaultPoint point, InjectionMode mode) throws IOException {
        if (mode == InjectionMode.BEFORE) {
            record(event, mode, point, VisibleState.UNCHANGED, List.of(DurableState.UNCHANGED));
            throw new IOException("Injected fault before " + event);
        }
        if (mode == InjectionMode.CRASH) {
            crash(event, mode, point);
        }
    }

    private void after(
            FaultEvent event,
            InjectionMode mode,
            FaultPoint point,
            VisibleState visibleState,
            List<DurableState> durableStates)
            throws IOException {
        record(event, mode, point, visibleState, durableStates);
        if (mode == InjectionMode.AFTER) {
            throw new IOException("Injected ambiguous failure after " + event);
        }
        if (mode == InjectionMode.CRASH) {
            crash(event, mode, point);
        }
    }

    private void record(
            FaultEvent event,
            InjectionMode mode,
            FaultPoint point,
            VisibleState visibleState,
            List<DurableState> durableStates) {
        recorder.record(new FaultRecord(event, mode, point, visibleState, durableStates,
                event.nextPermittedOperation()));
    }

    private void crash(FaultEvent event, InjectionMode mode, FaultPoint point) {
        record(event, mode, point, VisibleState.UNCHANGED, List.of(DurableState.UNCHANGED));
        crashAction.run();
        throw new FaultCrashException(event);
    }
}
