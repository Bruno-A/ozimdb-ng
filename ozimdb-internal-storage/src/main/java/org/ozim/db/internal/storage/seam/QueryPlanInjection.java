package org.ozim.db.internal.storage.seam;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The internal query-plan inspection hook used by deterministic fixtures.
 *
 * <p>Deterministic plan inspection is an internal test-support seam, never a
 * public {@code Query.explain} API (Query Planner Contract). It lives beside
 * {@link CheckpointControlInjection} for the same reason ADR 0014 records:
 * the mutation-log fixture deliberately takes the module name
 * {@code ozimdb.internal.engine}, so a test-support dependency on the engine
 * would close a module cycle, while this package is already read by both real
 * consumers (the engine and test-support), under the one accepted
 * two-consumer exception for this package.</p>
 *
 * <p>A fixture installs one recorder before opening a database; the engine
 * reports each executed query's plan to it when installed and records nothing
 * otherwise. Plans expose the root Class ID, candidate operation, every used
 * Index ID in ascending order, fallback reasons, and residual presence; they
 * never execute constructors or expose physical storage layouts.</p>
 */
public final class QueryPlanInjection {

    /** One executed query's deterministic plan projection. */
    public record Plan(
            long rootClassId,
            String operation,
            List<Long> usedIndexIds,
            List<String> fallbackReasons,
            boolean residual) {

        public Plan {
            Objects.requireNonNull(operation, "Plan operation cannot be null");
            usedIndexIds = List.copyOf(usedIndexIds);
            fallbackReasons = List.copyOf(fallbackReasons);
        }
    }

    /** The fixture-side receiver of executed query plans. */
    @FunctionalInterface
    public interface Recorder {

        /** Records one executed query plan. */
        void record(Plan plan);
    }

    private static final AtomicReference<Recorder> CURRENT = new AtomicReference<>();

    private QueryPlanInjection() {
    }

    /**
     * Installs one recorder and rejects overlap between fixtures.
     *
     * @param recorder the recorder
     * @return the installed recorder
     * @throws IllegalArgumentException when the recorder is null
     * @throws IllegalStateException when a recorder is already installed
     */
    public static Recorder install(Recorder recorder) {
        Objects.requireNonNull(recorder, "A query-plan recorder is required");
        if (!CURRENT.compareAndSet(null, recorder)) {
            throw new IllegalStateException("A query-plan recorder is already installed");
        }
        return recorder;
    }

    /** Reports one executed plan to the installed recorder, if any. */
    public static void record(Plan plan) {
        Recorder recorder = CURRENT.get();
        if (recorder != null) {
            recorder.record(plan);
        }
    }

    /** Clears exactly the installed recorder. */
    public static void clear(Recorder recorder) {
        Objects.requireNonNull(recorder, "A query-plan recorder is required");
        if (!CURRENT.compareAndSet(recorder, null)) {
            throw new IllegalStateException("The query-plan recorder is not installed");
        }
    }
}
