package org.ozim.db.internal.storage.publication;

import java.util.Objects;
import java.util.UUID;

/**
 * The tightly packed big-endian writer of the checkpoint and Manifest
 * envelopes.
 *
 * <p>Structures are packed in declaration order with no implicit alignment
 * padding, as the Storage Format Contract global encoding requires.</p>
 */
final class ByteWriter {

    private byte[] buffer;
    private int size;

    ByteWriter() {
        this(128);
    }

    ByteWriter(int initialCapacity) {
        this.buffer = new byte[Math.max(initialCapacity, 16)];
    }

    ByteWriter u8(int value) {
        return raw(new byte[] {(byte) value});
    }

    ByteWriter u16(int value) {
        return raw(new byte[] {(byte) (value >>> 8), (byte) value});
    }

    ByteWriter u32(long value) {
        return raw(new byte[] {
                (byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value});
    }

    ByteWriter u64(long value) {
        return raw(new byte[] {
                (byte) (value >>> 56), (byte) (value >>> 48), (byte) (value >>> 40), (byte) (value >>> 32),
                (byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value});
    }

    ByteWriter i64(long value) {
        return u64(value);
    }

    ByteWriter uuid(UUID value) {
        Objects.requireNonNull(value, "UUID cannot be null");
        return u64(value.getMostSignificantBits()).u64(value.getLeastSignificantBits());
    }

    ByteWriter raw(byte[] bytes) {
        Objects.requireNonNull(bytes, "Bytes cannot be null");
        int required = size + bytes.length;
        if (required < 0) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD, "The encoded length overflows the addressable range");
        }
        if (required > buffer.length) {
            byte[] grown = new byte[Math.max(required, buffer.length * 2)];
            System.arraycopy(buffer, 0, grown, 0, size);
            buffer = grown;
        }
        System.arraycopy(bytes, 0, buffer, size, bytes.length);
        size = required;
        return this;
    }

    int size() {
        return size;
    }

    byte[] toByteArray() {
        byte[] copy = new byte[size];
        System.arraycopy(buffer, 0, copy, 0, size);
        return copy;
    }
}
