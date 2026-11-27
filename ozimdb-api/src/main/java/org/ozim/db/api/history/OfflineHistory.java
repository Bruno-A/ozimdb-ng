package org.ozim.db.api.history;

import java.nio.file.Path;
import org.ozim.db.api.integrity.VerificationReport;

/**
 * Thread-confined, read-only verified view of a quiescent Database Directory.
 *
 * <p>The Foundation milestone declares this facade only. {@link #open(Path,
 * OfflineOptions)} currently validates its arguments and throws {@link
 * UnsupportedOperationException} without filesystem I/O. Later milestones acquire
 * the source lease, verify complete history, and implement the operations below.</p>
 */
public interface OfflineHistory extends AutoCloseable {
    /**
     * Opens a quiescent source for complete full-history verification.
     *
     * <p>This Foundation implementation performs no I/O and always throws
     * {@link UnsupportedOperationException} after argument validation.</p>
     *
     * @param source source database directory
     * @param options offline verification options
     * @return an open offline facade when implemented by a later milestone
     * @throws IllegalArgumentException if either argument is null
     * @throws UnsupportedOperationException until the History/Audit milestone
     */
    static OfflineHistory open(Path source, OfflineOptions options) {
        if (source == null || options == null) {
            throw new IllegalArgumentException("Offline source and options cannot be null");
        }
        throw new UnsupportedOperationException("Offline history is not available until the History/Audit milestone");
    }

    /**
     * Returns the complete source verification report.
     *
     * @return the immutable report
     */
    VerificationReport verificationReport();

    /**
     * Reconstructs class-independent state at the selected target.
     *
     * @param target a non-null history target
     * @return immutable historical state
     */
    HistoricalState reconstruct(HistoryTarget target);

    /**
     * Materializes the selected state using explicit runtime hydration options.
     *
     * @param target a non-null history target
     * @param options non-null hydration options
     * @return an all-or-nothing materialized object graph
     */
    MaterializedHistory materialize(HistoryTarget target, HydrationOptions options);

    /**
     * Atomically exports the selected state as a canonical JSON document.
     *
     * @param output a non-existent output path
     * @param target a non-null history target
     */
    void export(Path output, HistoryTarget target);

    /**
     * Publishes a new database containing the selected state.
     *
     * @param destination a non-null destination path
     * @param target a non-null history target
     * @param options non-null restore options
     * @return immutable State Restore provenance and counts
     */
    RestoreResult restore(Path destination, HistoryTarget target, RestoreOptions options);

    /**
     * Idempotently releases the source lease and channels. Immutable result values
     * remain usable after close.
     */
    @Override
    void close();
}
