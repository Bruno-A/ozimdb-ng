package org.ozim.db.internal.schema.codec;

import java.util.Arrays;

/**
 * The strictly bounded big-endian reader of the scalar codec.
 *
 * <p>Every read is checked against the declared limit, so a malformed count or
 * length can never make the reader step past its input or allocate from
 * untrusted arithmetic.</p>
 */
final class PayloadReader {

    private final byte[] bytes;
    private final int limit;
    private int position;

    PayloadReader(byte[] bytes) {
        if (bytes == null) {
            throw new IllegalArgumentException("Encoded bytes cannot be null");
        }
        this.bytes = bytes;
        this.limit = bytes.length;
    }    int u8() {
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

    int i32() {
        return (int) u32();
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
            throw new SchemaValueCodecException(
                    SchemaValueCodecFailure.LENGTH_OUT_OF_RANGE,
                    "A negative length is invalid",
                    new SchemaValueCodecDetail((long) position, "a non-negative length", Integer.toString(length)),
                    null);
        }
        require(length);
        byte[] value = Arrays.copyOfRange(bytes, position, position + length);
        position += length;
        return value;
    }

    byte[] captured(int from) {
        return Arrays.copyOfRange(bytes, from, position);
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

    private void require(int length) {
        if (length < 0 || length > limit - position) {
            throw new SchemaValueCodecException(
                    SchemaValueCodecFailure.LENGTH_OUT_OF_RANGE,
                    "Encoded structure ends at byte " + position + " but needs " + length + " more bytes",
                    new SchemaValueCodecDetail(
                            (long) position,
                            "a structure within the enclosing payload",
                            (limit - position) + " remaining bytes"),
                    null);
        }
    }
}
