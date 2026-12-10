package org.ozim.db.internal.storage.log;

import java.util.Arrays;

/**
 * The 32-bit framed mutation record envelope of storage major version 1.
 *
 * <pre>
 * total_frame_length u32
 * record_type u16
 * record_flags u16
 * transaction_id u64
 * payload
 * crc32c u32
 * </pre>
 *
 * <p>{@code total_frame_length} includes the length field, the header, the
 * payload, and the CRC. The CRC covers the length field through the payload.</p>
 */
final class Frame {

    private Frame() {
    }

    /**
     * Encodes one complete frame.
     *
     * @param type the record type
     * @param flags the record flags
     * @param transactionId the transaction identity
     * @param payload the payload bytes
     * @return the encoded frame
     */
    static byte[] encode(RecordType type, int flags, long transactionId, byte[] payload) {
        if (type == null) {
            throw new IllegalArgumentException("Record type cannot be null");
        }
        if (payload == null) {
            throw new IllegalArgumentException("Payload cannot be null");
        }
        long total = (long) StorageFormat.FRAME_HEADER_LENGTH + payload.length + StorageFormat.FRAME_CRC_LENGTH;
        if (total > Integer.MAX_VALUE) {
            throw new MutationLogException(MutationLogFailure.INVALID_FRAME, "A frame cannot exceed the addressable length", null);
        }
        Writer writer = new Writer((int) total);
        writer.u32(total)
                .u16(type.id())
                .u16(flags)
                .u64(transactionId)
                .raw(payload);
        byte[] covered = writer.toByteArray();
        Crc32c.append(writer, covered);
        return writer.toByteArray();
    }

    /**
     * Returns the total frame length a record would occupy.
     *
     * @param payloadLength the payload length
     * @return the total frame length
     */
    static int lengthOf(int payloadLength) {
        return (int) ((long) StorageFormat.FRAME_HEADER_LENGTH
                + payloadLength
                + StorageFormat.FRAME_CRC_LENGTH);
    }

    /**
     * Returns the payload version prefix of every typed payload.
     *
     * @return the four-byte {@code PV1} prefix
     */
    static byte[] payloadPrefix() {
        return new Writer(StorageFormat.PAYLOAD_PREFIX_LENGTH)
                .u8(StorageFormat.PAYLOAD_MAJOR)
                .u8(StorageFormat.PAYLOAD_MINOR)
                .u16(0)
                .toByteArray();
    }

    /**
     * Validates the exact payload version prefix and zero reserved bytes.
     *
     * @param payload the payload bytes
     * @param detail the corruption location of the enclosing record
     */
    static void requirePayloadPrefix(byte[] payload, CorruptionDetail detail) {
        if (payload.length < StorageFormat.PAYLOAD_PREFIX_LENGTH) {
            throw new MutationLogException(
                    MutationLogFailure.INVALID_PAYLOAD_VERSION,
                    "A typed payload is shorter than its version prefix",
                    detail.at(detail.byteOffset() == null ? 0 : detail.byteOffset()),
                    null);
        }
        if (payload[0] != StorageFormat.PAYLOAD_MAJOR || payload[1] != StorageFormat.PAYLOAD_MINOR) {
            throw new MutationLogException(
                    MutationLogFailure.INVALID_PAYLOAD_VERSION,
                    "Unsupported payload version " + (payload[0] & 0xFF) + "." + (payload[1] & 0xFF),
                    detail,
                    null);
        }
        int reserved = ((payload[2] & 0xFF) << 8) | (payload[3] & 0xFF);
        if (reserved != 0) {
            throw new MutationLogException(
                    MutationLogFailure.INVALID_PAYLOAD_VERSION, "A payload version prefix has non-zero reserved bytes",
                    detail, null);
        }
    }

    /**
     * Returns a copy of a byte range.
     *
     * @param bytes the buffer
     * @param offset the first byte
     * @param length the length
     * @return the copy
     */
    static byte[] slice(byte[] bytes, int offset, int length) {
        return Arrays.copyOfRange(bytes, offset, offset + length);
    }
}
