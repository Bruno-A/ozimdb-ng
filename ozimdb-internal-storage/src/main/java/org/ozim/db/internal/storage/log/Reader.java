package org.ozim.db.internal.storage.log;

import java.util.Arrays;

/**
 * The strictly bounded big-endian reader of the version-1 mutation log.
 *
 * <p>Every read is checked against the declared limit, so a malformed length
 * can never make the reader step past its input or allocate from untrusted
 * arithmetic.</p>
 */
final class Reader {

    private final byte[] bytes;
    private final int limit;
    private int position;

    Reader(byte[] bytes) {
        this(bytes, 0, bytes == null ? 0 : bytes.length);
    }

    Reader(byte[] bytes, int offset, int length) {
        if (bytes == null) {
            throw new MutationLogException(MutationLogFailure.INVALID_FRAME, "Encoded bytes cannot be null", null);
        }
        if (offset < 0 || length < 0 || offset > bytes.length || length > bytes.length - offset) {
            throw new MutationLogException(MutationLogFailure.INVALID_FRAME, "Encoded bounds are outside the input", null);
        }
        this.bytes = bytes;
        this.position = offset;
        this.limit = offset + length;
    }

    int u8() {
        require(1);
        return bytes[position++] & 0xFF;
    }

    int u16() {
        require(2);
        int value = ((bytes[position] & 0xFF) << 8) | (bytes[position + 1] & 0xFF);
        position += 2;
        return value;
    }

    long u32() {
        require(4);
        long value = ((long) (bytes[position] & 0xFF) << 24)
                | ((long) (bytes[position + 1] & 0xFF) << 16)
                | ((long) (bytes[position + 2] & 0xFF) << 8)
                | (bytes[position + 3] & 0xFF);
        position += 4;
        return value;
    }

    long u64() {
        require(8);
        long value = 0;
        for (int index = 0; index < 8; index++) {
            value = (value << 8) | (bytes[position + index] & 0xFFL);
        }
        position += 8;
        return value;
    }

    long i64() {
        return u64();
    }

    byte[] raw(int length) {
        if (length < 0) {
            throw new MutationLogException(MutationLogFailure.INVALID_FRAME, "A negative length is invalid", null);
        }
        require(length);
        byte[] value = Arrays.copyOfRange(bytes, position, position + length);
        position += length;
        return value;
    }

    void skip(int length) {
        require(length);
        position += length;
    }

    boolean hasRemaining() {
        return position < limit;
    }

    int remaining() {
        return limit - position;
    }

    int position() {
        return position;
    }

    byte[] all() {
        return Arrays.copyOf(bytes, bytes.length);
    }

    private void require(int length) {
        if (length < 0 || length > limit - position) {
            throw new MutationLogException(
                    MutationLogFailure.INVALID_FRAME,
                    "Encoded structure ends at byte " + position + " but needs " + length + " more bytes",
                    null);
        }
    }
}
