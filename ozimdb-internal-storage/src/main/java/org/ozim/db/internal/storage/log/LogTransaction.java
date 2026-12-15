package org.ozim.db.internal.storage.log;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * One durably reserved transaction of a mutation log.
 *
 * <p>A transaction exists only after its {@code TRANSACTION_BEGIN} record has
 * been forced, so exposing this handle exposes a consumed identity. Exactly one
 * {@link #commit(CommitRequest)} or {@link #abort(AbortReason)} terminates it,
 * and once the commit append begins no abort is permitted.</p>
 *
 * <p>The handle is not thread-safe; the engine serializes writers. A live
 * transaction publishes at most one {@code SCHEMA_DEFINE} per Class ID; only a
 * State Restore import transaction (the first transaction of a fresh log,
 * begun through {@code MutationLog.beginImport()}) may publish several
 * ascending defines for one Class ID.</p>
 */
public final class LogTransaction {

    private final MutationLog log;
    private final long transactionId;
    private final HighWaterMarks marks;
    private final MessageDigest digest;
    private final boolean importTransaction;
    private final Set<Long> schemaDefineClasses = new HashSet<>();
    private final Set<Long> touchedSegments = new LinkedHashSet<>();

    private int mutationCount;
    private boolean oidSeeded;
    private boolean indexSeeded;
    private long nextOid;
    private long nextIndexId;
    private long maximumOid;
    private long maximumIndexId;
    private MutationRecord.Ordering lastOrdering;
    private boolean terminalStarted;
    private boolean finished;

    LogTransaction(MutationLog log, long transactionId, HighWaterMarks marks, boolean importTransaction) {
        this.log = log;
        this.transactionId = transactionId;
        this.marks = marks;
        this.importTransaction = importTransaction;
        this.digest = newDigest();
    }

    /**
     * Returns the reserved transaction identity.
     *
     * @return the identity
     */
    public long transactionId() {
        return transactionId;
    }

    /**
     * Returns the number of net mutations appended so far.
     *
     * @return the mutation count
     */
    public int mutationCount() {
        return mutationCount;
    }

    /**
     * Returns the SHA-256 digest over the exact ordered mutation frames,
     * excluding the reservation record.
     *
     * @return the 32-byte digest
     * @throws MutationLogException with {@code IO_ERROR} when the runtime cannot
     *     clone its digest
     */
    public byte[] mutationDigest() {
        try {
            MessageDigest copy = (MessageDigest) digest.clone();
            return copy.digest();
        } catch (CloneNotSupportedException exception) {
            throw new MutationLogException(MutationLogFailure.IO_ERROR, "The runtime cannot clone a SHA-256 digest", null, exception);
        }
    }

    /**
     * Reserves a fresh OID that becomes durable only if the transaction
     * commits.
     *
     * @return the provisional OID
     * @throws MutationLogException with {@code OID_EXHAUSTED} when the allocator
     *     cannot advance
     * @throws IllegalStateException when the transaction is already terminated
     */
    public long allocateOid() {
        requireAppendable();
        if (!oidSeeded) {
            nextOid = marks.nextOid();
            oidSeeded = true;
        } else if (nextOid == Long.MAX_VALUE) {
            throw new MutationLogException(MutationLogFailure.OID_EXHAUSTED, "The OID allocator is exhausted", null);
        } else {
            nextOid++;
        }
        return nextOid;
    }

    /**
     * Reserves a fresh Index ID that becomes durable only if the transaction
     * commits.
     *
     * @return the provisional Index ID
     * @throws MutationLogException with {@code INDEX_ID_EXHAUSTED} when the
     *     allocator cannot advance
     * @throws IllegalStateException when the transaction is already terminated
     */
    public long allocateIndexId() {
        requireAppendable();
        if (!indexSeeded) {
            nextIndexId = marks.nextIndexId();
            indexSeeded = true;
        } else if (nextIndexId == Long.MAX_VALUE) {
            throw new MutationLogException(MutationLogFailure.INDEX_ID_EXHAUSTED, "The Index ID allocator is exhausted", null);
        } else {
            nextIndexId++;
        }
        return nextIndexId;
    }

    /**
     * Appends one net mutation in canonical order.
     *
     * @param record the mutation
     * @throws IllegalArgumentException if {@code record} is null
     * @throws MutationLogException with {@code ORDERING_VIOLATION} for a
     *     non-canonical order, or
     *     {@code AMBIGUOUS_DURABLE_OUTCOME} when the append cannot be proved
     *     durable
     * @throws IllegalStateException when the transaction is already terminated
     */
    public void append(MutationRecord record) {
        requireAppendable();
        if (record == null) {
            throw new IllegalArgumentException("Mutation record cannot be null");
        }
        if (record instanceof MutationRecord.SchemaDefine define
                && !importTransaction
                && !schemaDefineClasses.add(define.classId())) {
            throw new MutationLogException(
                    MutationLogFailure.ORDERING_VIOLATION,
                    "A live transaction publishes at most one SCHEMA_DEFINE per Class ID; "
                            + "several ascending defines for one Class ID are the State Restore "
                            + "import shape only",
                    null);
        }
        MutationRecord.Ordering ordering = record.ordering();
        if (lastOrdering != null && ordering.compareTo(lastOrdering) <= 0) {
            throw new MutationLogException(
                    MutationLogFailure.ORDERING_VIOLATION,
                    "Mutations must be appended in canonical ascending order",
                    null);
        }
        lastOrdering = ordering;
        byte[] frame = Frame.encode(record.type(), 0, transactionId, record.encode());
        long segment = log.appendFrame(frame);
        touchedSegments.add(segment);
        digest.update(frame);
        mutationCount++;
        if (record instanceof MutationRecord.ObjectPut put) {
            maximumOid = Math.max(maximumOid, put.oid());
        } else if (record instanceof MutationRecord.ObjectDelete delete) {
            maximumOid = Math.max(maximumOid, delete.oid());
        } else if (record instanceof MutationRecord.IndexDefine define) {
            maximumIndexId = Math.max(maximumIndexId, define.indexId());
        }
    }

    /**
     * Terminates the transaction with a durable commit record and publishes it.
     *
     * @param request the commit timestamp and mode-specific integrity extension
     * @throws IllegalArgumentException if {@code request} is null
     * @throws MutationLogException with {@code EMPTY_TRANSACTION},
     *     {@code AMBIGUOUS_DURABLE_OUTCOME}, or {@code PUBLICATION_FAILED}
     * @throws IllegalStateException when the transaction is already terminated
     */
    public void commit(CommitRequest request) {
        requireAppendable();
        if (request == null) {
            throw new IllegalArgumentException("Commit request cannot be null");
        }
        log.commit(this, request);
    }

    /**
     * Terminates the transaction with a durable abort record.
     *
     * @param reason why the reservation is abandoned
     * @throws IllegalArgumentException if {@code reason} is null
     * @throws MutationLogException with {@code ROLLBACK_FAILED} or
     *     {@code TERMINAL_ALREADY_STARTED}
     * @throws IllegalStateException when the transaction is already terminated
     */
    public void abort(AbortReason reason) {
        requireAppendable();
        if (reason == null) {
            throw new IllegalArgumentException("Abort reason cannot be null");
        }
        log.abort(this, reason);
    }

    Set<Long> touchedSegments() {
        return Collections.unmodifiableSet(touchedSegments);
    }

    long maximumOid() {
        return maximumOid;
    }

    long maximumIndexId() {
        return maximumIndexId;
    }

    boolean terminalStarted() {
        return terminalStarted;
    }

    void markTerminalStarted() {
        this.terminalStarted = true;
    }

    void finish() {
        this.finished = true;
    }

    private void requireAppendable() {
        if (finished) {
            throw new IllegalStateException("The transaction is already terminated");
        }
        if (terminalStarted) {
            throw new MutationLogException(
                    MutationLogFailure.TERMINAL_ALREADY_STARTED,
                    "A terminal was already chosen; no later mutation or terminal is permitted",
                    null);
        }
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new MutationLogException(MutationLogFailure.IO_ERROR, "The runtime provides no SHA-256", null, exception);
        }
    }
}
