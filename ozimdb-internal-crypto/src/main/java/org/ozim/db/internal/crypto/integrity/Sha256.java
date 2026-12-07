package org.ozim.db.internal.crypto.integrity;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * The single SHA-256 primitive of the integrity format.
 *
 * <p>SHA-256 is algorithm identifier {@code 1} for chain heads, digests, and
 * fingerprints. No other digest is accepted in storage major version 1.</p>
 */
public final class Sha256 {

    /** The raw SHA-256 length in bytes. */
    public static final int LENGTH = 32;

    private static final String ALGORITHM = "SHA-256";

    private Sha256() {
    }

    /**
     * Digests the concatenation of the parts, in order.
     *
     * @param parts the byte parts to digest; a zero-length array digests the
     *     empty input
     * @return the 32-byte digest
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static byte[] digest(byte[]... parts) {
        MessageDigest digest = newDigest();
        for (byte[] part : parts) {
            if (part == null) {
                throw new IllegalArgumentException("Digest input part cannot be null");
            }
            digest.update(part);
        }
        return digest.digest();
    }

    /**
     * Returns a fresh digest instance.
     *
     * @return a new SHA-256 digest
     */
    public static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance(ALGORITHM);
        } catch (NoSuchAlgorithmException exception) {
            throw new CryptoException(
                    CryptoFailure.CRYPTO_UNAVAILABLE, "The runtime provides no SHA-256", exception);
        }
    }

    /**
     * Returns the SHA-256 digest of the empty input.
     *
     * @return the 32-byte digest of zero bytes
     */
    public static byte[] emptyDigest() {
        return digest();
    }
}
