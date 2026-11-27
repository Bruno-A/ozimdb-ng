package org.ozim.db.api.integrity;

import java.security.PrivateKey;
import java.security.PublicKey;

/**
 * One externally managed signing identity and its private/public key pair.
 *
 * <p>Key material is not persisted by OZimDB. Algorithm, pair, and fingerprint
 * validation is performed by the operation that consumes the key.</p>
 *
 * @param id opaque external key identity
 * @param privateKey private signing key
 * @param publicKey corresponding public verification key
 */
public record SigningKey(KeyId id, PrivateKey privateKey, PublicKey publicKey) {
    public SigningKey {
        if (id == null || privateKey == null || publicKey == null) {
            throw new IllegalArgumentException("Signing key ID and key material cannot be null");
        }
    }
}
