package org.ozim.db.internal.storage.publication;

import org.ozim.db.api.integrity.IntegrityMode;

/**
 * The fixed constants of the version-1 checkpoint and Manifest envelopes.
 *
 * <p>These are format facts, never tunable policy.</p>
 */
final class PublicationFormat {

    /** {@code OZIMDB\r\n}. */
    static final byte[] MAGIC = {0x4F, 0x5A, 0x49, 0x4D, 0x44, 0x42, 0x0D, 0x0A};

    /** The accepted format major version. */
    static final int MAJOR = 1;

    /** The accepted format minor version. */
    static final int MINOR = 0;

    /** The exact checkpoint header length in bytes. */
    static final int CHECKPOINT_HEADER_LENGTH = 112;

    /** The exact MANIFEST fixed layout length through {@code header_crc32c}. */
    static final int MANIFEST_HEADER_LENGTH = 152;

    /** The exact signed manifest prefix length, ending after {@code chain_head}. */
    static final int MANIFEST_SIGNED_PREFIX_LENGTH = 148;

    /** The SHA-256 digest and chain-head length. */
    static final int SHA256_LENGTH = 32;

    /** The trailer signature-length field length. */
    static final int SIGNATURE_LENGTH_FIELD_LENGTH = 4;

    /** The greatest value a {@code u32} field can carry. */
    static final long U32_MAXIMUM = 0xFFFF_FFFFL;

    /** The integrity-mode identifier of {@code NONE}. */
    static final int MODE_NONE = 0;

    /** The integrity-mode identifier of {@code HASH_CHAIN}. */
    static final int MODE_HASH_CHAIN = 1;

    /** The integrity-mode identifier of {@code SIGNED_HASH_CHAIN}. */
    static final int MODE_SIGNED_HASH_CHAIN = 2;

    private PublicationFormat() {
    }

    static int modeId(IntegrityMode mode) {
        return switch (mode) {
            case NONE -> MODE_NONE;
            case HASH_CHAIN -> MODE_HASH_CHAIN;
            case SIGNED_HASH_CHAIN -> MODE_SIGNED_HASH_CHAIN;
        };
    }

    static IntegrityMode modeOf(int identifier, String artifact, Long byteOffset) {
        return switch (identifier) {
            case MODE_NONE -> IntegrityMode.NONE;
            case MODE_HASH_CHAIN -> IntegrityMode.HASH_CHAIN;
            case MODE_SIGNED_HASH_CHAIN -> IntegrityMode.SIGNED_HASH_CHAIN;
            default -> throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "An integrity mode is 0, 1, or 2 but was " + identifier,
                    new PublicationDetail(artifact, byteOffset, null, "0, 1, or 2", Integer.toString(identifier)));
        };
    }
}
