package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the three integrity modes, the commit extension layouts, and the
 * cryptographic vectors.
 *
 * <p>Expected values come from the accepted Integrity Format and Keys contract
 * and from the published RFC 8032 vectors. Signatures are additionally verified
 * with the JDK, independently of the production signing code.</p>
 */
class IntegrityExtensionAcceptanceTest {

    private static final UUID DATABASE_UUID = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
    private static final String KEY_ID = "test-key-1";
    private static final String EMPTY_SHA256 =
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    private static final String ED25519_PUBLIC =
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a";
    private static final String ED25519_SIGNATURE =
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b4"
                    + "6bd25bf5f0595bbe24655141438e7a100b";

    @TempDir
    static Path directory;

    private static ModulePathProcess.Result integrity;
    private static ModulePathProcess.Result crypto;

    @BeforeAll
    static void runFixtures() throws Exception {
        integrity = LogFixtureModule.run("integrity", directory.resolve("integrity"));
        crypto = LogFixtureModule.run("crypto", directory.resolve("crypto"));
    }

    @Test
    void noneModeStoresNoIntegrityExtension() {
        SegmentView segment = SegmentView.parse(LogBytes.unhex(integrity.property("none.0.hex")));
        List<SegmentView.Transaction> transactions = segment.transactions();

        assertEquals(1, transactions.size());
        byte[] payload = transactions.get(0).terminal().payload();
        assertEquals(0, LogBytes.u32(payload, 52), "NONE carries a zero integrity_length");
        assertEquals(56 + 0, payload.length, "NONE appends no extension bytes");
    }

    @Test
    void theGenesisHashIsBoundToTheDatabaseUuid() {
        byte[] expected = LogBytes.sha256(
                LogBytes.domain("OZimDB/HashChainGenesis/v1"), LogBytes.uuidBytes(DATABASE_UUID));

        assertEquals(LogBytes.hex(expected), integrity.property("hash.genesis"));
        assertEquals(LogBytes.hex(expected), crypto.property("chain.genesis"));
    }

    @Test
    void aChainedExtensionIsTheSeventyByteChainBlock() {
        SegmentView segment = SegmentView.parse(LogBytes.unhex(integrity.property("hash.0.hex")));
        List<SegmentView.Transaction> transactions = segment.transactions();

        assertEquals(3, transactions.size(), "Two commits and one abort");
        byte[] genesis = LogBytes.unhex(integrity.property("hash.genesis"));
        byte[] extension = extension(transactions.get(0));

        assertEquals(70, extension.length, "The chained-mode extension is exactly 70 bytes");
        assertArrayEquals(new byte[] {0x01, 0x00}, LogBytes.slice(extension, 0, 2),
                "The extension version is exactly 1.0");
        assertEquals(1, LogBytes.u16(extension, 2), "SHA-256 is chain algorithm identifier 1");
        assertEquals(0, LogBytes.u16(extension, 4), "The extension flags are zero");
        assertArrayEquals(genesis, LogBytes.slice(extension, 6, 32),
                "The first commit's previous head is the genesis hash");
    }

    @Test
    void theChainHeadIsTheCanonicalCommittedTransactionPreimage() {
        SegmentView segment = SegmentView.parse(LogBytes.unhex(integrity.property("hash.0.hex")));
        List<SegmentView.Transaction> transactions = segment.transactions();
        byte[] genesis = LogBytes.unhex(integrity.property("hash.genesis"));

        byte[] firstExtension = extension(transactions.get(0));
        byte[] firstHead = LogBytes.slice(firstExtension, 38, 32);
        assertArrayEquals(
                recomputeHead(genesis, transactions.get(0)),
                firstHead,
                "The chain head is SHA-256 over the domain-separated committed transaction preimage");

        byte[] thirdExtension = extension(transactions.get(2));
        assertArrayEquals(firstHead, LogBytes.slice(thirdExtension, 6, 32),
                "The second commit links to the first commit's head");
        assertArrayEquals(
                recomputeHead(firstHead, transactions.get(2)),
                LogBytes.slice(thirdExtension, 38, 32),
                "The second commit's head is computed from the first commit's head");
    }

    @Test
    void anAbortRecordCarriesNoIntegrityFieldsAndNeverAdvancesTheChain() {
        SegmentView segment = SegmentView.parse(LogBytes.unhex(integrity.property("hash.0.hex")));
        SegmentView.Frame abort = segment.framesOfType(6).get(0);

        assertEquals(62, abort.length(), "An ABORT carries only the 42-byte abort payload");
        SegmentView.assertPayloadPrefix(abort.payload());
        assertEquals(1, LogBytes.u8(abort.payload(), 4), "Explicit rollback is reason 1");
        assertEquals(2, abort.transactionId(), "The abort terminates the second reservation");

        List<SegmentView.Transaction> transactions = segment.transactions();
        byte[] firstHead = LogBytes.slice(extension(transactions.get(0)), 38, 32);
        byte[] thirdPrevious = LogBytes.slice(extension(transactions.get(2)), 6, 32);
        assertArrayEquals(firstHead, thirdPrevious,
                "The commit after an abort links to the last committed head, not to the abort");
    }

    @Test
    void aSignedExtensionAppendsTheEnvelopeAfterTheChainBlock() throws Exception {
        byte[] extension = LogBytes.unhex(integrity.property("signed.ext"));
        int keyIdLength = KEY_ID.length();

        assertEquals(178 + keyIdLength, extension.length,
                "The signed-mode extension is exactly 178 + key_id_length bytes");
        assertEquals(1, LogBytes.u8(extension, 70), "The envelope major version is 1");
        assertEquals(0, LogBytes.u8(extension, 71), "The envelope minor version is 0");
        assertEquals(1, LogBytes.u16(extension, 72), "Pure Ed25519 is signature algorithm identifier 1");
        assertEquals(keyIdLength, LogBytes.u32(extension, 74), "The envelope carries the Key ID length");
        assertEquals(KEY_ID, new String(LogBytes.slice(extension, 78, keyIdLength),
                java.nio.charset.StandardCharsets.UTF_8), "The envelope carries the Key ID bytes");
        byte[] fingerprint = LogBytes.slice(extension, 78 + keyIdLength, 32);
        assertEquals(integrity.property("signed.fingerprint"), LogBytes.hex(fingerprint),
                "The envelope carries the raw public-key fingerprint");
        assertEquals(64, LogBytes.u32(extension, 110 + keyIdLength), "The signature is exactly 64 bytes");
        byte[] signature = LogBytes.slice(extension, 114 + keyIdLength, 64);

        byte[] head = LogBytes.slice(extension, 38, 32);
        assertEquals(integrity.property("signed.head"), LogBytes.hex(head));
        byte[] preimage = commitPreimage(1L, head, fingerprint);
        assertTrue(
                verify(LogBytes.unhex(integrity.property("signed.publicKey")), preimage, signature),
                "The commit signature verifies with the JDK against the signing key");
    }

    @Test
    void thePublicKeyFingerprintIsDomainSeparatedAndAlgorithmBound() {
        byte[] rawPublicKey = LogBytes.unhex(ED25519_PUBLIC);
        byte[] expected = LogBytes.sha256(
                LogBytes.domain("OZimDB/PublicKeyFingerprint/v1"),
                LogBytes.be16(1),
                rawPublicKey);

        assertEquals(LogBytes.hex(expected), crypto.property("fingerprint"));
    }

    @Test
    void theCryptographicVectorsMatchThePublishedValues() throws Exception {
        assertEquals(EMPTY_SHA256, crypto.property("sha256.empty"), "SHA-256 of the empty input");
        assertEquals("00".repeat(32), crypto.property("chain.noneHead"), "NONE stores 32 zero bytes");
        assertEquals(ED25519_PUBLIC, crypto.property("ed25519.public"), "RFC 8032 test vector 1 public key");
        assertEquals(ED25519_SIGNATURE, crypto.property("ed25519.signature"), "RFC 8032 test vector 1 signature");
        assertEquals("true", crypto.property("ed25519.verified"));
        assertEquals("false", crypto.property("ed25519.tampered"),
                "A single flipped signature bit must not verify");
        assertTrue(verify(
                LogBytes.unhex(crypto.property("ed25519.publicEncoded")),
                new byte[0],
                LogBytes.unhex(ED25519_SIGNATURE)), "The JDK verifies the same vector independently");
    }

    @Test
    void theCommitPreimageIsCanonicalAndDomainSeparated() {
        byte[] head = LogBytes.unhex(crypto.property("chain.head"));
        byte[] fingerprint = LogBytes.unhex(crypto.property("fingerprint"));

        assertArrayEquals(commitPreimage(1L, head, fingerprint), LogBytes.unhex(crypto.property("preimage.commit")));
        assertEquals("true", crypto.property("preimage.verified"));
    }

    @Test
    void theExtensionAndEnvelopeLayoutsMatchTheirDeclaredLengths() {
        assertEquals("70", crypto.property("extension.chained.length"));
        assertEquals(Integer.toString(178 + KEY_ID.length()), crypto.property("extension.signed.length"));
        assertEquals(Integer.toString(108 + KEY_ID.length()), crypto.property("envelope.length"));
        assertEquals("0", crypto.property("extension.none.length"));
        assertEquals(LogBytes.hex(LogBytes.unhex(crypto.property("chain.genesis"))),
                crypto.property("extension.decoded.previous"));
        assertEquals(crypto.property("chain.head"), crypto.property("extension.decoded.head"));
        assertEquals(KEY_ID, crypto.property("extension.decoded.keyId"));
    }

    @Test
    void malformedExtensionsAndEnvelopesFailClosed() {
        assertEquals("UNSUPPORTED_VERSION", crypto.property("decode.wrongVersion"));
        assertEquals("MALFORMED_ENVELOPE", crypto.property("decode.trailing"));
        assertEquals("MALFORMED_ENVELOPE", crypto.property("decode.wrongLength"));
        assertEquals("MALFORMED_ENVELOPE", crypto.property("decode.noneBytes"));
    }

    private static byte[] extension(SegmentView.Transaction transaction) {
        byte[] payload = transaction.terminal().payload();
        int length = (int) LogBytes.u32(payload, 52);
        return LogBytes.slice(payload, 56, length);
    }

    private static byte[] recomputeHead(byte[] previous, SegmentView.Transaction transaction) {
        byte[] payload = transaction.terminal().payload();
        long epochSeconds = LogBytes.u64(payload, 4);
        long nanoseconds = LogBytes.u32(payload, 12);
        long mutationCount = LogBytes.u32(payload, 16);
        byte[] mutationDigest = LogBytes.slice(payload, 20, 32);
        return LogBytes.sha256(
                LogBytes.domain("OZimDB/ChainHead/v1"),
                LogBytes.uuidBytes(DATABASE_UUID),
                new byte[] {0x01, 0x00},
                LogBytes.be64(transaction.transactionId()),
                LogBytes.be64(epochSeconds),
                LogBytes.be32(nanoseconds),
                LogBytes.be32(mutationCount),
                mutationDigest,
                previous);
    }

    private static byte[] commitPreimage(long transactionId, byte[] head, byte[] fingerprint) {
        byte[] keyId = LogBytes.ascii(KEY_ID);
        return LogBytes.concat(
                LogBytes.domain("OZimDB/CommitSignature/v1"),
                LogBytes.uuidBytes(DATABASE_UUID),
                LogBytes.be64(transactionId),
                head,
                LogBytes.be32(keyId.length),
                keyId,
                fingerprint);
    }

    private static boolean verify(byte[] encodedPublicKey, byte[] message, byte[] signature) throws Exception {
        KeyFactory factory = KeyFactory.getInstance("Ed25519");
        PublicKey publicKey = factory.generatePublic(new X509EncodedKeySpec(encodedPublicKey));
        Signature verifier = Signature.getInstance("Ed25519");
        verifier.initVerify(publicKey);
        verifier.update(message);
        return verifier.verify(signature);
    }
}
