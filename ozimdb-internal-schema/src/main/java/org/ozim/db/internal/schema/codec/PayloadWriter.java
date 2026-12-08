package org.ozim.db.internal.schema.codec;

import java.util.Objects;

/**
 * The tightly packed big-endian writer of the scalar codec.
 *
 * <p>Structures are packed in declaration order with no implicit alignment
 * padding, as the version-1 global encoding requires.</p>
 */
final class PayloadWriter {

    private byte[] buffer;
    private int size;

    PayloadWriter(int initialCapacity) {
        this.buffer = new byte[Math.max(initialCapacity, 16)];
    }

    PayloadWriter u8(int value) {
        return raw(new byte[] {(byte) value});
    }

    PayloadWriter u16(int value) {
        return raw(new byte[] {(byte) (value >>> 8), (byte) value});
    }

    PayloadWriter u32(long value) {
        return raw(new byte[] {
                (byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value});
    }

    PayloadWriter u64(long value) {
        return raw(new byte[] {
                (byte) (value >>> 56), (byte) (value >>> 48), (byte) (value >>> 40), (byte) (value >>> 32),
                (byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value});
    }

    PayloadWriter raw(byte[] bytes) {
        Objects.requireNonNull(bytes, "Bytes cannot be null");
        int required = size + bytes.length;
        if (required < 0) {
            throw new SchemaValueCodecException(
                    SchemaValueCodecFailure.LENGTH_OUT_OF_RANGE,
                    "An encoded structure exceeds the addressable length",
                    null);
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

    byte[] toByteArray() {
        byte[] copy = new byte[size];
        System.arraycopy(buffer, 0, copy, 0, size);
        return copy;
    }
}
