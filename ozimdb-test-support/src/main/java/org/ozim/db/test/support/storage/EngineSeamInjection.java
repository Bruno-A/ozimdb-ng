package org.ozim.db.test.support.storage;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.UnaryOperator;
import org.ozim.db.internal.storage.seam.DurableStorage;
import org.ozim.db.internal.storage.seam.DurableStorageInjection;
import org.ozim.db.test.support.fault.FaultPlan;
import org.ozim.db.test.support.fault.FaultRecorder;

/**
 * The test-side façade over the seam-decoration registry.
 *
 * <p>It keeps the registry out of the acceptance sources: a test or fixture
 * installs a decorator here, opens the database, and clears it afterwards. The
 * decorator wraps the seam the engine builds, so the fault driver sits on the
 * real operation chain, including the lease release.</p>
 *
 * <p>No public signature mentions the production seam type. A fixture module
 * that cannot read the seam package still loads and verifies its calls to this
 * façade, which is why the recording and fault entry points are the only
 * install operations exposed.</p>
 */
public final class EngineSeamInjection {

    private EngineSeamInjection() {
    }

    /**
     * Clears the installed decorator.
     *
     * @throws IllegalStateException when no decorator is installed
     */
    public static void clear() {
        DurableStorageInjection.clear();
    }

    /**
     * Tells whether a decorator is installed.
     *
     * @return {@code true} while a decorator is installed
     */
    public static boolean isInstalled() {
        return DurableStorageInjection.isInstalled();
    }

    /**
     * Installs a recording decorator and returns its trace.
     *
     * @return the trace handle, populated when the next engine open builds its seam
     * @throws IllegalStateException when a decorator is already installed
     */
    public static SeamTrace record() {
        java.util.concurrent.atomic.AtomicReference<RecordingDurableStorage> recorder =
                new java.util.concurrent.atomic.AtomicReference<>();
        install(seam -> {
            RecordingDurableStorage recording = new RecordingDurableStorage(seam);
            recorder.set(recording);
            return recording;
        });
        return new SeamTrace(recorder);
    }

    /**
     * Installs a deterministic fault driver that also records the ordering.
     *
     * @param plan the fault plan
     * @param recorder the fault recorder
     * @return the trace of the durable operations the engine performs
     * @throws IllegalArgumentException when an argument is null
     * @throws IllegalStateException when a decorator is already installed
     */
    public static SeamTrace fault(FaultPlan plan, FaultRecorder recorder) {
        return fault(plan, recorder, () -> {
        });
    }

    /**
     * Installs a deterministic fault driver that also records the ordering.
     *
     * <p>The crash action ends the process at a crash boundary without running
     * any cleanup path, which is what the crash matrix requires of a
     * process-crash injection.</p>
     *
     * @param plan the fault plan
     * @param recorder the fault recorder
     * @param crashAction the action that ends the process at a crash boundary
     * @return the trace of the durable operations the engine performs
     * @throws IllegalArgumentException when an argument is null
     * @throws IllegalStateException when a decorator is already installed
     */
    public static SeamTrace fault(FaultPlan plan, FaultRecorder recorder, Runnable crashAction) {
        Objects.requireNonNull(plan, "A fault plan is required");
        Objects.requireNonNull(recorder, "A fault recorder is required");
        Objects.requireNonNull(crashAction, "A crash action is required");
        AtomicReference<RecordingDurableStorage> trace = new AtomicReference<>();
        install(seam -> {
            DurableStorageFaultDriver driver = new DurableStorageFaultDriver(seam, plan, recorder, crashAction);
            RecordingDurableStorage recording = new RecordingDurableStorage(driver);
            trace.set(recording);
            return recording;
        });
        return new SeamTrace(trace);
    }

    private static void install(UnaryOperator<DurableStorage> decorator) {
        Objects.requireNonNull(decorator, "A seam decorator is required");
        DurableStorageInjection.install(decorator::apply);
    }
}
