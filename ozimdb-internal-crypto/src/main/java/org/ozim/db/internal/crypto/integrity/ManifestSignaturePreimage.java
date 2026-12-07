package org.ozim.db.internal.crypto.integrity;

import org.ozim.db.api.integrity.KeyId;

/**
 * The canonical preimage of a signed {@code MANIFEST}.
 *
 * <pre>
 * "OZimDB/ManifestSignature/v1\0"
 * || exact manifest bytes from offset 0 through chain_head[32]
 * || key_id_length u32
 * || key_id
 * || public_key_fingerprint[32]
 * </pre>
 *
 * <p>The signed prefix is exactly 148 bytes in version 1, ending after
 * {@code chain_head} and excluding the header CRC and the signature fields. The
 * signature therefore binds the database identity, the publication metadata,
 * the checkpoint length and SHA-256, and the chain head.</p>
 */
public final class ManifestSignaturePreimage {

    private static final String DOMAIN = "OZimDB/ManifestSignature/v1";

    /** The exact version-1 signed manifest prefix length. */
    private static final int SIGNED_PREFIX_LENGTH = 148;

    private ManifestSignaturePreimage() {
    }

    /**
     * Builds the exact signed byte range of one manifest.
     *
     * @param manifestPrefix the manifest bytes through {@code chain_head}
     * @param keyId the external signing-key identity
     * @param publicKeyFingerprint the 32-byte raw fingerprint of the signing key
     * @return the preimage bytes
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     */
    public static byte[] build(byte[] manifestPrefix, KeyId keyId, byte[] publicKeyFingerprint) {
        if (manifestPrefix == null || manifestPrefix.length != SIGNED_PREFIX_LENGTH) {
            throw new IllegalArgumentException(
                    "A version-1 signed manifest prefix is exactly " + SIGNED_PREFIX_LENGTH + " bytes");
        }
        if (keyId == null) {
            throw new IllegalArgumentException("Key ID cannot be null");
        }
        if (publicKeyFingerprint == null || publicKeyFingerprint.length != PublicKeyFingerprint.LENGTH) {
            throw new IllegalArgumentException(
                    "A public-key fingerprint is exactly " + PublicKeyFingerprint.LENGTH + " bytes");
        }
        return SignaturePreimage.build(DOMAIN, manifestPrefix, keyId, publicKeyFingerprint);
    }
}
