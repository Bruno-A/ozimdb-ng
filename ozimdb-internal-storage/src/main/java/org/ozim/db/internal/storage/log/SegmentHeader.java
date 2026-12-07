package org.ozim.db.internal.storage.log;

import java.util.Arrays;
import java.util.UUID;

/**
 * The 56-byte segment header of storage major version 1.
 *
 * <pre>
 * magic[8]
 * major u8
 * minor u8
 * flags u16
 * header_length u32 = 56
 * database_uuid[16]
 * integrity_mode u8
 * reserved[3]
 * segment_sequence u64
 * previous_segment_sequence u64
 * header_crc32c u32
 * </pre>
 *
 * <p>The header CRC covers every preceding byte. Segment sequences are
 * contiguous and the previous link names the immediately lower sequence, or
 * {@code 0} at genesis.</p>
 */
final class SegmentHeader {

    private final long segmentSequence;
    private final long previousSegmentSequence;

    private SegmentHeader(long segmentSequence, long previousSegmentSequence) {
        this.segmentSequence = segmentSequence;
        this.previousSegmentSequence = previousSegmentSequence;
    }

    /**
     * Encodes a header.
     *
     * @param databaseUuid the database identity
     * @param integrityMode the mode identifier
     * @param segmentSequence the segment sequence
     * @param previousSegmentSequence the linked lower sequence, {@code 0} at genesis
     * @return the 56 header bytes
     */
    static byte[] encode(UUID databaseUuid, int integrityMode, long segmentSequence, long previousSegmentSequence) {
        if (databaseUuid == null) {
            throw new IllegalArgumentException("Database UUID cannot be null");
        }
        Writer writer = new Writer(StorageFormat.SEGMENT_HEADER_LENGTH);
        writer.raw(StorageFormat.MAGIC)
                .u8(StorageFormat.MAJOR)
                .u8(StorageFormat.MINOR)
                .u16(0)
                .u32(StorageFormat.SEGMENT_HEADER_LENGTH)
                .u64(databaseUuid.getMostSignificantBits())
                .u64(databaseUuid.getLeastSignificantBits())
                .u8(integrityMode)
                .u8(0)
                .u8(0)
                .u8(0)
                .u64(segmentSequence)
                .u64(previousSegmentSequence);
        byte[] covered = writer.toByteArray();
        Crc32c.append(writer, covered);
        return writer.toByteArray();
    }

    /**
     * Decodes and fully validates a header.
     *
     * @param header the header bytes
     * @param artifact the database-relative artifact name
     * @param sequenceFromName the sequence encoded in the file name
     * @param expectedPrevious the linked sequence the previous segment ended on
     * @param expectedDatabaseUuid the database identity from configuration
     * @param expectedIntegrityMode the mode identifier from configuration
     * @return the validated header
     */
    static SegmentHeader decode(
            byte[] header,
            String artifact,
            long sequenceFromName,
            long expectedPrevious,
            UUID expectedDatabaseUuid,
            int expectedIntegrityMode) {
        long segmentSequence = sequenceFromName;
        if (header.length != StorageFormat.SEGMENT_HEADER_LENGTH) {
            throw corrupt(artifact, segmentSequence, 0L, null, "header length " + StorageFormat.SEGMENT_HEADER_LENGTH,
                    "header length " + header.length,
                    "A segment header is exactly " + StorageFormat.SEGMENT_HEADER_LENGTH + " bytes");
        }
        int expectedCrc = Crc32c.of(header, 0, header.length - StorageFormat.FRAME_CRC_LENGTH);
        int actualCrc = Crc32c.trailing(header, header.length);
        if (expectedCrc != actualCrc) {
            throw corrupt(artifact, segmentSequence, 0L, null,
                    Integer.toHexString(expectedCrc), Integer.toHexString(actualCrc),
                    "The segment header CRC does not match its coverage");
        }
        if (!Arrays.equals(Arrays.copyOfRange(header, 0, StorageFormat.MAGIC.length), StorageFormat.MAGIC)) {
            throw corrupt(artifact, segmentSequence, 0L, null, "OZIMDB\\r\\n", "other",
                    "A segment header does not start with the version-1 magic");
        }
        Reader reader = new Reader(header);
        reader.skip(StorageFormat.MAGIC.length);
        int major = reader.u8();
        int minor = reader.u8();
        if (major != StorageFormat.MAJOR || minor != StorageFormat.MINOR) {
            throw corrupt(artifact, segmentSequence, 8L, null,
                    StorageFormat.MAJOR + "." + StorageFormat.MINOR, major + "." + minor,
                    "Unsupported storage format version");
        }
        int flags = reader.u16();
        if (flags != 0) {
            throw corrupt(artifact, segmentSequence, 10L, null, "0", Integer.toString(flags),
                    "Version-1 segment header flags are zero");
        }
        long headerLength = reader.u32();
        if (headerLength != StorageFormat.SEGMENT_HEADER_LENGTH) {
            throw corrupt(artifact, segmentSequence, 12L, null,
                    Integer.toString(StorageFormat.SEGMENT_HEADER_LENGTH), Long.toString(headerLength),
                    "The declared segment header length is not the accepted length");
        }
        long uuidHigh = reader.u64();
        long uuidLow = reader.u64();
        UUID databaseUuid = new UUID(uuidHigh, uuidLow);
        if (expectedDatabaseUuid != null && !databaseUuid.equals(expectedDatabaseUuid)) {
            throw corrupt(artifact, segmentSequence, 16L, null,
                    expectedDatabaseUuid.toString(), databaseUuid.toString(),
                    "The segment Database UUID differs from the configured identity");
        }
        int integrityMode = reader.u8();
        if (integrityMode != expectedIntegrityMode) {
            throw corrupt(artifact, segmentSequence, 32L, null,
                    Integer.toString(expectedIntegrityMode), Integer.toString(integrityMode),
                    "The segment Integrity Mode differs from the configured mode");
        }
        for (int index = 0; index < 3; index++) {
            int reserved = reader.u8();
            if (reserved != 0) {
                throw corrupt(artifact, segmentSequence, 33L + index, null, "0", Integer.toString(reserved),
                        "Version-1 reserved bytes are zero");
            }
        }
        long encodedSequence = reader.u64();
        long previousSegmentSequence = reader.u64();
        if (encodedSequence != sequenceFromName) {
            throw corrupt(artifact, segmentSequence, 36L, null,
                    Long.toString(sequenceFromName), Long.toString(encodedSequence),
                    "The segment sequence in the header differs from the file name");
        }
        if (previousSegmentSequence != expectedPrevious) {
            throw corrupt(artifact, segmentSequence, 44L, null,
                    Long.toString(expectedPrevious), Long.toString(previousSegmentSequence),
                    "The previous-segment link is not the immediately lower sequence");
        }
        return new SegmentHeader(encodedSequence, previousSegmentSequence);
    }

    long segmentSequence() {
        return segmentSequence;
    }

    long previousSegmentSequence() {
        return previousSegmentSequence;
    }

    private static MutationLogException corrupt(
            String artifact,
            long segmentSequence,
            Long byteOffset,
            Integer recordTypeId,
            String expected,
            String actual,
            String message) {
        return new MutationLogException(
                MutationLogFailure.CORRUPTION,
                message,
                new CorruptionDetail(artifact, byteOffset, segmentSequence, recordTypeId, null, expected, actual),
                null);
    }
}
