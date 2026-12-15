package org.ozim.db.internal.storage.log;

import java.io.Closeable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.internal.storage.seam.DurableStorage;
import org.ozim.db.internal.storage.seam.DurableStorageOperationException;

/**
 * The append-only segmented version-1 mutation log.
 *
 * <p>The log reserves a transaction identity with a forced
 * {@code TRANSACTION_BEGIN}, appends canonical net mutations, and terminates
 * with exactly one forced {@code COMMIT} or {@code ABORT}. Every durable
 * operation goes through the durable-storage seam so the crash boundaries stay
 * observable and injectable.</p>
 *
 * <p>The log performs no database creation and no checkpoint or manifest
 * publication. Strict {@link #open(MutationLogConfig)} rejects every non-clean
 * tail; {@link #openRecovering(MutationLogConfig, HighWaterMarks)} performs the
 * eligible truncate/force/recovery-ABORT repair after read-only validation.</p>
 */
public final class MutationLog implements Closeable {

    private final MutationLogConfig config;
    private final DurableStorage storage;

    private HighWaterMarks marks;
    private long activeSegment;
    private long writeOffset;
    private LogTransaction active;
    private boolean poisoned;
    private boolean closed;

    private MutationLog(MutationLogConfig config, LogScan scan, HighWaterMarks minimumMarks) {
        this.config = config;
        this.storage = config.storage();
        this.marks = minimumMarks == null ? scan.highWaterMarks() : scan.highWaterMarks().max(minimumMarks);
        this.activeSegment = scan.activeSegmentSequence();
        this.writeOffset = scan.completeActiveSegmentLength();
    }

    /**
     * Opens a mutation log over an existing segment directory.
     *
     * <p>The directory must already exist: creating the database layout and
     * synchronizing its parent is database creation, not a log operation.</p>
     *
     * @param config the validated configuration
     * @return the opened log
     * @throws IllegalArgumentException if {@code config} is null
     * @throws MutationLogException when the directory is missing, a segment is
     *     corrupt, or the log ends in an unresolved reservation
     */
    public static MutationLog open(MutationLogConfig config) {
        return open(config, null);
    }

    /**
     * Opens a clean log and anchors its allocators at a checkpoint high-water.
     *
     * <p>The checkpoint anchors the OID, index, and transaction high-water marks
     * so a reopened database never reuses an identity the checkpoint already
     * consumed.</p>
     *
     * @param config the validated configuration
     * @param checkpointMarks the authoritative checkpoint allocator anchors, or {@code null} to use the scanned marks
     * @return the opened log
     * @throws IllegalArgumentException if {@code config} is null
     * @throws MutationLogException when the directory is missing, a segment is
     *     corrupt, or the log ends in an unresolved reservation
     */
    public static MutationLog open(MutationLogConfig config, HighWaterMarks checkpointMarks) {
        if (config == null) {
            throw new IllegalArgumentException("Configuration cannot be null");
        }
        Path directory = config.mutationsDirectory();
        if (!Files.isDirectory(directory)) {
            throw new MutationLogException(
                    MutationLogFailure.IO_ERROR,
                    "The mutation directory does not exist: " + directory,
                    null);
        }
        LogScan scan = LogScanner.scan(config);
        if (!scan.isClean()) {
            throw new MutationLogException(
                    MutationLogFailure.TRANSACTION_BOUNDARY_ERROR,
                    "The mutation log ends in an unresolved " + scan.tailState()
                            + " and must be repaired before it accepts writes",
                    new CorruptionDetail(
                            scan.activeSegmentSequence() == 0
                                    ? null
                                    : SegmentLayout.relativeName(scan.activeSegmentSequence()),
                            null,
                            scan.activeSegmentSequence() == 0 ? null : scan.activeSegmentSequence(),
                            null,
                            null,
                            TailState.CLEAN.name(),
                            scan.tailState().name()),
                    null);
        }
        return new MutationLog(config, scan, checkpointMarks);
    }

    /**
     * Opens a log after performing the one eligible crash-tail repair.
     *
     * <p>The method first scans strictly read-only. A short incomplete final
     * frame is truncated to the last complete boundary and forced; a complete
     * reservation without a terminal then receives one forced reason-2
     * {@code ABORT}. A partial final {@code TRANSACTION_BEGIN} has no complete
     * reservation and is only truncated. Every other non-clean scan fails
     * closed. The repaired boundary is scanned again before the handle is
     * returned.</p>
     *
     * @param config the validated configuration
     * @param checkpointMarks the authoritative checkpoint allocator anchors, or {@code null} to use the scanned marks
     * @return the repaired, writable log
     * @throws IllegalArgumentException if {@code config} is null
     * @throws MutationLogException when the directory is missing, corruption is
     *     found, or eligible repair cannot be proved complete
     */
    public static MutationLog openRecovering(MutationLogConfig config, HighWaterMarks checkpointMarks) {
        if (config == null) {
            throw new IllegalArgumentException("Configuration cannot be null");
        }
        Path directory = config.mutationsDirectory();
        if (!Files.isDirectory(directory)) {
            throw new MutationLogException(
                    MutationLogFailure.IO_ERROR,
                    "The mutation directory does not exist: " + directory,
                    null);
        }
        LogScan scan = LogScanner.scan(config);
        if (scan.isClean()) {
            return new MutationLog(config, scan, checkpointMarks);
        }
        if (scan.activeSegmentSequence() == 0) {
            throw new MutationLogException(
                    MutationLogFailure.CORRUPTION,
                    "A non-clean mutation log has no active segment",
                    null);
        }
        MutationLog repair = new MutationLog(config, scan, checkpointMarks);
        LogScan repaired = repair.repair(scan);
        return new MutationLog(config, repaired, checkpointMarks);
    }

    private LogScan repair(LogScan scan) {
        Path activeFile = segmentFile(scan.activeSegmentSequence());
        if (scan.completeActiveSegmentLength() != scan.activeSegmentLength()) {
            try {
                storage.truncate(activeFile, scan.completeActiveSegmentLength());
                storage.force(activeFile);
            } catch (IOException exception) {
                throw recoveryFailure(scan, "The incomplete final frame could not be truncated durably", exception);
            }
            writeOffset = scan.completeActiveSegmentLength();
        }
        LogScan.UnresolvedTransaction unresolved = scan.unresolvedTransaction();
        if (unresolved != null) {
            byte[] payload = encodeAbort(AbortReason.RECOVERY, unresolved.mutationCount(), unresolved.mutationDigest());
            byte[] frame = Frame.encode(
                    RecordType.ABORT, 0, unresolved.transactionId(), payload);
            try {
                long segment = appendFrame(frame);
                storage.force(segmentFile(segment));
            } catch (IOException exception) {
                throw recoveryFailure(scan, "The recovery abort could not be forced", exception);
            }
        }
        LogScan repaired = LogScanner.scan(config);
        if (!repaired.isClean()) {
            throw new MutationLogException(
                    MutationLogFailure.AMBIGUOUS_DURABLE_OUTCOME,
                    "The repaired mutation log does not end on a clean transaction boundary",
                    new CorruptionDetail(
                            SegmentLayout.relativeName(scan.activeSegmentSequence()),
                            null,
                            scan.activeSegmentSequence(),
                            null,
                            unresolved == null ? null : unresolved.transactionId(),
                            TailState.CLEAN.name(),
                            repaired.tailState().name()),
                    null);
        }
        return repaired;
    }

    private MutationLogException recoveryFailure(LogScan scan, String message, IOException cause) {
        poisoned = true;
        return new MutationLogException(
                MutationLogFailure.AMBIGUOUS_DURABLE_OUTCOME,
                message,
                new CorruptionDetail(
                        SegmentLayout.relativeName(activeSegment),
                        null,
                        activeSegment,
                        null,
                        scan.unresolvedTransaction() == null ? null : scan.unresolvedTransaction().transactionId(),
                        "a durable repair",
                        "unknown"),
                cause);
    }

    /**
     * Reserves a transaction identity and returns its handle.
     *
     * <p>The identity is consumed before it is exposed: the handle is returned
     * only after the reservation record has been forced, and the transaction
     * high-water mark advances only on that successful force.</p>
     *
     * @return the reserved transaction
     * @throws MutationLogException with {@code TRANSACTION_ID_EXHAUSTED} when the
     *     allocator cannot advance, {@code TRANSACTION_BOUNDARY_ERROR} when a
     *     transaction is already open, or {@code AMBIGUOUS_DURABLE_OUTCOME} when
     *     the reservation could not be proved durable
     * @throws IllegalStateException when the log is closed or poisoned
     */
    public LogTransaction begin() {
        return beginInternal(false);
    }

    /**
     * Reserves the first transaction of a fresh log as a State Restore import
     * transaction: the one shape allowed to publish several ascending
     * {@code SCHEMA_DEFINE} records for one Class ID (every retained descriptor
     * version). Live transactions begun with {@link #begin()} publish at most
     * one define per Class ID.
     *
     * @return the reserved import transaction (always transaction 1)
     * @throws MutationLogException with {@code TRANSACTION_BOUNDARY_ERROR} when this log has already
     *     begun a transaction, {@code TRANSACTION_ID_EXHAUSTED} when the allocator cannot advance, or
     *     {@code AMBIGUOUS_DURABLE_OUTCOME} when the reservation could not be proved durable
     * @throws IllegalStateException when the log is closed or poisoned
     */
    public LogTransaction beginImport() {
        if (marks.transactionHighWater() != 0) {
            throw new MutationLogException(
                    MutationLogFailure.TRANSACTION_BOUNDARY_ERROR,
                    "An import transaction is only the first transaction of a fresh log",
                    null);
        }
        return beginInternal(true);
    }

    private LogTransaction beginInternal(boolean importTransaction) {
        requireWritable();
        if (active != null) {
            throw new MutationLogException(
                    MutationLogFailure.TRANSACTION_BOUNDARY_ERROR,
                    "A transaction is already open on this log",
                    null);
        }
        long transactionId = marks.nextTransactionId();
        byte[] frame = Frame.encode(RecordType.TRANSACTION_BEGIN, 0, transactionId, Frame.payloadPrefix());
        try {
            long segment = appendFrame(frame);
            storage.force(segmentFile(segment));
        } catch (IOException exception) {
            poisoned = true;
            throw new MutationLogException(
                    MutationLogFailure.AMBIGUOUS_DURABLE_OUTCOME,
                    "The transaction reservation could not be forced",
                    null,
                    exception);
        }
        marks = new HighWaterMarks(
                transactionId, marks.committedTransactionId(), marks.oidHighWater(), marks.indexHighWater());
        active = new LogTransaction(this, transactionId, marks, importTransaction);
        return active;
    }

    /**
     * Returns the current allocator and current-state high-water marks.
     *
     * @return the marks
     */
    public HighWaterMarks highWaterMarks() {
        return marks;
    }

    /**
     * Returns the highest contiguous segment sequence, {@code 0} before the
     * first segment is created.
     *
     * @return the active segment sequence
     */
    public long activeSegmentSequence() {
        return activeSegment;
    }

    /**
     * Scans a mutation log strictly read-only.
     *
     * @param config the validated configuration
     * @return the validated scan result
     * @throws IllegalArgumentException if {@code config} is null
     * @throws MutationLogException when the directory cannot be read, a segment
     *     or frame is corrupt, or the transaction boundary is not well formed
     */
    public static LogScan inspect(MutationLogConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("Configuration cannot be null");
        }
        return LogScanner.scan(config);
    }

    /**
     * Tells whether this handle must be closed and reopened before further
     * durable work.
     *
     * @return {@code true} after an ambiguous durable outcome
     */
    public boolean isPoisoned() {
        return poisoned;
    }

    /**
     * Tells whether this log is closed.
     *
     * @return {@code true} after {@link #close()}
     */
    public boolean isClosed() {
        return closed;
    }

    /**
     * Releases the in-memory handle without performing any durable write.
     *
     * <p>An open reservation blocks the close: every reservation must be
     * resolved with exactly one commit or abort, and abandoning one here would
     * leave an unterminated reservation for the next open. Resolving an
     * uncommitted transaction at close time belongs to the lifecycle contract.</p>
     *
     * @throws IllegalStateException when a transaction reservation is still open
     */
    @Override
    public void close() {
        if (active != null) {
            throw new IllegalStateException(
                    "Transaction " + active.transactionId()
                            + " has an unresolved reservation; commit or abort it before closing the log");
        }
        closed = true;
    }

    /**
     * Releases a failed or poisoned in-memory log without resolving a reservation.
     *
     * <p>This performs no truncate, append, force, or directory synchronization.
     * The next open classifies and repairs the durable outcome under a fresh
     * Directory Lease.</p>
     */
    public void closeAfterFailure() {
        closed = true;
        active = null;
    }

    void commit(LogTransaction transaction, CommitRequest request) {
        requireWritable();
        requireActive(transaction);
        if (transaction.mutationCount() == 0) {
            abort(transaction, AbortReason.EXPLICIT_ROLLBACK);
            throw new MutationLogException(
                    MutationLogFailure.EMPTY_TRANSACTION,
                    "An empty transaction is rejected and resolved with a forced explicit abort",
                    null);
        }
        transaction.markTerminalStarted();
        byte[] payload = encodeCommit(request, transaction.mutationCount(), transaction.mutationDigest());
        byte[] frame = Frame.encode(RecordType.COMMIT, 0, transaction.transactionId(), payload);
        try {
            for (long sequence : transaction.touchedSegments()) {
                storage.force(segmentFile(sequence));
            }
        } catch (IOException exception) {
            // No terminal was written, so the commit definitively did not happen
            // and the next open aborts the reservation.
            if (!hasKnownNoEffect(exception)) {
                poisoned = true;
                throw new MutationLogException(
                        MutationLogFailure.AMBIGUOUS_DURABLE_OUTCOME,
                        "The mutation data could not be proved durable before the commit",
                        null,
                        exception);
            }
            throw new MutationLogException(
                    MutationLogFailure.COMMIT_FAILED,
                    "The mutation data could not be forced before the commit",
                    null,
                    exception);
        }
        long commitSegment;
        try {
            commitSegment = appendFrame(frame);
        } catch (MutationLogException exception) {
            if (exception.failure() == MutationLogFailure.IO_ERROR) {
                throw new MutationLogException(
                        MutationLogFailure.COMMIT_FAILED,
                        "The commit record provably had no effect",
                        null,
                        exception);
            }
            throw exception;
        }
        try {
            storage.force(segmentFile(commitSegment));
        } catch (IOException exception) {
            // The commit bytes are written but not proved durable, so only the
            // next open can resolve whether the terminal exists.
            poisoned = true;
            throw new MutationLogException(
                    MutationLogFailure.AMBIGUOUS_DURABLE_OUTCOME,
                    "The commit record could not be proved durable",
                    null,
                    exception);
        }
        marks = new HighWaterMarks(
                Math.max(marks.transactionHighWater(), transaction.transactionId()),
                transaction.transactionId(),
                Math.max(marks.oidHighWater(), transaction.maximumOid()),
                Math.max(marks.indexHighWater(), transaction.maximumIndexId()));
        active = null;
        transaction.finish();
        try {
            storage.publishCommit(segmentFile(commitSegment), commitSegment);
        } catch (IOException exception) {
            poisoned = true;
            throw new MutationLogException(
                    MutationLogFailure.PUBLICATION_FAILED,
                    "Current State publication failed after the commit record became durable",
                    null,
                    exception);
        }
    }

    void abort(LogTransaction transaction, AbortReason reason) {
        requireWritable();
        requireActive(transaction);
        if (transaction.terminalStarted()) {
            throw new MutationLogException(
                    MutationLogFailure.TERMINAL_ALREADY_STARTED,
                    "A commit append already began; only reconciliation may resolve the outcome",
                    null);
        }
        byte[] payload = encodeAbort(reason, transaction.mutationCount(), transaction.mutationDigest());
        byte[] frame = Frame.encode(RecordType.ABORT, 0, transaction.transactionId(), payload);
        try {
            for (long sequence : transaction.touchedSegments()) {
                storage.force(segmentFile(sequence));
            }
        } catch (IOException exception) {
            // No terminal was written, so the rollback definitively did not
            // happen and the reservation stays unresolved for recovery to abort.
            if (!hasKnownNoEffect(exception)) {
                poisoned = true;
                throw new MutationLogException(
                        MutationLogFailure.AMBIGUOUS_DURABLE_OUTCOME,
                        "The mutation data could not be proved durable before the abort",
                        null,
                        exception);
            }
            throw new MutationLogException(
                    MutationLogFailure.ROLLBACK_FAILED,
                    "The mutation data could not be forced before the abort",
                    null,
                    exception);
        }
        long segment;
        try {
            segment = appendFrame(frame);
        } catch (MutationLogException exception) {
            if (exception.failure() == MutationLogFailure.IO_ERROR) {
                throw new MutationLogException(
                        MutationLogFailure.ROLLBACK_FAILED,
                        "The abort append provably had no effect",
                        null,
                        exception);
            }
            throw exception;
        }
        try {
            storage.force(segmentFile(segment));
        } catch (IOException exception) {
            // The abort bytes are written but not proved durable, so only the
            // next open can resolve whether the terminal exists.
            poisoned = true;
            throw new MutationLogException(
                    MutationLogFailure.AMBIGUOUS_DURABLE_OUTCOME,
                    "The abort record could not be proved durable",
                    null,
                    exception);
        }
        active = null;
        transaction.finish();
    }

    long appendFrame(byte[] frame) {
        requireWritable();
        if (frame.length > config.maxFrameLengthBytes()) {
            throw new MutationLogException(
                    MutationLogFailure.INVALID_FRAME,
                    "A frame of " + frame.length + " bytes exceeds the configured maximum",
                    null);
        }
        try {
            ensureActiveSegment(frame.length);
            storage.write(segmentFile(activeSegment), frame, writeOffset);
        } catch (IOException exception) {
            if (hasKnownNoEffect(exception)) {
                throw new MutationLogException(
                        MutationLogFailure.IO_ERROR,
                        "The durable append provably had no effect",
                        null,
                        exception);
            }
            poisoned = true;
            throw new MutationLogException(
                    MutationLogFailure.AMBIGUOUS_DURABLE_OUTCOME,
                    "The durable append did not complete",
                    null,
                    exception);
        }
        writeOffset += frame.length;
        return activeSegment;
    }

    private void ensureActiveSegment(int frameLength) throws IOException {
        if (activeSegment == 0) {
            rotate(0);
            return;
        }
        boolean hasRecords = writeOffset > StorageFormat.SEGMENT_HEADER_LENGTH;
        if (hasRecords && writeOffset + frameLength > config.segmentSizeBytes()) {
            rotate(activeSegment);
        }
    }

    private void rotate(long previous) throws IOException {
        long next = previous == 0 ? 1 : previous + 1;
        if (next < 1 || next > SegmentLayout.maximumSequence()) {
            throw new MutationLogException(
                    MutationLogFailure.SEQUENCE_EXHAUSTED,
                    "The segment sequence would wrap or exceed its representable range",
                    null);
        }
        long previousSequence = previous;
        byte[] header = SegmentHeader.encode(
                config.databaseUuid(), config.integrityModeId(), next, previousSequence);
        Path file = segmentFile(next);
        storage.write(file, header, 0);
        storage.force(file);
        storage.syncDirectory(config.mutationsDirectory());
        activeSegment = next;
        writeOffset = header.length;
    }

    private byte[] encodeCommit(CommitRequest request, int count, byte[] digest) {
        byte[] integrity = request.integrityBytes();
        if (config.integrityMode() == IntegrityMode.NONE && integrity.length != 0) {
            throw new MutationLogException(
                    MutationLogFailure.INVALID_FRAME,
                    "NONE mode forbids commit integrity extension bytes",
                    null);
        }
        return new Writer(integrity.length + 96)
                .raw(Frame.payloadPrefix())
                .u64(request.epochSeconds())
                .u32(request.nanoseconds())
                .u32(count)
                .raw(digest)
                .u32(integrity.length)
                .raw(integrity)
                .toByteArray();
    }

    private byte[] encodeAbort(AbortReason reason, int count, byte[] digest) {
        return new Writer(64)
                .raw(Frame.payloadPrefix())
                .u8(reason.id())
                .u8(0)
                .u32(count)
                .raw(digest)
                .toByteArray();
    }

    private Path segmentFile(long sequence) {
        return SegmentLayout.fileFor(config.mutationsDirectory(), sequence);
    }

    private void requireActive(LogTransaction transaction) {
        if (active == null || active != transaction) {
            throw new IllegalStateException("The transaction is not the open reservation of this log");
        }
    }

    private static boolean hasKnownNoEffect(IOException exception) {
        return exception instanceof DurableStorageOperationException operation && operation.hasKnownNoEffect();
    }

    private void requireWritable() {
        requireOpen();
        if (poisoned) {
            throw new MutationLogException(
                    MutationLogFailure.AMBIGUOUS_DURABLE_OUTCOME,
                    "The log handle is poisoned; close and reopen before further durable work",
                    null);
        }
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("The mutation log is closed");
        }
    }
}
