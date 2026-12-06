package org.ozimdb.fixture;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.PrivateKey;
import java.security.PublicKey;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.internal.crypto.integrity.CommitIntegrityExtension;
import org.ozim.db.internal.crypto.integrity.CommitSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.CryptoException;
import org.ozim.db.internal.crypto.integrity.Ed25519;
import org.ozim.db.internal.crypto.integrity.HashChain;
import org.ozim.db.internal.crypto.integrity.PublicKeyFingerprint;
import org.ozim.db.internal.crypto.integrity.Sha256;
import org.ozim.db.internal.crypto.integrity.SignatureEnvelope;
import org.ozim.db.internal.storage.seam.NioDurableStorage;
import org.ozim.db.internal.storage.log.AbortReason;
import org.ozim.db.internal.storage.log.CommitRequest;
import org.ozim.db.internal.storage.log.LogTransaction;
import org.ozim.db.internal.storage.log.MutationLog;

/**
 * The commit integrity and cryptographic vector scenarios.
 *
 * <p>Every expected value the acceptance tests assert comes from the accepted
 * contract or a published vector, never from a second implementation of the
 * same computation.</p>
 */
final class IntegrityScenarios {

    private static final String ED25519_SEED = "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60";
    private static final String ED25519_PUBLIC = "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a";
    private static final KeyId KEY_ID = KeyId.of("test-key-1");

    private IntegrityScenarios() {
    }

    static void integrity(Path directory) throws IOException {
        Path none = directory.resolve("none");
        try (MutationLog log = LogFixture.open(none, IntegrityMode.NONE, new NioDurableStorage(), 4096)) {
            LogTransaction transaction = log.begin();
            transaction.append(LogFixture.put(1, (byte) 0x01));
            transaction.commit(new CommitRequest(1_700_000_001L, 0, new byte[0]));
        }
        LogFixture.printSegments("none", none);

        Path hash = directory.resolve("hash");
        byte[] genesis = HashChain.genesis(LogFixture.DATABASE_UUID);
        LogFixture.print("hash.genesis", Segments.hex(genesis));
        byte[] previous = genesis;
        try (MutationLog log = LogFixture.open(hash, IntegrityMode.HASH_CHAIN, new NioDurableStorage(), 4096)) {
            previous = chainedCommit(log, previous, 1L, 101);
            LogTransaction aborted = log.begin();
            aborted.append(LogFixture.put(2, (byte) 0x02));
            aborted.abort(AbortReason.EXPLICIT_ROLLBACK);
            previous = chainedCommit(log, previous, 2L, 102);
        }
        LogFixture.printSegments("hash", hash);

        Path signed = directory.resolve("signed");
        PrivateKey privateKey = Ed25519.privateKeyFromSeed(Segments.unhex(ED25519_SEED));
        PublicKey publicKey = Ed25519.publicKeyFromRaw(Segments.unhex(ED25519_PUBLIC));
        LogFixture.print("signed.publicKey", Segments.hex(publicKey.getEncoded()));
        byte[] fingerprint = PublicKeyFingerprint.of(1, Ed25519.rawPublicKey(publicKey));
        LogFixture.print("signed.fingerprint", Segments.hex(fingerprint));
        byte[] signedPrevious = HashChain.genesis(LogFixture.DATABASE_UUID);
        try (MutationLog log = LogFixture.open(signed, IntegrityMode.SIGNED_HASH_CHAIN, new NioDurableStorage(), 4096)) {
            signedCommit(log, signedPrevious, 1L, 201, privateKey, publicKey, fingerprint);
        }
        LogFixture.printSegments("signed", signed);
    }

    static void crypto(Path directory) {
        LogFixture.print("sha256.empty", Segments.hex(Sha256.digest()));
        byte[] sample = Sha256.digest("ozimdb".getBytes(StandardCharsets.US_ASCII));
        LogFixture.print("sha256.sample", Segments.hex(sample));

        byte[] genesis = HashChain.genesis(LogFixture.DATABASE_UUID);
        LogFixture.print("chain.genesis", Segments.hex(genesis));
        byte[] head = HashChain.advance(
                genesis, LogFixture.DATABASE_UUID, 1, 0, 1L, 1_700_000_000L, 123_456_789, 3, sample);
        LogFixture.print("chain.head", Segments.hex(head));
        LogFixture.print("chain.noneHead", Segments.hex(HashChain.noneHead()));

        PrivateKey privateKey = Ed25519.privateKeyFromSeed(Segments.unhex(ED25519_SEED));
        PublicKey publicKey = Ed25519.publicKeyFromRaw(Segments.unhex(ED25519_PUBLIC));
        LogFixture.print("ed25519.public", Segments.hex(Ed25519.rawPublicKey(publicKey)));
        LogFixture.print("ed25519.publicEncoded", Segments.hex(publicKey.getEncoded()));
        byte[] signature = Ed25519.sign(privateKey, new byte[0]);
        LogFixture.print("ed25519.signature", Segments.hex(signature));
        LogFixture.print("ed25519.verified", Ed25519.verify(publicKey, new byte[0], signature));
        byte[] tampered = signature.clone();
        tampered[0] ^= 0x01;
        LogFixture.print("ed25519.tampered", Ed25519.verify(publicKey, new byte[0], tampered));

        byte[] fingerprint = PublicKeyFingerprint.of(1, Ed25519.rawPublicKey(publicKey));
        LogFixture.print("fingerprint", Segments.hex(fingerprint));

        SignatureEnvelope envelope = SignatureEnvelope.of(KEY_ID, fingerprint, signature);
        LogFixture.print("envelope.length", envelope.encodedLength());
        LogFixture.print("envelope.hex", Segments.hex(envelope.encode()));

        LogFixture.print("extension.none.length", CommitIntegrityExtension.none().length);
        byte[] chained = CommitIntegrityExtension.chained(genesis, head);
        LogFixture.print("extension.chained.length", chained.length);
        LogFixture.print("extension.chained.hex", Segments.hex(chained));
        byte[] signed = CommitIntegrityExtension.signed(genesis, head, envelope);
        LogFixture.print("extension.signed.length", signed.length);
        LogFixture.print("extension.signed.hex", Segments.hex(signed));

        CommitIntegrityExtension.Decoded decoded =
                CommitIntegrityExtension.decode(IntegrityMode.SIGNED_HASH_CHAIN, signed);
        LogFixture.print("extension.decoded.previous", Segments.hex(decoded.previousChainHead()));
        LogFixture.print("extension.decoded.head", Segments.hex(decoded.chainHead()));
        LogFixture.print("extension.decoded.keyId", decoded.envelope().keyId());

        byte[] preimage = CommitSignaturePreimage.build(
                LogFixture.DATABASE_UUID, 1L, head, KEY_ID, fingerprint);
        LogFixture.print("preimage.commit", Segments.hex(preimage));
        byte[] commitSignature = Ed25519.sign(privateKey, preimage);
        LogFixture.print("preimage.signature", Segments.hex(commitSignature));
        LogFixture.print("preimage.verified", Ed25519.verify(publicKey, preimage, commitSignature));

        byte[] wrongVersion = chained.clone();
        wrongVersion[0] = 0x02;
        report("decode.wrongVersion", () -> CommitIntegrityExtension.decode(IntegrityMode.HASH_CHAIN, wrongVersion));
        byte[] trailing = Segments.concat(chained, new byte[] {0x00});
        report("decode.trailing", () -> CommitIntegrityExtension.decode(IntegrityMode.HASH_CHAIN, trailing));
        report("decode.wrongLength", () -> CommitIntegrityExtension.decode(
                IntegrityMode.HASH_CHAIN, Segments.slice(chained, 0, 69)));
        report("decode.noneBytes", () -> CommitIntegrityExtension.decode(IntegrityMode.NONE, chained));
    }

    private static byte[] chainedCommit(MutationLog log, byte[] previous, long nanos, int epochOffset)
            throws IOException {
        LogTransaction transaction = log.begin();
        transaction.append(LogFixture.put(1, (byte) 0x01));
        byte[] digest = transaction.mutationDigest();
        byte[] head = HashChain.advance(
                previous,
                LogFixture.DATABASE_UUID,
                1,
                0,
                transaction.transactionId(),
                1_700_000_000L + epochOffset,
                (int) nanos,
                transaction.mutationCount(),
                digest);
        byte[] extension = CommitIntegrityExtension.chained(previous, head);
        LogFixture.print("hash.ext." + transaction.transactionId(), Segments.hex(extension));
        transaction.commit(new CommitRequest(1_700_000_000L + epochOffset, (int) nanos, extension));
        return head;
    }

    private static void signedCommit(
            MutationLog log,
            byte[] previous,
            long nanos,
            int epochOffset,
            PrivateKey privateKey,
            PublicKey publicKey,
            byte[] fingerprint) {
        LogTransaction transaction = log.begin();
        transaction.append(LogFixture.put(1, (byte) 0x01));
        byte[] digest = transaction.mutationDigest();
        byte[] head = HashChain.advance(
                previous,
                LogFixture.DATABASE_UUID,
                1,
                0,
                transaction.transactionId(),
                1_700_000_000L + epochOffset,
                (int) nanos,
                transaction.mutationCount(),
                digest);
        byte[] preimage = CommitSignaturePreimage.build(
                LogFixture.DATABASE_UUID, transaction.transactionId(), head, KEY_ID, fingerprint);
        byte[] signature = Ed25519.sign(privateKey, preimage);
        SignatureEnvelope envelope = SignatureEnvelope.of(KEY_ID, fingerprint, signature);
        byte[] extension = CommitIntegrityExtension.signed(previous, head, envelope);
        LogFixture.print("signed.ext", Segments.hex(extension));
        LogFixture.print("signed.head", Segments.hex(head));
        LogFixture.print("signed.verified", Ed25519.verify(publicKey, preimage, signature));
        transaction.commit(new CommitRequest(1_700_000_000L + epochOffset, (int) nanos, extension));
    }

    private static void report(String key, Runnable action) {
        try {
            action.run();
            LogFixture.print(key, "ok");
        } catch (CryptoException exception) {
            LogFixture.print(key, exception.failure());
        }
    }
}
