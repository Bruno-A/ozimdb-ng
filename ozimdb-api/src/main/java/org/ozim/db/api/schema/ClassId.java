package org.ozim.db.api.schema;

/** Stable positive identity of one persisted class. */
public final class ClassId implements Comparable<ClassId> {
    private final long value;

    private ClassId(long value) {
        if (value <= 0) {
            throw new IllegalArgumentException("Class ID must be positive");
        }
        this.value = value;
    }

    public static ClassId of(long value) {
        return new ClassId(value);
    }

    public static ClassId parse(String decimal) {
        return of(parseDecimal(decimal));
    }

    public long value() {
        return value;
    }

    @Override
    public int compareTo(ClassId other) {
        return Long.compare(value, other.value);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof ClassId id && value == id.value;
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
            throw new IllegalArgumentException("Class ID must be canonical unsigned decimal text");
        }
        try {
            return Long.parseLong(decimal);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Class ID is outside the supported range", ex);
        }
    }
}
