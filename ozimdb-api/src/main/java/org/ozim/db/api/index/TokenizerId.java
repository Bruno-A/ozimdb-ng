package org.ozim.db.api.index;

/** Opaque identity of one deterministic tokenizer. */
public final class TokenizerId implements Comparable<TokenizerId> {
    private final String value;

    private TokenizerId(String value) {
        this.value = value;
    }

    public static TokenizerId of(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Tokenizer ID cannot be null or blank");
        }
        return new TokenizerId(value);
    }

    public String value() {
        return value;
    }

    @Override
    public int compareTo(TokenizerId other) {
        return value.compareTo(other.value);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof TokenizerId id && value.equals(id.value);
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
