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
    private final TailState tailState;
    private final byte[] lastCommitIntegrity;
    private final long committedTransactionCount;
    private final long mutationRecordCount;

    LogScan(
            List<LogRecord> records,
            HighWaterMarks highWaterMarks,
            long activeSegmentSequence,
            long activeSegmentLength,
            TailState tailState,
            byte[] lastCommitIntegrity,
            long committedTransactionCount,
            long mutationRecordCount) {
        this.records = List.copyOf(records);
        this.highWaterMarks = highWaterMarks;
        this.activeSegmentSequence = activeSegmentSequence;
        this.activeSegmentLength = activeSegmentLength;
        this.tailState = tailState;
        this.lastCommitIntegrity = lastCommitIntegrity == null ? null : lastCommitIntegrity.clone();
        this.committedTransactionCount = committedTransactionCount;
        this.mutationRecordCount = mutationRecordCount;
    }

    /**
     * Returns an empty scan of a log with no segment.
     *
     * @return the empty scan
     */
    static LogScan empty() {
        return new LogScan(List.of(), HighWaterMarks.genesis(), 0, 0, TailState.CLEAN, null, 0, 0);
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
     * Returns the classification of the final record boundary.
     *
     * @return the tail state
     */
    public TailState tailState() {
        return tailState;
    }

    /**
     * Returns the integrity extension of the last committed transaction.
     *
     * @return a copy of the extension bytes, or {@code null} when nothing was
     *     committed
     */
    public byte[] lastCommitIntegrity() {
        return lastCommitIntegrity == null ? null : lastCommitIntegrity.clone();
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
     * Tells whether the log ends on an exact boundary with no open reservation.
     *
     * @return {@code true} when the tail is clean
     */
    public boolean isClean() {
        return tailState == TailState.CLEAN;
    }
}
