package org.ozim.db.api.history;

import java.nio.file.Path;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.OfflineErrorCode;
import org.ozim.db.api.exception.OfflineHistoryException;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.internal.EngineBootstrap;

/**
 * Thread-confined, read-only verified view of a quiescent Database Directory.
 *
 * <p>{@link #open(Path, OfflineOptions)} performs complete full-history
 * verification from genesis through the current head — every segment,
 * transaction, checkpoint, Manifest, chain link, and signature — without
 * modifying the source. A valid source returns a facade over its immutable
 * {@link VerificationReport}; an invalid or unverifiable source aborts with
 * {@link OfflineHistoryException} carrying that report. Reconstruction,
 * materialization, export, and State Restore arrive with the later
 * offline-targets tickets and throw {@link UnsupportedOperationException}
 * until then.</p>
 */
public interface OfflineHistory extends AutoCloseable {
    /**
     * Opens a quiescent source after complete full-history verification.
     *
     * <p>The source is verified from genesis in deterministic order; the first
     * failure stops the traversal and is localized in the report carried by
     * the failure. A recoverable short crash tail and an inconsistent
     * {@code LOCK} file are warnings in a {@code VALID} report, never
     * failures. Source files are never modified.</p>
    *
    * @param source source database directory
    * @param options offline verification options
    * @return an open offline facade over the verified source
    * @throws IllegalArgumentException if either argument is null
    * @throws ConfigurationException with {@link ErrorCode#INVALID_CONFIGURATION} when no single engine provider is
    *         resolvable; a consumer must require the ozimdb aggregate module
    * @throws OfflineHistoryException with {@link OfflineErrorCode#VERIFICATION_FAILED} when the source is invalid
    *         or unverifiable; {@code context().verificationReport()} carries the complete report, including the
    *         localized first failure
    */
    static OfflineHistory open(Path source, OfflineOptions options) {
        if (source == null || options == null) {
            throw new IllegalArgumentException("Offline source and options cannot be null");
        }
        return EngineBootstrap.requireExactlyOne(source).openOffline(source, options);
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
     * @throws IllegalArgumentException if {@code target} is null
     * @throws IllegalStateException if this facade is closed
     * @throws UnsupportedOperationException until the offline-targets milestone implements reconstruction
     */
    HistoricalState reconstruct(HistoryTarget target);

    /**
     * Materializes the selected state using explicit runtime hydration options.
     *
     * @param target a non-null history target
     * @param options non-null hydration options
     * @return an all-or-nothing materialized object graph
     * @throws IllegalArgumentException if either argument is null
     * @throws IllegalStateException if this facade is closed
     * @throws UnsupportedOperationException until the offline-targets milestone implements materialization
     */
    MaterializedHistory materialize(HistoryTarget target, HydrationOptions options);

    /**
     * Atomically exports the selected state as a canonical JSON document.
     *
     * @param output a non-existent output path
     * @param target a non-null history target
     * @throws IllegalArgumentException if either argument is null
     * @throws IllegalStateException if this facade is closed
     * @throws UnsupportedOperationException until the offline-targets milestone implements export
     */
    void export(Path output, HistoryTarget target);

    /**
     * Publishes a new database containing the selected state.
     *
     * @param destination a non-null destination path
     * @param target a non-null history target
     * @param options non-null restore options
     * @return immutable State Restore provenance and counts
     * @throws IllegalArgumentException if any argument is null
     * @throws IllegalStateException if this facade is closed
     * @throws UnsupportedOperationException until the State Restore milestone implements restore
     */
    RestoreResult restore(Path destination, HistoryTarget target, RestoreOptions options);

    /**
     * Idempotently releases the source lease and channels. Immutable result values
     * remain usable after close.
     */
    @Override
    void close();
}
