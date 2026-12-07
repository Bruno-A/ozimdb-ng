package org.ozim.db.internal.crypto.integrity;

import java.util.UUID;
import org.ozim.db.api.integrity.KeyId;

/**
 * The canonical preimage of a signed commit.
 *
 * <pre>
 * "OZimDB/CommitSignature/v1\0"
 * || database_uuid[16]
 * || transaction_id_u64
 * || chain_head[32]
 * || key_id_length_u32
 * || key_id
 * || public_key_fingerprint[32]
 * </pre>
 */
public final class CommitSignaturePreimage {

    private static final String DOMAIN = "OZimDB/CommitSignature/v1";

    private CommitSignaturePreimage() {
    }

    /**
     * Builds the exact signed byte range of one commit.
     *
     * @param databaseUuid the database identity
     * @param transactionId the committed transaction identity
     * @param chainHead the chain head the commit produces
     * @param keyId the external signing-key identity
     * @param publicKeyFingerprint the 32-byte raw fingerprint of the signing key
     * @return the preimage bytes
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     */
    public static byte[] build(
            UUID databaseUuid, long transactionId, byte[] chainHead, KeyId keyId, byte[] publicKeyFingerprint) {
        if (databaseUuid == null) {
            throw new IllegalArgumentException("Database UUID cannot be null");
        }
        if (transactionId <= 0) {
            throw new IllegalArgumentException("A committed transaction identity is positive");
        }
        if (chainHead == null || chainHead.length != HashChain.HEAD_LENGTH) {
            throw new IllegalArgumentException("A chain head is exactly " + HashChain.HEAD_LENGTH + " bytes");
        }
        if (keyId == null) {
            throw new IllegalArgumentException("Key ID cannot be null");
        }
        if (publicKeyFingerprint == null || publicKeyFingerprint.length != PublicKeyFingerprint.LENGTH) {
            throw new IllegalArgumentException(
                    "A public-key fingerprint is exactly " + PublicKeyFingerprint.LENGTH + " bytes");
        }
        byte[] keyIdBytes = keyId.value().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        return new ByteWriter()
                .domain(DOMAIN)
                .uuid(databaseUuid)
                .u64(transactionId)
                .raw(chainHead)
                .u32(keyIdBytes.length)
                .raw(keyIdBytes)
                .raw(publicKeyFingerprint)
                .toByteArray();
    }
}
