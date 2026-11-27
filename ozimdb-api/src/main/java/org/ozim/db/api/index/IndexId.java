package org.ozim.db.api.index;

/** Stable positive identity of one index definition. */
public final class IndexId implements Comparable<IndexId> {
    private final long value;

    private IndexId(long value) {
        if (value <= 0) {
            throw new IllegalArgumentException("Index ID must be positive");
        }
        this.value = value;
    }

    public static IndexId of(long value) {
        return new IndexId(value);
    }

    public static IndexId parse(String decimal) {
        return of(parseDecimal(decimal));
    }

    public long value() {
        return value;
    }

    @Override
    public int compareTo(IndexId other) {
        return Long.compare(value, other.value);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof IndexId id && value == id.value;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(value);
    }

    @Override
    public String toString() {
        return Long.toString(value);
    }

    private static long parseDecimal(String decimal) {
        if (decimal == null || decimal.isBlank() || !decimal.matches("[0-9]+")) {
            throw new IllegalArgumentException("Index ID must be canonical unsigned decimal text");
        }
        try {
            return Long.parseLong(decimal);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Index ID is outside the supported range", ex);
        }
    }
}
