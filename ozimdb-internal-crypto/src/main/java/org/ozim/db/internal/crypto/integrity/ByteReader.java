package org.ozim.db.internal.crypto.integrity;

import java.util.Arrays;

/**
 * The strictly bounded big-endian reader of the version-1 integrity encodings.
 *
 * <p>Reads are checked against the declared limit, so a malformed length can
 * never make the reader allocate or step past its input.</p>
 */
final class ByteReader {

    private final byte[] bytes;
    private final int limit;
    private int position;

    ByteReader(byte[] bytes) {
        this(bytes, 0, bytes == null ? 0 : bytes.length);
    }

    ByteReader(byte[] bytes, int offset, int length) {
        if (bytes == null) {
            throw new CryptoException(CryptoFailure.MALFORMED_ENVELOPE, "Encoded bytes cannot be null");
        }
        if (offset < 0 || length < 0 || offset > bytes.length || length > bytes.length - offset) {
            throw new CryptoException(CryptoFailure.MALFORMED_ENVELOPE, "Encoded bounds are outside the input");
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

    byte[] raw(int length) {
        if (length < 0) {
            throw new CryptoException(CryptoFailure.MALFORMED_ENVELOPE, "A negative length is invalid");
        }
        require(length);
        byte[] value = Arrays.copyOfRange(bytes, position, position + length);
        position += length;
        return value;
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
            throw new CryptoException(
                    CryptoFailure.MALFORMED_ENVELOPE,
                    "Encoded structure ends at byte " + position + " but needs " + length + " more bytes");
        }
    }
}
