package org.ozim.db.api.schema;

/** Opaque identity of one schema migration step. */
public final class UpcasterId implements Comparable<UpcasterId> {
    private final String value;

    private UpcasterId(String value) {
        this.value = value;
    }

    public static UpcasterId of(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Upcaster ID cannot be null or blank");
        }
        return new UpcasterId(value);
    }

    public String value() {
        return value;
    }

    @Override
    public int compareTo(UpcasterId other) {
        return value.compareTo(other.value);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof UpcasterId id && value.equals(id.value);
    }

    @Override
    public int hashCode() {
        return value.hashCode();
    }

    @Override
    public String toString() {
        return value;
    }
}
