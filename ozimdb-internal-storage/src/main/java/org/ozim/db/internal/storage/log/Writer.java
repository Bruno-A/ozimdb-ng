package org.ozim.db.internal.storage.log;

import java.util.Objects;

/**
 * The tightly packed big-endian writer of the version-1 mutation log.
 *
 * <p>Structures are packed in declaration order with no implicit alignment
 * padding, as the Storage Format Contract global encoding requires.</p>
 */
final class Writer {

    private byte[] buffer;
    private int size;

    Writer() {
        this(64);
    }

    Writer(int initialCapacity) {
        this.buffer = new byte[Math.max(initialCapacity, 16)];
    }

    Writer u8(int value) {
        return raw(new byte[] {(byte) value});
    }

    Writer u16(int value) {
        return raw(new byte[] {(byte) (value >>> 8), (byte) value});
    }

    Writer u32(long value) {
        return raw(new byte[] {
                (byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value});
    }

    Writer u64(long value) {
        return raw(new byte[] {
                (byte) (value >>> 56), (byte) (value >>> 48), (byte) (value >>> 40), (byte) (value >>> 32),
                (byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value});
    }

    Writer i64(long value) {
        return u64(value);
    }

    Writer raw(byte[] bytes) {
        Objects.requireNonNull(bytes, "Bytes cannot be null");
        int required = size + bytes.length;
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
