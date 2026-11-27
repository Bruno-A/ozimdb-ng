package org.ozim.db.api.integrity;

import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Opaque strict-UTF-8 identity of one cryptographic key. */
public final class KeyId implements Comparable<KeyId> {
    private final String value;

    private KeyId(String value) {
        this.value = value;
    }

    public static KeyId of(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Key ID cannot be null or blank");
        }
        final int byteLength;
        try {
            byteLength = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(CharBuffer.wrap(value))
                    .remaining();
        } catch (CharacterCodingException ex) {
            throw new IllegalArgumentException("Key ID must be valid UTF-16 text", ex);
        }
        if (byteLength < 1 || byteLength > 128) {
            throw new IllegalArgumentException("Key ID must encode to 1–128 UTF-8 bytes");
        }
        return new KeyId(value);
    }

    public String value() {
        return value;
    }

    @Override
    public int compareTo(KeyId other) {
        return value.compareTo(other.value);
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof KeyId id && value.equals(id.value);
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
