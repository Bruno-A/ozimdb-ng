package org.ozim.db.internal.storage.log;

import java.util.List;

/**
 * The result of one strictly read-only scan of a mutation log.
 *
 * <p>The scan validates segment structure, framing, CRC32C coverage, payload
 * versions, transaction boundaries, canonical ordering, and commit binding. It
 * reports the derived high-water marks, the active segment, and the tail
 * classification without modifying a single byte.</p>
 */
public final class LogScan {

    private final List<LogRecord> records;
    private final HighWaterMarks highWaterMarks;
    private final long activeSegmentSequence;
    private final long activeSegmentLength;
    private final long completeActiveSegmentLength;
    private final TailState tailState;
    private final UnresolvedTransaction unresolvedTransaction;
    private final long committedTransactionCount;
    private final long mutationRecordCount;
    private final long verifiedSegmentCount;

    LogScan(
            List<LogRecord> records,
            HighWaterMarks highWaterMarks,
            long activeSegmentSequence,
            long activeSegmentLength,
            long completeActiveSegmentLength,
            TailState tailState,
            UnresolvedTransaction unresolvedTransaction,
            long committedTransactionCount,
            long mutationRecordCount,
            long verifiedSegmentCount) {
        this.records = List.copyOf(records);
        this.highWaterMarks = highWaterMarks;
        this.activeSegmentSequence = activeSegmentSequence;
        this.activeSegmentLength = activeSegmentLength;
        this.completeActiveSegmentLength = completeActiveSegmentLength;
        this.tailState = tailState;
        this.unresolvedTransaction = unresolvedTransaction;
        this.committedTransactionCount = committedTransactionCount;
        this.mutationRecordCount = mutationRecordCount;
        this.verifiedSegmentCount = verifiedSegmentCount;
    }

    /**
     * Returns an empty scan of a log with no segment.
     *
     * @return the empty scan
     */
    static LogScan empty() {
        return new LogScan(
                List.of(), HighWaterMarks.genesis(), 0, 0, 0, TailState.CLEAN, null, 0, 0, 0);
    }

    /**
     * Returns every interpreted record in traversal order.
     *
     * @return the immutable record list
     */
    public List<LogRecord> records() {
        return records;
    }

    /**
     * Returns the derived high-water marks.
     *
     * @return the marks
     */
    public HighWaterMarks highWaterMarks() {
        return highWaterMarks;
    }

    /**
     * Returns the highest contiguous segment sequence, {@code 0} when the log
     * has no segment.
     *
     * @return the active segment sequence
     */
    public long activeSegmentSequence() {
        return activeSegmentSequence;
    }

    /**
     * Returns the active segment length in bytes, {@code 0} when absent.
     *
     * @return the active segment length
     */
    public long activeSegmentLength() {
        return activeSegmentLength;
    }

    /**
     * Returns the last complete frame boundary of the active segment.
     *
     * <p>It equals {@link #activeSegmentLength()} for a clean or unterminated
     * tail, and excludes only the short incomplete final frame for a repairable
     * crash tail.</p>
     *
     * @return the complete active-segment length in bytes
     */
    public long completeActiveSegmentLength() {
        return completeActiveSegmentLength;
    }

    /**
     * Returns the classification of the final record boundary.
     *
     * @return the tail state
     */
    public TailState tailState() {
        return tailState;
    }

    /**
     * Returns the reservation that recovery must terminate, if any.
     *
     * @return the unresolved reservation, or {@code null} when no complete
     *     {@code TRANSACTION_BEGIN} lacks a terminal
     */
    public UnresolvedTransaction unresolvedTransaction() {
        return unresolvedTransaction;
    }

    /**
     * Returns the number of fully validated committed transactions.
     *
     * @return the committed transaction count
     */
    public long committedTransactionCount() {
        return committedTransactionCount;
    }

    /**
     * Returns the number of fully validated mutation records, including those
     * of aborted transactions.
     *
     * @return the mutation record count
     */
    public long mutationRecordCount() {
        return mutationRecordCount;
    }

    /**
     * Returns the number of segments the scan completed without a failure.
     *
     * <p>The active final segment counts when the scan reaches its end, even
     * when that end is a recoverable short crash tail: the segment's only
     * defect is the tail. On a failed scan this is the count completed before
     * the failing segment, and {@link #records()} holds every record decoded
     * before the failure.</p>
     *
     * @return the completed segment count
     */
    public long verifiedSegmentCount() {
        return verifiedSegmentCount;
    }

    /**
     * Tells whether the log ends on an exact boundary with no open reservation.
     *
     * @return {@code true} when the tail is clean
     */
    public boolean isClean() {
        return tailState == TailState.CLEAN;
    }

    /**
     * One complete reservation without a terminal.
     *
     * @param transactionId the reserved transaction identity
     * @param mutationCount the number of complete retained mutation frames
     * @param mutationDigest the SHA-256 over the exact ordered mutation frames
     */
    public record UnresolvedTransaction(long transactionId, int mutationCount, byte[] mutationDigest) {

        /**
         * Validates and defensively copies the reservation digest.
         *
         * @throws IllegalArgumentException when the transaction identity is not
         *     positive, the mutation count is negative, or the digest is not
         *     exactly 32 bytes
         */
        public UnresolvedTransaction {
            if (transactionId <= 0) {
                throw new IllegalArgumentException("A reserved transaction identity is positive");
            }
            if (mutationCount < 0) {
                throw new IllegalArgumentException("A mutation count cannot be negative");
            }
            if (mutationDigest == null || mutationDigest.length != 32) {
                throw new IllegalArgumentException("A mutation digest is exactly 32 bytes");
            }
            mutationDigest = mutationDigest.clone();
        }

        /**
         * Returns a defensive copy of the mutation digest.
         *
         * @return the digest
         */
        @Override
        public byte[] mutationDigest() {
            return mutationDigest.clone();
        }
    }
}
