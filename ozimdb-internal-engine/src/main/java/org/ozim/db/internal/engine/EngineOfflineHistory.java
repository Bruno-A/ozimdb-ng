package org.ozim.db.internal.engine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.OfflineErrorCode;
import org.ozim.db.api.exception.OfflineHistoryException;
import org.ozim.db.api.history.HistoricalState;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.HydrationOptions;
import org.ozim.db.api.history.MaterializedHistory;
import org.ozim.db.api.history.OfflineHistory;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.history.ResolvedHistoryTarget;
import org.ozim.db.api.history.RestoreOptions;
import org.ozim.db.api.history.RestoreResult;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.integrity.VerificationStatus;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.api.internal.EngineProvider;
import org.ozim.db.internal.storage.log.LogScan;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.publication.PublicationNames;
import org.ozim.db.internal.storage.seam.DurableStorage;
import org.ozim.db.internal.storage.seam.DurableStorageInjection;

/**
 * The engine's {@link OfflineHistory} facade.
 *
 * <p>Opening acquires the source Directory Lease without creating or modifying
 * any source file (a contention failure is {@code SOURCE_BUSY}), performs
 * complete full-history verification under the lease, and either returns a
 * facade over the immutable valid report or throws {@link OfflineHistoryException}
 * with {@code VERIFICATION_FAILED} carrying that report, releasing the lease.
 * The facade is thread-confined to its opening thread; the lease is held until
 * {@link #close()} releases it idempotently. Reconstruction is class-independent
 * and read-only. Materialization and export are layered on the same
 * reconstruction, and State Restore builds a new database from it in staging.</p>
 */
final class EngineOfflineHistory implements OfflineHistory {

    private final Path source;
    private final VerificationReport report;
    private final Manifest manifest;
    private final LogScan scan;
    private final HistoryEnvelopeVerifier envelopes;
    private final DirectoryLease lease;
    private final EngineProvider provider;
    private final DurableStorage storage;
    private final Thread owner;

    private boolean closed;
    private HistoryCommitIndex commitIndex;

    private EngineOfflineHistory(
            Path source,
            VerificationReport report,
            Manifest manifest,
            LogScan scan,
            HistoryEnvelopeVerifier envelopes,
            DirectoryLease lease,
            EngineProvider provider,
            DurableStorage storage) {
        this.source = source;
        this.report = report;
        this.manifest = manifest;
        this.scan = scan;
        this.envelopes = envelopes;
        this.lease = lease;
        this.provider = provider;
        this.storage = storage;
        this.owner = Thread.currentThread();
    }

    static OfflineHistory open(Path source, OfflineOptions options, EngineProvider provider) {
        if (source == null || options == null) {
            throw new IllegalArgumentException("Offline source and options cannot be null");
        }
        Path directory = source.toAbsolutePath().normalize();
        DirectoryLease lease = acquireOfflineLease(directory);
        // The seam this facade publishes through, decorated exactly as a live
        // open decorates its own: a fault driver installed before this open
        // therefore reaches the export/restore parent synchronization.
        DurableStorage storage = DurableStorageInjection.decorate(new LeaseAwareStorage());
        FullHistoryVerifier verifier = new FullHistoryVerifier(directory, options, lease);
        VerificationReport report;
        try {
            report = verifier.verify();
        } catch (RuntimeException failure) {
            releaseQuietly(lease);
            throw failure;
        }
        if (report.status() != VerificationStatus.VALID) {
            releaseQuietly(lease);
            throw verificationFailed(directory, report);
        }
        return new EngineOfflineHistory(
                directory, report, verifier.manifest(), verifier.scan(), verifier.envelopes(), lease, provider,
                storage);
    }

    /**
     * Acquires the normal exclusive Directory Lease for an offline open without
     * creating the lock artifact: an existing database always carries one, and
     * creating it would modify the source. An absent lock means no lease can be
     * taken (verification then reports the inconsistency as a warning).
     *
     * @throws OfflineHistoryException with {@code SOURCE_BUSY} on contention
     * @throws org.ozim.db.api.exception.OzimdbException when the lease cannot be acquired for any reason
     *         other than contention, and any other {@link RuntimeException} the acquisition raises:
     *         both propagate unchanged, because verifying without the lease this method exists to
     *         hold would silently drop the source protection
     */
    private static DirectoryLease acquireOfflineLease(Path directory) {
        if (!Files.isRegularFile(directory.resolve(PublicationNames.LOCK))) {
            return null;
        }
        Path key = directory;
        try {
            Path parent = directory.getParent();
            if (parent != null) {
                key = parent.toRealPath().resolve(directory.getFileName());
            }
        } catch (IOException | RuntimeException ignored) {
            key = directory;
        }
        try {
            return DirectoryLease.acquire(directory, key, Duration.ZERO);
        } catch (LifecycleException busy) {
            if (busy.code() == ErrorCode.DATABASE_BUSY) {
                throw new OfflineHistoryException(
                        OfflineErrorCode.SOURCE_BUSY,
                        "open",
                        context(directory, null),
                        "The offline source is in use by a live database or another offline facade",
                        busy);
            }
            throw busy;
        }
    }

    private static void releaseQuietly(DirectoryLease lease) {
        if (lease != null) {
            try {
                lease.release();
            } catch (RuntimeException ignored) {
                // The opening failure is already being reported.
            }
        }
    }

    private static OfflineHistoryException verificationFailed(Path source, VerificationReport report) {
        String detail = report.firstFailure()
                .map(failure -> failure.code() + " at " + failure.artifact())
                .orElse(report.status().name());
        return new OfflineHistoryException(
                OfflineErrorCode.VERIFICATION_FAILED,
                "open",
                context(source, null, null, null, null, report),
                "Full-history verification failed: " + detail,
                null);
    }

    @Override
    public VerificationReport verificationReport() {
        requireOwner("verificationReport");
        return report;
    }

    @Override
    public HistoricalState reconstruct(HistoryTarget target) {
        if (target == null) {
            throw new IllegalArgumentException("History target cannot be null");
        }
        requireOwner("reconstruct");
        requireOpen();
        OfflineReconstruction.Result result = reconstructInternal(target, "reconstruct", null);
        return toHistoricalState(result);
    }

    @Override
    public MaterializedHistory materialize(HistoryTarget target, HydrationOptions options) {
        if (target == null || options == null) {
            throw new IllegalArgumentException("Materialization target and options cannot be null");
        }
        requireOwner("materialize");
        requireOpen();
        return OfflineMaterializer.materialize(
                this, reconstructInternal(target, "materialize", null), target, options);
    }

    @Override
    public void export(Path output, HistoryTarget target) {
        if (output == null || target == null) {
            throw new IllegalArgumentException("Export output and target cannot be null");
        }
        requireOwner("export");
        requireOpen();
        OfflineReconstruction.Result result = reconstructInternal(target, "export", output);
        HistoricalStateExporter.export(source, report, manifest, result, output, storage);
    }

    @Override
    public RestoreResult restore(Path destination, HistoryTarget target, RestoreOptions options) {
        if (destination == null || target == null || options == null) {
            throw new IllegalArgumentException("Restore destination, target, and options cannot be null");
        }
        requireOwner("restore");
        requireOpen();
        OfflineReconstruction.Result result = reconstructInternal(target, "restore", destination);
        long indexHighWater = commitIndex.greatestIndexAt(
                result.target().resolvedTransactionId().value());
        return StateRestore.restore(
                source, report, manifest, result, indexHighWater, destination, options, storage);
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        if (lease != null && !lease.release()) {
            throw EngineFailures.closeFailed(
                    source,
                    report.databaseUuid(),
                    "The offline source lease could not be released",
                    lease.observations(),
                    null);
        }
        closed = true;
    }

    private OfflineReconstruction.Result reconstructInternal(
            HistoryTarget target, String operation, Path output) {
        if (commitIndex == null) {
            try {
                commitIndex = new HistoryCommitIndex(scan, manifest.integrityMode());
            } catch (LogReplay.ReplayCorruption failure) {
                throw reconstructionFailed(operation, target, null, output, failure);
            }
        }
        try {
            return OfflineReconstruction.reconstruct(source, scan, manifest, envelopes, commitIndex, target);
        } catch (HistoryCommitIndex.TargetNotFound failure) {
            throw new OfflineHistoryException(
                    OfflineErrorCode.TARGET_NOT_FOUND,
                    operation,
                    context(source, target, null, output, null, report),
                    failure.getMessage(),
                    failure);
        } catch (OfflineReconstruction.EligibleCheckpointInvalid failure) {
            ResolvedHistoryTarget resolved;
            try {
                resolved = commitIndex.resolve(target, manifest.databaseUuid(), manifest.integrityMode());
            } catch (RuntimeException unexpected) {
                resolved = null;
            }
            throw new OfflineHistoryException(
                    OfflineErrorCode.ELIGIBLE_CHECKPOINT_INVALID,
                    operation,
                    context(source, target, resolved, output, null, report),
                    failure.getMessage(),
                    failure);
        } catch (LogReplay.ReplayCorruption failure) {
            throw reconstructionFailed(operation, target, null, output, failure);
        }
    }

    private OfflineHistoryException reconstructionFailed(
            String operation, HistoryTarget target, ResolvedHistoryTarget resolved, Path output, Throwable cause) {
        return new OfflineHistoryException(
                OfflineErrorCode.VERIFICATION_FAILED,
                operation,
                context(source, target, resolved, output, null, report),
                "The verified history cannot be reconstructed: " + cause.getMessage(),
                cause);
    }

    HistoricalState toHistoricalState(OfflineReconstruction.Result result) {
        return ApiInternals.historicalState(
                result.target(),
                report,
                ApiInternals.schemaCatalog(result.descriptors(), java.util.Map.of(), result.descriptors().keySet()),
                ApiInternals.indexCatalog(result.indexes().values()),
                result.objects(),
                result.oidHighWater());
    }

    static OfflineHistoryException.Context context(Path source, VerificationReport report) {
        return context(source, null, null, null, null, report);
    }

    static OfflineHistoryException.Context context(
            Path source,
            HistoryTarget requestedTarget,
            ResolvedHistoryTarget resolvedTarget,
            Path output,
            Path destination,
            VerificationReport report) {
        return new OfflineHistoryException.Context(
                source, requestedTarget, resolvedTarget, output, destination, report, null, null, null, null,
                null, null, null, null, null, null, null);
    }

    Path source() {
        return source;
    }

    VerificationReport report() {
        return report;
    }

    EngineProvider provider() {
        return provider;
    }

    DurableStorage storage() {
        return storage;
    }

    private void requireOwner(String operation) {
        Thread current = Thread.currentThread();
        if (current != owner) {
            throw EngineFailures.threadConfinementViolation(
                    source,
                    report.databaseUuid(),
                    "OPEN",
                    null,
                    "OfflineHistory",
                    operation,
                    owner.getName(),
                    current.getName());
        }
    }

    private void requireOpen() {
        synchronized (this) {
            if (closed) {
                throw new IllegalStateException("OfflineHistory is closed");
            }
        }
    }
}
