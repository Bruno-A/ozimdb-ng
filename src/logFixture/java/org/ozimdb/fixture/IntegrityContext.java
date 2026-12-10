package org.ozimdb.fixture;

import java.security.PrivateKey;
import java.security.PublicKey;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.internal.crypto.integrity.CommitIntegrityExtension;
import org.ozim.db.internal.crypto.integrity.CommitSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.Ed25519;
import org.ozim.db.internal.crypto.integrity.HashChain;
import org.ozim.db.internal.crypto.integrity.PublicKeyFingerprint;
import org.ozim.db.internal.crypto.integrity.SignatureEnvelope;
import org.ozim.db.internal.storage.log.CommitRequest;
import org.ozim.db.internal.storage.log.LogTransaction;

/**
 * The integrity context of one mutation-log fixture.
 *
 * <p>The context owns the chain head and the signing key of the mode under
 * test, so every commit of the fixture carries the extension its mode
 * requires and the fixture can run the same scenario in all three Integrity
 * Modes. The signing key is the deterministic fixture key, never a generated
 * one, so the retained evidence stays reproducible.</p>
 */
final class IntegrityContext {

    private static final String ED25519_SEED = "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60";
    private static final String ED25519_PUBLIC = "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a";
    private static final KeyId KEY_ID = KeyId.of("test-key-1");

    private final IntegrityMode mode;
    private final PrivateKey privateKey;
    private final PublicKey publicKey;
    private final byte[] fingerprint;
    private byte[] previous;

    private IntegrityContext(IntegrityMode mode) {
        this.mode = mode;
        this.privateKey = Ed25519.privateKeyFromSeed(Segments.unhex(ED25519_SEED));
        this.publicKey = Ed25519.publicKeyFromRaw(Segments.unhex(ED25519_PUBLIC));
        this.fingerprint = PublicKeyFingerprint.of(
                PublicKeyFingerprint.ALGORITHM_ID_ED25519, Ed25519.rawPublicKey(publicKey));
        this.previous = mode == IntegrityMode.NONE
                ? HashChain.noneHead()
                : HashChain.genesis(LogFixture.DATABASE_UUID);
    }

    /**
     * Creates the context of one integrity mode.
     *
     * @param mode the integrity mode under test
     * @return the context
     */
    static IntegrityContext of(IntegrityMode mode) {
        return new IntegrityContext(mode);
    }

    /**
     * Commits a transaction with the extension its mode requires.
     *
     * @param transaction the committed transaction
     * @param epochSeconds the commit timestamp epoch seconds
     */
    void commit(LogTransaction transaction, long epochSeconds) {
        if (mode == IntegrityMode.NONE) {
            previous = HashChain.noneHead();
            transaction.commit(new CommitRequest(epochSeconds, 0, CommitIntegrityExtension.none()));
            return;
        }
        byte[] head = HashChain.advance(
                previous,
                LogFixture.DATABASE_UUID,
                1,
                0,
                transaction.transactionId(),
                epochSeconds,
                0,
                transaction.mutationCount(),
                transaction.mutationDigest());
        byte[] extension = mode == IntegrityMode.HASH_CHAIN
                ? CommitIntegrityExtension.chained(previous, head)
                : signedExtension(head, transaction.transactionId());
        previous = head;
        transaction.commit(new CommitRequest(epochSeconds, 0, extension));
    }

    private byte[] signedExtension(byte[] head, long transactionId) {
        byte[] preimage = CommitSignaturePreimage.build(
                LogFixture.DATABASE_UUID, transactionId, head, KEY_ID, fingerprint);
        return CommitIntegrityExtension.signed(
                previous, head, SignatureEnvelope.of(KEY_ID, fingerprint, Ed25519.sign(privateKey, preimage)));
    }
}
