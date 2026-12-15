package org.ozim.db.internal.engine;

import java.nio.file.Path;
import org.ozim.db.api.history.HistoricalState;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.HydrationOptions;
import org.ozim.db.api.history.MaterializedHistory;
import org.ozim.db.api.history.OfflineHistory;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.history.RestoreOptions;
import org.ozim.db.api.history.RestoreResult;
import org.ozim.db.api.exception.OfflineErrorCode;
import org.ozim.db.api.exception.OfflineHistoryException;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.integrity.VerificationStatus;

/**
 * The engine's {@link OfflineHistory} facade for the verification milestone.
 *
 * <p>Opening performs complete full-history verification of the quiescent
 * source and either returns a facade over the immutable valid report or throws
 * {@link OfflineHistoryException} with {@code VERIFICATION_FAILED} carrying the
 * report that localized the first failure. Reconstruction, materialization,
 * export, and State Restore arrive with the offline-targets milestone
 * (ticket 24 and ticket 25) and fail with {@link UnsupportedOperationException}
 * until then; lease acquisition and {@code SOURCE_BUSY} rejection are part of
 * that same later work. The source is never modified.</p>
 */
final class EngineOfflineHistory implements OfflineHistory {

    private final VerificationReport report;
    private boolean closed;

    private EngineOfflineHistory(VerificationReport report) {
        this.report = report;
    }

    static OfflineHistory open(Path source, OfflineOptions options) {
        if (source == null || options == null) {
            throw new IllegalArgumentException("Offline source and options cannot be null");
        }
        VerificationReport report = new FullHistoryVerifier(source, options).verify();
        if (report.status() != VerificationStatus.VALID) {
            String detail = report.firstFailure()
                    .map(failure -> failure.code() + " at " + failure.artifact())
                    .orElse(report.status().name());
            throw new OfflineHistoryException(
                    OfflineErrorCode.VERIFICATION_FAILED,
                    "open",
                    new OfflineHistoryException.Context(
                            source, null, null, null, null, report, null, null, null, null, null, null, null, null,
                            null, null, null),
                    "Full-history verification failed: " + detail,
                    null);
        }
        return new EngineOfflineHistory(report);
    }

    @Override
    public VerificationReport verificationReport() {
        return report;
    }

    @Override
    public HistoricalState reconstruct(HistoryTarget target) {
        requireTarget(target);
        throw unavailable();
    }

    @Override
    public MaterializedHistory materialize(HistoryTarget target, HydrationOptions options) {
        if (target == null || options == null) {
            throw new IllegalArgumentException("Materialization target and options cannot be null");
        }
        requireOpen();
        throw unavailable();
    }

    @Override
    public void export(Path output, HistoryTarget target) {
        if (output == null || target == null) {
            throw new IllegalArgumentException("Export output and target cannot be null");
        }
        requireOpen();
        throw unavailable();
    }

    @Override
    public RestoreResult restore(Path destination, HistoryTarget target, RestoreOptions options) {
        if (destination == null || target == null || options == null) {
            throw new IllegalArgumentException("Restore destination, target, and options cannot be null");
        }
        requireOpen();
        throw unavailable();
    }

    @Override
    public void close() {
        closed = true;
    }

    private void requireTarget(HistoryTarget target) {
        if (target == null) {
            throw new IllegalArgumentException("History target cannot be null");
        }
        requireOpen();
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("OfflineHistory is closed");
        }
    }

    private UnsupportedOperationException unavailable() {
        return new UnsupportedOperationException(
                "Offline reconstruction, materialization, export, and restore are not available until ticket 24");
    }
}
