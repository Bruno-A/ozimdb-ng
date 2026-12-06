package org.ozim.db.internal.storage.log;

/**
 * The fixed constants of the version-1 storage format.
 *
 * <p>These are format facts, not tunable policy. Operational limits such as the
 * segment size and the maximum frame length are configuration and are never
 * encoded in the binary format.</p>
 */
final class StorageFormat {

    /** {@code OZIMDB\r\n}. */
    static final byte[] MAGIC = {0x4F, 0x5A, 0x49, 0x4D, 0x44, 0x42, 0x0D, 0x0A};

    /** The accepted format major version. */
    static final int MAJOR = 1;

    /** The accepted format minor version. */
    static final int MINOR = 0;

    /**
     * The exact segment header length in bytes.
     *
     * <p>{@code magic[8] major u8 minor u8 flags u16 header_length u32
     * database_uuid[16] integrity_mode u8 reserved[3] segment_sequence u64
     * previous_segment_sequence u64 header_crc32c u32} sums to 56.</p>
     */
    static final int SEGMENT_HEADER_LENGTH = 56;

    /** The frame header length before the payload. */
    static final int FRAME_HEADER_LENGTH = 16;

    /** The trailing CRC length. */
    static final int FRAME_CRC_LENGTH = 4;

    /** The minimum complete frame length. */
    static final int MIN_FRAME_LENGTH = FRAME_HEADER_LENGTH + FRAME_CRC_LENGTH;

    /** The record flag that marks a safely skippable optional record. */
    static final int FLAG_SKIPPABLE_OPTIONAL = 1;

    /** The accepted payload major version. */
    static final int PAYLOAD_MAJOR = 1;

    /** The accepted payload minor version. */
    static final int PAYLOAD_MINOR = 0;

    /** The payload version prefix length. */
    static final int PAYLOAD_PREFIX_LENGTH = 4;

    /** The integrity mode identifier of {@code NONE}. */
    static final int MODE_NONE = 0;

    /** The integrity mode identifier of {@code HASH_CHAIN}. */
    static final int MODE_HASH_CHAIN = 1;

    /** The integrity mode identifier of {@code SIGNED_HASH_CHAIN}. */
    static final int MODE_SIGNED_HASH_CHAIN = 2;

    private StorageFormat() {
    }
}
