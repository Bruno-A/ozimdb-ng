package org.ozimdb.fixture;

import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.internal.crypto.integrity.CommitIntegrityExtension;
import org.ozim.db.internal.crypto.integrity.CommitSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.HashChain;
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

    private final IntegrityMode mode;
    private final FixtureKey key;
    private final byte[] initial;
    private byte[] previous;

    private IntegrityContext(IntegrityMode mode) {
        this.mode = mode;
        this.key = FixtureKey.of();
        this.initial = mode == IntegrityMode.NONE
                ? HashChain.noneHead()
                : HashChain.genesis(LogFixture.DATABASE_UUID);
        this.previous = initial.clone();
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
     * Returns the exact commit-extension length the mode requires.
     *
     * @return the extension length in bytes
     */
    int extensionLength() {
        return switch (mode) {
            case NONE -> CommitIntegrityExtension.none().length;
            case HASH_CHAIN -> CommitIntegrityExtension.CHAINED_LENGTH;
            case SIGNED_HASH_CHAIN -> CommitIntegrityExtension.signedLength(key.keyIdLength());
        };
    }

    /**
     * Returns the chain head the mode starts from.
     *
     * @return a copy of the initial head
     */
    byte[] initialHead() {
        return initial.clone();
    }

    /**
     * Returns the current chain head.
     *
     * @return a copy of the head
     */
    byte[] head() {
        return previous.clone();
    }

    /**
     * Returns the X.509 encoded public key of the fixture key.
     *
     * @return the encoded public key
     */
    byte[] publicKeyEncoded() {
        return key.publicKeyEncoded();
    }

    /**
     * Returns the domain-separated public-key fingerprint.
     *
     * @return a copy of the fingerprint
     */
    byte[] fingerprint() {
        return key.fingerprint();
    }

    /**
     * Returns the Key ID of the fixture key.
     *
     * @return the Key ID value
     */
    String keyId() {
        return key.keyId().value();
    }

    /**
     * Returns the UTF-8 byte length of the Key ID.
     *
     * @return the Key ID length in bytes
     */
    int keyIdLength() {
        return key.keyIdLength();
    }

    /**
     * Commits a transaction with the extension its mode requires.
     *
     * @param transaction the committed transaction
     * @param epochSeconds the commit timestamp epoch seconds
     */
    void commit(LogTransaction transaction, long epochSeconds) {
        commit(transaction, epochSeconds, 0);
    }

    /**
     * Commits a transaction with the extension its mode requires.
     *
     * @param transaction the committed transaction
     * @param epochSeconds the commit timestamp epoch seconds
     * @param nanoseconds the commit timestamp nanoseconds
     */
    void commit(LogTransaction transaction, long epochSeconds, int nanoseconds) {
        if (mode == IntegrityMode.NONE) {
            previous = HashChain.noneHead();
            transaction.commit(new CommitRequest(epochSeconds, nanoseconds, CommitIntegrityExtension.none()));
            return;
        }
        byte[] head = HashChain.advance(
                previous,
                LogFixture.DATABASE_UUID,
                1,
                0,
                transaction.transactionId(),
                epochSeconds,
                nanoseconds,
                transaction.mutationCount(),
                transaction.mutationDigest());
        byte[] extension = mode == IntegrityMode.HASH_CHAIN
                ? CommitIntegrityExtension.chained(previous, head)
                : signedExtension(head, transaction.transactionId());
        previous = head;
        transaction.commit(new CommitRequest(epochSeconds, nanoseconds, extension));
    }

    private byte[] signedExtension(byte[] head, long transactionId) {
        byte[] preimage = CommitSignaturePreimage.build(
                LogFixture.DATABASE_UUID, transactionId, head, key.keyId(), key.fingerprint());
        return CommitIntegrityExtension.signed(
                previous,
                head,
                SignatureEnvelope.of(key.keyId(), key.fingerprint(), key.sign(preimage)));
    }
}
