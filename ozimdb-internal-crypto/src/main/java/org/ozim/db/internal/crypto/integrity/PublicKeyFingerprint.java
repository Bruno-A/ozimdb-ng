package org.ozim.db.internal.crypto.integrity;

import java.util.Arrays;

/**
 * The raw public-key fingerprint of the integrity format.
 *
 * <p>The fingerprint is {@code SHA-256("OZimDB/PublicKeyFingerprint/v1\0" ||
 * algorithm_id_u16 || raw_ed25519_public_key[32])}. It is stored raw, never as
 * text, and is bound by the commit signature rather than treated as a trust
 * root.</p>
 */
public final class PublicKeyFingerprint {

    /** The Ed25519 algorithm identifier. */
    public static final int ALGORITHM_ID_ED25519 = 1;

    /** The raw fingerprint length in bytes. */
    public static final int LENGTH = Sha256.LENGTH;

    /** The raw Ed25519 public-key length in bytes. */
    public static final int RAW_PUBLIC_KEY_LENGTH = 32;

    private static final String DOMAIN = "OZimDB/PublicKeyFingerprint/v1";

    private PublicKeyFingerprint() {
    }

    /**
     * Computes the fingerprint of a raw public key.
     *
     * @param algorithmId the algorithm identifier, exactly {@code 1}
     * @param rawPublicKey the 32-byte raw Ed25519 public key
     * @return the 32-byte fingerprint
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static byte[] of(int algorithmId, byte[] rawPublicKey) {
        if (algorithmId != ALGORITHM_ID_ED25519) {
            throw new CryptoException(
                    CryptoFailure.UNSUPPORTED_ALGORITHM,
                    "Unsupported public-key algorithm identifier " + algorithmId);
        }
        if (rawPublicKey == null || rawPublicKey.length != RAW_PUBLIC_KEY_LENGTH) {
            throw new CryptoException(
                    CryptoFailure.INVALID_KEY_MATERIAL,
                    "A raw Ed25519 public key is exactly " + RAW_PUBLIC_KEY_LENGTH + " bytes");
        }
        return Sha256.digest(new ByteWriter()
                .domain(DOMAIN)
                .u16(algorithmId)
                .raw(rawPublicKey)
                .toByteArray());
    }

    /**
     * Tells whether two fingerprints are equal in constant time.
     *
     * @param left one fingerprint
     * @param right the other fingerprint
     * @return {@code true} when both are 32 bytes and identical
     */
    public static boolean matches(byte[] left, byte[] right) {
        return left != null && right != null && Arrays.equals(left, right);
    }
}
