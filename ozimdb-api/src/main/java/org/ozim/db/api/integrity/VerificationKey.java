package org.ozim.db.api.integrity;

import java.security.PublicKey;

/**
 * One externally managed public-key trust entry.
 *
 * <p>Algorithm and fingerprint validation is performed by the operation that
 * consumes the key.</p>
 *
 * @param id opaque external key identity
 * @param publicKey trusted public verification key
 */
public record VerificationKey(KeyId id, PublicKey publicKey) {
    public VerificationKey {
        if (id == null || publicKey == null) {
            throw new IllegalArgumentException("Verification key ID and public key cannot be null");
        }
    }
}
