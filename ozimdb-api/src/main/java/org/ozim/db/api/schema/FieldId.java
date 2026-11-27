package org.ozim.db.api.schema;

/** Stable positive identity of one persisted field. */
public final class FieldId implements Comparable<FieldId> {
    private final long value;

    private FieldId(long value) {
        if (value <= 0) {
            throw new IllegalArgumentException("Field ID must be positive");
        }
        this.value = value;
    }

    public static FieldId of(long value) {
        return new FieldId(value);
    }

    public static FieldId parse(String decimal) {
        return of(parseDecimal(decimal));
    }

    public long value() {
        return value;
    }

    @Override
    public int compareTo(FieldId other) {
        return Long.compare(value, other.value);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof FieldId id && value == id.value;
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
            throw new IllegalArgumentException("Field ID must be canonical unsigned decimal text");
        }
        try {
            return Long.parseLong(decimal);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Field ID is outside the supported range", ex);
        }
    }
}
