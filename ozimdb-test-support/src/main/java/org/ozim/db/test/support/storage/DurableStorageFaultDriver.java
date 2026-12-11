package org.ozim.db.test.support.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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
 * <p>A boundary is reached more than once, so the driver counts every
 * occurrence of every boundary per artifact and injects only from the
 * occurrence the plan selected. A partial write or truncation stops at the
 * declared byte count and then reports an ambiguous failure, because a caller
 * that observed a partial artifact never observed a completed operation.</p>
 *
 * <p>A verification read has no durable outcome to record, so a successful
 * read records nothing; only an injected before-read failure is recorded.</p>
 *
 * <p>This class is not compatibility API. It is test infrastructure.</p>
 */
public final class DurableStorageFaultDriver implements DurableStorage, FaultDriver {

    private final DurableStorage delegate;
    private final FaultPlan plan;
    private final FaultRecorder recorder;
    private final Runnable crashAction;
    private final Map<FaultEvent, Map<String, Integer>> occurrences = new EnumMap<>(FaultEvent.class);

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
        inject(event, point, select(event, point.artifact()));
    }

    @Override
    public void write(Path artifact, byte[] content, long offset) throws IOException {
        FaultPoint point = new FaultPoint(artifact, offset, (long) content.length, null);
        inject(FaultEvent.BEFORE_WRITE, point, select(FaultEvent.BEFORE_WRITE, artifact));

        InjectionMode partial = select(FaultEvent.AFTER_PARTIAL_WRITE, artifact).orElse(null);
        if (partial == InjectionMode.PARTIAL || partial == InjectionMode.CRASH) {
            long declared = partialLength(content.length);
            delegate.write(artifact, Arrays.copyOf(content, (int) declared), offset);
            after(FaultEvent.AFTER_PARTIAL_WRITE, partial, point, VisibleState.PARTIAL,
                    List.of(DurableState.PARTIAL, DurableState.UNCHANGED));
            return;
        }

        delegate.write(artifact, content, offset);
        after(FaultEvent.AFTER_FULL_WRITE, select(FaultEvent.AFTER_FULL_WRITE, artifact).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE, DurableState.UNCHANGED));
    }

    @Override
    public void truncate(Path artifact, long length) throws IOException {
        FaultPoint point = new FaultPoint(artifact, length, null, null);
        inject(FaultEvent.BEFORE_TRUNCATE, point, select(FaultEvent.BEFORE_TRUNCATE, artifact));

        InjectionMode partial = select(FaultEvent.AFTER_PARTIAL_TRUNCATE, artifact).orElse(null);
        if (partial == InjectionMode.PARTIAL || partial == InjectionMode.CRASH) {
            long declared = partialLength(length);
            delegate.truncate(artifact, declared);
            after(FaultEvent.AFTER_PARTIAL_TRUNCATE, partial, point, VisibleState.PARTIAL,
                    List.of(DurableState.PARTIAL, DurableState.UNCHANGED));
            return;
        }

        delegate.truncate(artifact, length);
        after(FaultEvent.AFTER_FULL_TRUNCATE, select(FaultEvent.AFTER_FULL_TRUNCATE, artifact).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE, DurableState.UNCHANGED));
    }

    @Override
    public void force(Path artifact) throws IOException {
        FaultPoint point = new FaultPoint(artifact, null, null, null);
        inject(FaultEvent.BEFORE_FORCE, point, select(FaultEvent.BEFORE_FORCE, artifact));

        try {
            delegate.force(artifact);
        } catch (IOException failure) {
            record(FaultEvent.FORCE_FAILED, InjectionMode.AFTER, point, VisibleState.COMPLETE,
                    List.of(DurableState.COMPLETE, DurableState.UNCHANGED));
            throw failure;
        }
        after(FaultEvent.AFTER_FORCE, select(FaultEvent.AFTER_FORCE, artifact).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE));
    }

    @Override
    public void atomicMove(Path source, Path target) throws IOException {
        FaultPoint point = new FaultPoint(target, null, null, null);
        inject(FaultEvent.BEFORE_ATOMIC_MOVE, point, select(FaultEvent.BEFORE_ATOMIC_MOVE, target));

        delegate.atomicMove(source, target);
        after(FaultEvent.AFTER_ATOMIC_MOVE, select(FaultEvent.AFTER_ATOMIC_MOVE, target).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE, DurableState.UNCHANGED));
    }

    @Override
    public void syncDirectory(Path directory) throws IOException {
        FaultPoint point = new FaultPoint(directory, null, null, null);
        inject(FaultEvent.BEFORE_DIRECTORY_SYNC, point, select(FaultEvent.BEFORE_DIRECTORY_SYNC, directory));

        delegate.syncDirectory(directory);
        after(FaultEvent.AFTER_DIRECTORY_SYNC, select(FaultEvent.AFTER_DIRECTORY_SYNC, directory).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE, DurableState.UNCHANGED));
    }

    @Override
    public void publishCommit(Path artifact, long sequence) throws IOException {
        FaultPoint point = new FaultPoint(artifact, sequence, null, null);
        inject(FaultEvent.BEFORE_COMMIT_PUBLICATION, point, select(FaultEvent.BEFORE_COMMIT_PUBLICATION, artifact));

        delegate.publishCommit(artifact, sequence);
        after(FaultEvent.AFTER_COMMIT_PUBLICATION, select(FaultEvent.AFTER_COMMIT_PUBLICATION, artifact).orElse(null),
                point, VisibleState.COMPLETE, List.of(DurableState.COMPLETE));
    }

    @Override
    public byte[] read(Path artifact) throws IOException {
        FaultPoint point = new FaultPoint(artifact, null, null, null);
        inject(FaultEvent.BEFORE_READ, point, select(FaultEvent.BEFORE_READ, artifact));
        return delegate.read(artifact);
    }

    @Override
    public void releaseLock(Path artifact) throws IOException {
        FaultPoint point = new FaultPoint(artifact, null, null, null);
        inject(FaultEvent.BEFORE_LOCK_RELEASE, point, select(FaultEvent.BEFORE_LOCK_RELEASE, artifact));

        delegate.releaseLock(artifact);
        after(FaultEvent.AFTER_LOCK_RELEASE, select(FaultEvent.AFTER_LOCK_RELEASE, artifact).orElse(null), point,
                VisibleState.COMPLETE, List.of(DurableState.COMPLETE));
    }

    private Optional<InjectionMode> select(FaultEvent event, Path artifact) {
        Optional<FaultPlan.Injection> injection = plan.injectionAt(event);
        if (injection.isEmpty()) {
            return Optional.empty();
        }
        if (!injection.get().matches(artifact == null ? null : artifact.toString())) {
            return Optional.empty();
        }
        int occurrence = count(event, artifact);
        if (occurrence < injection.get().fromOccurrence()) {
            return Optional.empty();
        }
        return Optional.of(injection.get().mode());
    }

    private int count(FaultEvent event, Path artifact) {
        Map<String, Integer> counters = occurrences.computeIfAbsent(event, key -> new HashMap<>());
        String key = artifact == null ? "" : artifact.toString();
        return counters.merge(key, 1, Integer::sum) - 1;
    }

    private long partialLength(long length) {
        return plan.partialLength().apply(length);
    }

    private void inject(FaultEvent event, FaultPoint point, Optional<InjectionMode> selected) throws IOException {
        InjectionMode mode = selected.orElse(null);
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
        if (mode == InjectionMode.PARTIAL) {
            throw new IOException("Injected partial failure at " + event);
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
