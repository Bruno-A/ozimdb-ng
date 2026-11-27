package org.ozim.db.api.adapter;

/** Opaque identity of one value adapter. */
public final class AdapterId implements Comparable<AdapterId> {
    private final String value;

    private AdapterId(String value) {
        this.value = value;
    }

    public static AdapterId of(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Adapter ID cannot be null or blank");
        }
        return new AdapterId(value);
    }

    public String value() {
        return value;
    }

    @Override
    public int compareTo(AdapterId other) {
        return value.compareTo(other.value);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof AdapterId id && value.equals(id.value);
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
