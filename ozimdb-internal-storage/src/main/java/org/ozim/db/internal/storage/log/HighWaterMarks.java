package org.ozim.db.internal.storage.log;

/**
 * The allocator and current-state high-water marks of a mutation log.
 *
 * <p>The transaction high-water mark is the greatest identity represented by
 * any valid reservation or terminal, and may exceed the committed transaction.
 * The OID and index marks follow the checkpoint header semantics: they are the
 * greatest ever committed value, zero at genesis. The next allocator value is
 * therefore {@code mark + 1}.</p>
 *
 * @param transactionHighWater the greatest reserved, committed, or aborted
 *     transaction identity, {@code 0} at genesis
 * @param committedTransactionId the latest committed transaction identity,
 *     {@code 0} at genesis
 * @param oidHighWater the greatest ever committed OID, {@code 0} at genesis
 * @param indexHighWater the greatest ever committed Index ID, {@code 0} at genesis
 */
public record HighWaterMarks(
        long transactionHighWater, long committedTransactionId, long oidHighWater, long indexHighWater) {

    /**
     * Validates the marks.
     *
     * @throws IllegalArgumentException when a mark is negative or the committed
     *     identity exceeds the transaction high-water
     */
    public HighWaterMarks {
        requireNonNegative("transaction high-water", transactionHighWater);
        requireNonNegative("committed transaction identity", committedTransactionId);
        requireNonNegative("OID high-water", oidHighWater);
        requireNonNegative("index high-water", indexHighWater);
        if (committedTransactionId > transactionHighWater) {
            throw new IllegalArgumentException(
                    "The committed transaction identity cannot exceed the transaction high-water");
        }
    }

    /**
     * Returns the genesis marks of an empty database.
     *
     * @return the genesis marks
     */
    public static HighWaterMarks genesis() {
        return new HighWaterMarks(0, 0, 0, 0);
    }

    /**
     * Returns the next transaction identity, failing closed on overflow.
     *
     * @return the next identity
     * @throws MutationLogException with {@code TRANSACTION_ID_EXHAUSTED} when the
     *     allocator cannot advance
     */
    public long nextTransactionId() {
        return increment(MutationLogFailure.TRANSACTION_ID_EXHAUSTED, "transaction", transactionHighWater);
    }

    /**
     * Returns the next provisional OID, failing closed on overflow.
     *
     * @return the next OID
     * @throws MutationLogException with {@code OID_EXHAUSTED} when the allocator
     *     cannot advance
     */
    public long nextOid() {
        return increment(MutationLogFailure.OID_EXHAUSTED, "OID", oidHighWater);
    }

    /**
     * Returns the next provisional Index ID, failing closed on overflow.
     *
     * @return the next Index ID
     * @throws MutationLogException with {@code INDEX_ID_EXHAUSTED} when the
     *     allocator cannot advance
     */
    public long nextIndexId() {
        return increment(MutationLogFailure.INDEX_ID_EXHAUSTED, "index", indexHighWater);
    }

    /**
     * Returns the component-wise maximum of two mark sets.
     *
     * @param other the other marks
     * @return the maximum marks
     */
    public HighWaterMarks max(HighWaterMarks other) {
        return new HighWaterMarks(
                Math.max(transactionHighWater, other.transactionHighWater),
                Math.max(committedTransactionId, other.committedTransactionId),
                Math.max(oidHighWater, other.oidHighWater),
                Math.max(indexHighWater, other.indexHighWater));
    }

    private static long increment(MutationLogFailure exhausted, String label, long value) {
        if (value == Long.MAX_VALUE) {
            throw new MutationLogException(exhausted, "The " + label + " allocator is exhausted", null);
        }
        return value + 1;
    }

    private static void requireNonNegative(String label, long value) {
        if (value < 0) {
            throw new IllegalArgumentException("The " + label + " cannot be negative");
        }
    }
}
