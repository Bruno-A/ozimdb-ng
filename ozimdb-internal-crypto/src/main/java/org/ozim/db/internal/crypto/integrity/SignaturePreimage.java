package org.ozim.db.internal.crypto.integrity;

import java.nio.charset.StandardCharsets;
import org.ozim.db.api.integrity.KeyId;

/**
 * The shared canonical shape of the checkpoint and Manifest signature
 * preimages: a domain separator, the exact signed bytes, and the bound key
 * metadata.
 */
final class SignaturePreimage {

    private SignaturePreimage() {
    }

    static byte[] build(String domain, byte[] signedBytes, KeyId keyId, byte[] publicKeyFingerprint) {
        if (keyId == null) {
            throw new IllegalArgumentException("Key ID cannot be null");
        }
        if (publicKeyFingerprint == null || publicKeyFingerprint.length != PublicKeyFingerprint.LENGTH) {
            throw new IllegalArgumentException(
                    "A public-key fingerprint is exactly " + PublicKeyFingerprint.LENGTH + " bytes");
        }
        byte[] keyIdBytes = keyId.value().getBytes(StandardCharsets.UTF_8);
        return new ByteWriter()
                .domain(domain)
                .raw(signedBytes)
                .u32(keyIdBytes.length)
                .raw(keyIdBytes)
                .raw(publicKeyFingerprint)
                .toByteArray();
    }
}
