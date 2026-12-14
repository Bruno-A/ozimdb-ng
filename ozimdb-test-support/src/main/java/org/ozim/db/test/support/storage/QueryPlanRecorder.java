package org.ozim.db.test.support.storage;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.ozim.db.internal.storage.seam.QueryPlanInjection;

/** A deterministic recorder of executed query plans for fixtures. */
public final class QueryPlanRecorder implements AutoCloseable {

    /** One executed query plan as observed by a fixture. */
    public record Plan(
            long rootClassId,
            String operation,
            List<Long> usedIndexIds,
            List<String> fallbackReasons,
            boolean residual) {

        public Plan {
            usedIndexIds = List.copyOf(usedIndexIds);
            fallbackReasons = List.copyOf(fallbackReasons);
        }
    }

    private final AtomicReference<Plan> last = new AtomicReference<>();
    private final QueryPlanInjection.Recorder delegate;
    private boolean closed;

    QueryPlanRecorder() {
        this.delegate = plan -> last.set(new Plan(
                plan.rootClassId(),
                plan.operation(),
                plan.usedIndexIds(),
                plan.fallbackReasons(),
                plan.residual()));
        QueryPlanInjection.install(delegate);
    }

    /** Returns the most recently recorded plan, or {@code null} when none executed yet. */
    public Plan lastPlan() {
        requireOpen();
        return last.get();
    }

    /** Forgets the most recently recorded plan. */
    public void clear() {
        requireOpen();
        last.set(null);
    }

    /** Uninstalls this recorder. */
    @Override
    public void close() {
        if (!closed) {
            closed = true;
            QueryPlanInjection.clear(delegate);
        }
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("The query-plan recorder is closed");
        }
    }
}
