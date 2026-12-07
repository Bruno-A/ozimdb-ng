package org.ozim.db.internal.crypto.integrity;

import org.ozim.db.api.integrity.KeyId;

/**
 * The canonical preimage of a signed checkpoint.
 *
 * <pre>
 * "OZimDB/CheckpointSignature/v1\0"
 * || exact checkpoint bytes from offset 0 through the trailing sha256[32]
 * || key_id_length u32
 * || key_id
 * || public_key_fingerprint[32]
 * </pre>
 *
 * <p>The signed prefix is {@code 112 + content_length + 32} bytes in version 1,
 * so it authenticates the fixed header, the ordered content blocks, their CRCs,
 * and the checkpoint SHA-256. The signature envelope itself stays outside the
 * signed range.</p>
 */
public final class CheckpointSignaturePreimage {

    private static final String DOMAIN = "OZimDB/CheckpointSignature/v1";

    /** The fixed part of the version-1 signed prefix before checkpoint content. */
    private static final int FIXED_PREFIX_LENGTH = 112;

    private CheckpointSignaturePreimage() {
    }

    /**
     * Builds the exact signed byte range of one checkpoint.
     *
     * @param checkpointPrefix the checkpoint bytes through the trailing SHA-256
     * @param keyId the external signing-key identity
     * @param publicKeyFingerprint the 32-byte raw fingerprint of the signing key
     * @return the preimage bytes
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     */
    public static byte[] build(byte[] checkpointPrefix, KeyId keyId, byte[] publicKeyFingerprint) {
        if (checkpointPrefix == null || checkpointPrefix.length < FIXED_PREFIX_LENGTH + Sha256.LENGTH) {
            throw new IllegalArgumentException(
                    "A checkpoint signed prefix is at least " + (FIXED_PREFIX_LENGTH + Sha256.LENGTH) + " bytes");
        }
        if (keyId == null) {
            throw new IllegalArgumentException("Key ID cannot be null");
        }
        if (publicKeyFingerprint == null || publicKeyFingerprint.length != PublicKeyFingerprint.LENGTH) {
            throw new IllegalArgumentException(
                    "A public-key fingerprint is exactly " + PublicKeyFingerprint.LENGTH + " bytes");
        }
        return SignaturePreimage.build(DOMAIN, checkpointPrefix, keyId, publicKeyFingerprint);
    }
}
