package org.ozimdb.fixture;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.internal.crypto.integrity.CommitIntegrityExtension;
import org.ozim.db.internal.crypto.integrity.CommitSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.CryptoException;
import org.ozim.db.internal.crypto.integrity.HashChain;
import org.ozim.db.internal.crypto.integrity.Sha256;
import org.ozim.db.internal.crypto.integrity.SignatureEnvelope;
import org.ozim.db.internal.storage.seam.NioDurableStorage;
import org.ozim.db.internal.storage.log.AbortReason;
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

    private IntegrityScenarios() {
    }

    static void integrity(Path directory, IntegrityMode mode) throws IOException {
        IntegrityContext context = IntegrityContext.of(mode);
        try (MutationLog log = LogFixture.open(directory, mode, new NioDurableStorage(), 4096)) {
            LogTransaction first = log.begin();
            first.append(LogFixture.put(1, (byte) 0x01));
            context.commit(first, 1_700_000_001L, 101);

            LogTransaction aborted = log.begin();
            aborted.append(LogFixture.put(2, (byte) 0x02));
            aborted.abort(AbortReason.EXPLICIT_ROLLBACK);

            LogTransaction third = log.begin();
            third.append(LogFixture.put(1, (byte) 0x03));
            context.commit(third, 1_700_000_003L, 103);
        }
        LogFixture.printSegments("mode", directory);
        LogFixture.print("mode.initialHead", Segments.hex(context.initialHead()));
        LogFixture.print("mode.head", Segments.hex(context.head()));
        LogFixture.print("mode.publicKey", Segments.hex(context.publicKeyEncoded()));
        LogFixture.print("mode.fingerprint", Segments.hex(context.fingerprint()));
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

        FixtureKey key = FixtureKey.of();
        LogFixture.print("ed25519.public", Segments.hex(key.rawPublicKey()));
        LogFixture.print("ed25519.publicEncoded", Segments.hex(key.publicKeyEncoded()));
        byte[] signature = key.sign(new byte[0]);
        LogFixture.print("ed25519.signature", Segments.hex(signature));
        LogFixture.print("ed25519.verified", key.verify(new byte[0], signature));
        byte[] tampered = signature.clone();
        tampered[0] ^= 0x01;
        LogFixture.print("ed25519.tampered", key.verify(new byte[0], tampered));

        byte[] fingerprint = key.fingerprint();
        LogFixture.print("fingerprint", Segments.hex(fingerprint));

        SignatureEnvelope envelope = SignatureEnvelope.of(key.keyId(), fingerprint, signature);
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
                LogFixture.DATABASE_UUID, 1L, head, key.keyId(), fingerprint);
        LogFixture.print("preimage.commit", Segments.hex(preimage));
        byte[] commitSignature = key.sign(preimage);
        LogFixture.print("preimage.signature", Segments.hex(commitSignature));
        LogFixture.print("preimage.verified", key.verify(preimage, commitSignature));

        byte[] wrongVersion = chained.clone();
        wrongVersion[0] = 0x02;
        report("decode.wrongVersion", () -> CommitIntegrityExtension.decode(IntegrityMode.HASH_CHAIN, wrongVersion));
        byte[] trailing = Segments.concat(chained, new byte[] {0x00});
        report("decode.trailing", () -> CommitIntegrityExtension.decode(IntegrityMode.HASH_CHAIN, trailing));
        report("decode.wrongLength", () -> CommitIntegrityExtension.decode(
                IntegrityMode.HASH_CHAIN, Segments.slice(chained, 0, 69)));
        report("decode.noneBytes", () -> CommitIntegrityExtension.decode(IntegrityMode.NONE, chained));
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
