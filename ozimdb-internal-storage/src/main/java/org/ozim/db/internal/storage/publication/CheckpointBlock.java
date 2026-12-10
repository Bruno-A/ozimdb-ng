package org.ozim.db.internal.storage.publication;

import java.util.Arrays;

/**
 * One framed checkpoint content block.
 *
 * <pre>
 * block_type u16
 * block_flags u16
 * block_length u32
 * payload
 * crc32c u32
 * </pre>
 *
 * <p>Block length includes the complete block. The CRC covers block type through
 * the payload. Block types are {@code 1=schema}, {@code 2=index definition}, and
 * {@code 3=object}; version-1 flags are zero.</p>
 */
public final class CheckpointBlock {

    /** The schema descriptor block type. */
    public static final int TYPE_SCHEMA = 1;

    /** The index-definition block type. */
    public static final int TYPE_INDEX_DEFINITION = 2;

    /** The live-object block type. */
    public static final int TYPE_OBJECT = 3;

    /** The block frame header length before the payload. */
    public static final int HEADER_LENGTH = 8;

    /** The trailing CRC length. */
    public static final int CRC_LENGTH = 4;

    /** The minimum complete block length, a zero-entry block. */
    public static final int MINIMUM_LENGTH = HEADER_LENGTH + CRC_LENGTH;

    private CheckpointBlock() {
    }

    /**
     * One decoded block frame.
     *
     * @param type the block type, {@code 1..3}
     * @param flags the block flags, zero in version 1
     * @param payload the entry payload, empty for a zero-entry block
     */
    public record Frame(int type, int flags, byte[] payload) {

        /**
         * Validates and copies the frame.
         *
         * @throws IllegalArgumentException when the type or flags are outside the accepted set
         */
        public Frame {
            if (type < TYPE_SCHEMA || type > TYPE_OBJECT) {
                throw new IllegalArgumentException("A block type is 1, 2, or 3 but was " + type);
            }
            if (flags != 0) {
                throw new IllegalArgumentException("Version-1 block flags are zero but were " + flags);
            }
            if (payload == null) {
                throw new IllegalArgumentException("A block payload cannot be null");
            }
            payload = payload.clone();
        }

        /**
         * Returns a copy of the entry payload.
         *
         * @return the payload
         */
        @Override
        public byte[] payload() {
            return payload.clone();
        }

        /**
         * Creates a zero-entry block of a type.
         *
         * @param type the block type
         * @return the empty block
         */
        public static Frame empty(int type) {
            return new Frame(type, 0, new byte[0]);
        }
    }

    /**
     * Encodes one block frame.
     *
     * @param frame the frame
     * @return the encoded block
     * @throws IllegalArgumentException when the frame is null or its length overflows
     */
    public static byte[] encode(Frame frame) {
        if (frame == null) {
            throw new IllegalArgumentException("A block frame is required");
        }
        byte[] payload = frame.payload();
        long length = (long) HEADER_LENGTH + payload.length + CRC_LENGTH;
        if (length > Integer.MAX_VALUE - 8) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "A checkpoint block exceeds the addressable range at " + length + " bytes");
        }
        byte[] body = new ByteWriter((int) length)
                .u16(frame.type())
                .u16(frame.flags())
                .u32(length)
                .raw(payload)
                .toByteArray();
        int crc = Crc32c.of(body, 0, body.length);
        return new ByteWriter((int) length).raw(body).u32(Integer.toUnsignedLong(crc)).toByteArray();
    }

    static Frame decode(byte[] content, int offset, int end, String artifact) {
        if (offset + MINIMUM_LENGTH > end) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "A checkpoint block is shorter than the 12-byte minimum",
                    new PublicationDetail(
                            artifact, (long) offset, null, Integer.toString(MINIMUM_LENGTH), Integer.toString(end - offset)));
        }
        ByteReader reader = new ByteReader(content, offset, end - offset, artifact);
        int type = reader.u16();
        int flags = reader.u16();
        long declared = reader.u32();
        if (declared < MINIMUM_LENGTH || declared > end - offset) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "A checkpoint block length is outside the content",
                    new PublicationDetail(
                            artifact, (long) offset, null, "12.." + (end - offset), Long.toString(declared)));
        }
        int length = (int) declared;
        byte[] raw = Arrays.copyOfRange(content, offset, offset + length);
        int expected = Crc32c.of(raw, 0, length - CRC_LENGTH);
        int actual = Crc32c.trailing(raw, length);
        if (expected != actual) {
            throw new PublicationException(
                    PublicationFailure.CRC_MISMATCH,
                    "A checkpoint block CRC does not cover its type, flags, length, and payload",
                    new PublicationDetail(
                            artifact, (long) offset, null, Integer.toHexString(expected), Integer.toHexString(actual)));
        }
        if (type < TYPE_SCHEMA || type > TYPE_OBJECT) {
            throw new PublicationException(
                    PublicationFailure.CORRUPTION,
                    "An unknown checkpoint block type is fatal",
                    new PublicationDetail(artifact, (long) offset, null, "1, 2, or 3", Integer.toString(type)));
        }
        if (flags != 0) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "Version-1 block flags are zero",
                    new PublicationDetail(artifact, (long) offset, null, "0", Integer.toHexString(flags)));
        }
        int payloadLength = length - MINIMUM_LENGTH;
        int payloadEnd = (int) ((long) HEADER_LENGTH + payloadLength);
        return new Frame(type, flags, Arrays.copyOfRange(raw, HEADER_LENGTH, payloadEnd));
    }
}
