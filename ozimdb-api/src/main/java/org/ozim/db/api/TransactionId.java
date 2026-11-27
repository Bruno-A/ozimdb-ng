package org.ozim.db.api;

/** Stable identity of one durable transaction reservation. */
public final class TransactionId implements Comparable<TransactionId> {
    private static final TransactionId GENESIS = new TransactionId(0);

    private final long value;

    private TransactionId(long value) {
        if (value < 0) {
            throw new IllegalArgumentException("Transaction ID cannot be negative");
        }
        this.value = value;
    }

    public static TransactionId genesis() {
        return GENESIS;
    }

    public static TransactionId of(long value) {
        if (value == 0) {
            throw new IllegalArgumentException("Transaction ID zero is available only through genesis()");
        }
        return new TransactionId(value);
    }

    public static TransactionId parse(String decimal) {
        if (decimal == null || decimal.isBlank() || !decimal.matches("[0-9]+")) {
            throw new IllegalArgumentException("Transaction ID must be canonical unsigned decimal text");
        }
        final long parsed;
        try {
            parsed = Long.parseLong(decimal);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Transaction ID is outside the supported range", ex);
        }
        if (parsed == 0) {
            throw new IllegalArgumentException("Transaction ID zero is available only through genesis()");
        }
        return new TransactionId(parsed);
    }

    public long value() {
        return value;
    }

    @Override
    public int compareTo(TransactionId other) {
        return Long.compare(value, other.value);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof TransactionId id && value == id.value;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(value);
    }

    @Override
    public String toString() {
        return Long.toString(value);
    }
}
