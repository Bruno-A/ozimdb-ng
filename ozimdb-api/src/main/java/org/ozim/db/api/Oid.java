package org.ozim.db.api;

/** Stable positive identity of one managed object. */
public final class Oid implements Comparable<Oid> {
    private final long value;

    private Oid(long value) {
        if (value <= 0) {
            throw new IllegalArgumentException("OID must be positive");
        }
        this.value = value;
    }

    public static Oid of(long value) {
        return new Oid(value);
    }

    public static Oid parse(String decimal) {
        return of(parsePositiveDecimal(decimal, "OID"));
    }

    public long value() {
        return value;
    }

    @Override
    public int compareTo(Oid other) {
        return Long.compare(value, other.value);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof Oid oid && value == oid.value;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(value);
    }

    @Override
    public String toString() {
        return Long.toString(value);
    }

    private static long parsePositiveDecimal(String decimal, String label) {
        if (decimal == null || decimal.isBlank() || !decimal.matches("[0-9]+")) {
            throw new IllegalArgumentException(label + " must be canonical unsigned decimal text");
        }
        try {
            return Long.parseLong(decimal);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(label + " is outside the supported range", ex);
        }
    }
}
