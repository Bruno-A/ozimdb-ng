package org.ozim.db.internal.storage.publication;

/**
 * The strictly bounded big-endian reader of the checkpoint and Manifest
 * envelopes.
 *
 * <p>Every read is checked against the declared limit, so a malformed length can
 * never make the reader step past its input or allocate from untrusted
 * arithmetic.</p>
 */
final class ByteReader {

    private final byte[] bytes;
    private final String artifact;
    private final int limit;
    private int position;

    ByteReader(byte[] bytes, String artifact) {
        this(bytes, 0, bytes == null ? 0 : bytes.length, artifact);
    }

    ByteReader(byte[] bytes, int offset, int length, String artifact) {
        if (bytes == null) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "Encoded bytes cannot be null",
                    new PublicationDetail(artifact, null, null, null, null));
        }
        if (offset < 0 || length < 0 || offset > bytes.length || length > bytes.length - offset) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "Encoded bounds are outside the input",
                    new PublicationDetail(artifact, (long) offset, null, null, Integer.toString(length)));
        }
        this.bytes = bytes;
        this.artifact = artifact;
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
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "A negative length is invalid",
                    new PublicationDetail(artifact, (long) position, null, "a non-negative length", Integer.toString(length)));
        }
        require(length);
        byte[] value = java.util.Arrays.copyOfRange(bytes, position, position + length);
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

    private void require(int length) {
        if (length < 0 || length > limit - position) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "The artifact ends at byte " + limit + " but a structure at " + position
                            + " needs " + length + " more bytes",
                    new PublicationDetail(
                            artifact, (long) position, null, Integer.toString(length), Integer.toString(remaining())));
        }
    }
}
