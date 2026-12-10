package org.ozim.db.test.support.fault;

/**
 * The declared length of a partial write or truncation.
 *
 * <p>The crash matrix requires the zero-byte count and the {@code length - 1}
 * count next to each other, because a frame that is one byte short is not the
 * same failure as a frame that was never written. The two are one concept, so
 * they travel together.</p>
 */
public record PartialLength(Kind kind, long byteCount) {

    /**
     * The kinds of partial length the fault driver supports.
     */
    public enum Kind {
        /** The operation stops at the declared byte count. */
        DECLARED_BYTES,
        /** The operation stops one byte before the declared length. */
        LENGTH_MINUS_ONE
    }

    /**
     * Creates a partial length.
     *
     * @param kind the kind of partial length
     * @param byteCount the declared byte count, used by {@link Kind#DECLARED_BYTES}
     * @throws NullPointerException when the kind is null
     * @throws IllegalArgumentException when the byte count is negative
     */
    public PartialLength {
        if (kind == null) {
            throw new NullPointerException("Partial length kind cannot be null");
        }
        if (byteCount < 0) {
            throw new IllegalArgumentException("A partial byte count cannot be negative");
        }
    }

    /**
     * Declares the partial length as a byte count.
     *
     * @param count the declared partial byte count
     * @return the partial length
     */
    public static PartialLength declaredBytes(long count) {
        return new PartialLength(Kind.DECLARED_BYTES, count);
    }

    /**
     * Declares the partial length as one byte before the declared length.
     *
     * @return the partial length
     */
    public static PartialLength lengthMinusOne() {
        return new PartialLength(Kind.LENGTH_MINUS_ONE, 0);
    }

    /**
     * Returns the length the operation stops at.
     *
     * @param length the declared length of the operation
     * @return the retained length, never above the declared length
     */
    public long apply(long length) {
        if (kind == Kind.LENGTH_MINUS_ONE) {
            return Math.max(0L, length - 1L);
        }
        return Math.min(byteCount, length);
    }
}
