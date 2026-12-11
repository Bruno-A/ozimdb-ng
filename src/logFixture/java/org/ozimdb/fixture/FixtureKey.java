package org.ozimdb.fixture;

import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.PublicKey;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.internal.crypto.integrity.Ed25519;
import org.ozim.db.internal.crypto.integrity.PublicKeyFingerprint;

/**
 * The deterministic signing key of the mutation-log fixture.
 *
 * <p>The key is fixed, never generated, so every signature the fixture produces
 * is byte-for-byte reproducible and the retained evidence stays comparable
 * across runs and Integrity Modes. The commit chain, the checkpoint, and the
 * Manifest all use this one key.</p>
 */
final class FixtureKey {

    /** The fixed Key ID of the fixture key. */
    static final KeyId KEY_ID = KeyId.of("test-key-1");

    private static final String ED25519_SEED =
            "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60";
    private static final String ED25519_PUBLIC =
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a";

    private final PrivateKey privateKey;
    private final PublicKey publicKey;
    private final byte[] fingerprint;

    private FixtureKey() {
        this.privateKey = Ed25519.privateKeyFromSeed(Segments.unhex(ED25519_SEED));
        this.publicKey = Ed25519.publicKeyFromRaw(Segments.unhex(ED25519_PUBLIC));
        this.fingerprint = PublicKeyFingerprint.of(
                PublicKeyFingerprint.ALGORITHM_ID_ED25519, Ed25519.rawPublicKey(publicKey));
    }

    /**
     * Returns the fixture key.
     *
     * @return the deterministic key
     */
    static FixtureKey of() {
        return new FixtureKey();
    }

    /**
     * Signs one message.
     *
     * @param message the signed message
     * @return the raw Ed25519 signature
     */
    byte[] sign(byte[] message) {
        return Ed25519.sign(privateKey, message);
    }

    /**
     * Verifies one signature with the fixture key.
     *
     * @param message the signed message
     * @param signature the raw Ed25519 signature
     * @return {@code true} when the signature verifies
     */
    boolean verify(byte[] message, byte[] signature) {
        return Ed25519.verify(publicKey, message, signature);
    }

    /**
     * Returns the X.509 encoded public key.
     *
     * @return the encoded public key
     */
    byte[] publicKeyEncoded() {
        return publicKey.getEncoded();
    }

    /**
     * Returns the raw 32-byte Ed25519 public key.
     *
     * @return the raw public key
     */
    byte[] rawPublicKey() {
        return Ed25519.rawPublicKey(publicKey);
    }

    /**
     * Returns the domain-separated public-key fingerprint.
     *
     * @return a copy of the fingerprint
     */
    byte[] fingerprint() {
        return fingerprint.clone();
    }

    /**
     * Returns the Key ID of the fixture key.
     *
     * @return the Key ID
     */
    KeyId keyId() {
        return KEY_ID;
    }

    /**
     * Returns the UTF-8 byte length of the Key ID.
     *
     * @return the Key ID length in bytes
     */
    int keyIdLength() {
        return KEY_ID.value().getBytes(StandardCharsets.UTF_8).length;
    }
}
