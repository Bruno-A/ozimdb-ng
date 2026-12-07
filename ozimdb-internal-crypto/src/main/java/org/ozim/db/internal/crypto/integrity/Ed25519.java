package org.ozim.db.internal.crypto.integrity;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.EdECPublicKey;
import java.security.spec.EdECPoint;
import java.security.spec.EdECPrivateKeySpec;
import java.security.spec.EdECPublicKeySpec;
import java.security.spec.NamedParameterSpec;
import java.util.Arrays;

/**
 * Pure Ed25519 signing and verification.
 *
 * <p>{@code SHA256withEd25519} is never used. Every operation fails closed with
 * {@link CryptoFailure#CRYPTO_UNAVAILABLE} when the runtime cannot provide
 * Ed25519; there is no downgrade path to another algorithm or mode.</p>
 */
public final class Ed25519 {

    /** The Ed25519 signature algorithm identifier. */
    public static final int ALGORITHM_ID = 1;

    /** The raw signature length in bytes. */
    public static final int SIGNATURE_LENGTH = 64;

    /** The raw public-key length in bytes. */
    public static final int PUBLIC_KEY_LENGTH = 32;

    private static final String ALGORITHM = "Ed25519";
    private static final int PRIVATE_KEY_SEED_LENGTH = 32;
    private static final BigInteger MASK_255 = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.ONE);

    private Ed25519() {
    }

    /**
     * Tells whether the runtime provides Ed25519.
     *
     * @return {@code true} when Ed25519 is available
     */
    public static boolean isAvailable() {
        try {
            Signature.getInstance(ALGORITHM);
            return true;
        } catch (GeneralSecurityException exception) {
            return false;
        }
    }

    /**
     * Signs a message with a private key.
     *
     * @param privateKey the Ed25519 private key
     * @param message the exact preimage bytes
     * @return the 64-byte raw signature
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static byte[] sign(PrivateKey privateKey, byte[] message) {
        if (privateKey == null) {
            throw new IllegalArgumentException("Signing key cannot be null");
        }
        if (message == null) {
            throw new IllegalArgumentException("Signed message cannot be null");
        }
        try {
            Signature signature = Signature.getInstance(ALGORITHM);
            signature.initSign(privateKey);
            signature.update(message);
            return signature.sign();
        } catch (GeneralSecurityException exception) {
            throw new CryptoException(
                    CryptoFailure.CRYPTO_UNAVAILABLE, "The runtime cannot sign with Ed25519", exception);
        }
    }

    /**
     * Verifies a raw signature.
     *
     * @param publicKey the Ed25519 public key
     * @param message the exact preimage bytes
     * @param rawSignature the 64-byte raw signature
     * @return {@code true} when the signature verifies
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static boolean verify(PublicKey publicKey, byte[] message, byte[] rawSignature) {
        if (publicKey == null) {
            throw new IllegalArgumentException("Verification key cannot be null");
        }
        if (message == null) {
            throw new IllegalArgumentException("Verified message cannot be null");
        }
        if (rawSignature == null || rawSignature.length != SIGNATURE_LENGTH) {
            throw new CryptoException(
                    CryptoFailure.MALFORMED_ENVELOPE,
                    "An Ed25519 signature is exactly " + SIGNATURE_LENGTH + " bytes");
        }
        try {
            Signature signature = Signature.getInstance(ALGORITHM);
            signature.initVerify(publicKey);
            signature.update(message);
            return signature.verify(rawSignature);
        } catch (GeneralSecurityException exception) {
            throw new CryptoException(
                    CryptoFailure.CRYPTO_UNAVAILABLE, "The runtime cannot verify with Ed25519", exception);
        }
    }

    /**
     * Returns the raw 32-byte Ed25519 public key.
     *
     * @param publicKey the Ed25519 public key
     * @return the raw key in its standard encoding
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static byte[] rawPublicKey(PublicKey publicKey) {
        if (!(publicKey instanceof EdECPublicKey edKey)) {
            throw new CryptoException(
                    CryptoFailure.INVALID_KEY_MATERIAL, "The verification key is not an Ed25519 public key");
        }
        EdECPoint point = edKey.getPoint();
        byte[] raw = new byte[PUBLIC_KEY_LENGTH];
        byte[] y = point.getY().and(MASK_255).toByteArray();
        for (int index = 0; index < y.length && index < PUBLIC_KEY_LENGTH; index++) {
            raw[index] = y[y.length - 1 - index];
        }
        if (point.isXOdd()) {
            raw[PUBLIC_KEY_LENGTH - 1] |= (byte) 0x80;
        }
        return raw;
    }

    /**
     * Builds an Ed25519 public key from its raw 32-byte encoding.
     *
     * @param rawPublicKey the raw key
     * @return the public key
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static PublicKey publicKeyFromRaw(byte[] rawPublicKey) {
        if (rawPublicKey == null || rawPublicKey.length != PUBLIC_KEY_LENGTH) {
            throw new CryptoException(
                    CryptoFailure.INVALID_KEY_MATERIAL,
                    "A raw Ed25519 public key is exactly " + PUBLIC_KEY_LENGTH + " bytes");
        }
        byte[] encoded = rawPublicKey.clone();
        boolean xOdd = (encoded[PUBLIC_KEY_LENGTH - 1] & 0x80) != 0;
        encoded[PUBLIC_KEY_LENGTH - 1] &= 0x7F;
        BigInteger y = BigInteger.ZERO;
        for (int index = PUBLIC_KEY_LENGTH - 1; index >= 0; index--) {
            y = y.shiftLeft(8).or(BigInteger.valueOf(encoded[index] & 0xFF));
        }
        try {
            KeyFactory factory = KeyFactory.getInstance(ALGORITHM);
            return factory.generatePublic(new EdECPublicKeySpec(NamedParameterSpec.ED25519, new EdECPoint(xOdd, y)));
        } catch (GeneralSecurityException exception) {
            throw new CryptoException(
                    CryptoFailure.CRYPTO_UNAVAILABLE, "The runtime cannot build an Ed25519 public key", exception);
        }
    }

    /**
     * Builds an Ed25519 private key from its 32-byte seed.
     *
     * @param seed the raw seed
     * @return the private key
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static PrivateKey privateKeyFromSeed(byte[] seed) {
        if (seed == null || seed.length != PRIVATE_KEY_SEED_LENGTH) {
            throw new CryptoException(
                    CryptoFailure.INVALID_KEY_MATERIAL,
                    "An Ed25519 seed is exactly " + PRIVATE_KEY_SEED_LENGTH + " bytes");
        }
        try {
            KeyFactory factory = KeyFactory.getInstance(ALGORITHM);
            return factory.generatePrivate(new EdECPrivateKeySpec(NamedParameterSpec.ED25519, seed.clone()));
        } catch (GeneralSecurityException exception) {
            throw new CryptoException(
                    CryptoFailure.CRYPTO_UNAVAILABLE, "The runtime cannot build an Ed25519 private key", exception);
        }
    }

    /**
     * Checks a key pair belongs together by signing and verifying a probe.
     *
     * @param privateKey the private key
     * @param publicKey the public key
     * @return {@code true} when the pair matches
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static boolean formsPair(PrivateKey privateKey, PublicKey publicKey) {
        byte[] probe = new byte[] {0x4F, 0x5A, 0x69, 0x6D};
        byte[] signature = sign(privateKey, probe);
        return verify(publicKey, probe, signature);
    }

    /**
     * Tells whether two raw signatures are equal.
     *
     * @param left one signature
     * @param right the other signature
     * @return {@code true} when both are identical
     */
    public static boolean sameSignature(byte[] left, byte[] right) {
        return left != null && right != null && Arrays.equals(left, right);
    }
}
