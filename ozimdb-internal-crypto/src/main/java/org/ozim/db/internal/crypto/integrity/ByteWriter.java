package org.ozim.db.internal.crypto.integrity;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.UUID;

/**
 * The tightly packed big-endian writer of the version-1 integrity preimages.
 *
 * <p>Structures are packed in declaration order with no alignment padding, as
 * the Storage Format Contract global encoding requires.</p>
 */
final class ByteWriter {

    private byte[] buffer = new byte[128];
    private int size;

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

    ByteWriter raw(byte[] bytes) {
        int required = size + bytes.length;
        if (required > buffer.length) {
            buffer = Arrays.copyOf(buffer, Math.max(required, buffer.length * 2));
        }
        System.arraycopy(bytes, 0, buffer, size, bytes.length);
        size = required;
        return this;
    }

    /**
     * Appends an exact ASCII literal followed by one {@code 00} byte.
     *
     * @param literal the literal without the terminator
     * @return this writer
     */
    ByteWriter domain(String literal) {
        byte[] text = literal.getBytes(StandardCharsets.US_ASCII);
        byte[] terminated = Arrays.copyOf(text, text.length + 1);
        return raw(terminated);
    }

    /**
     * Appends the 16-byte network-order form of a UUID.
     *
     * @param uuid the value to append
     * @return this writer
     */
    ByteWriter uuid(UUID uuid) {
        u64(uuid.getMostSignificantBits());
        return u64(uuid.getLeastSignificantBits());
    }

    byte[] toByteArray() {
        return Arrays.copyOf(buffer, size);
    }
}
