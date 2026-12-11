package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the three integrity modes, the commit extension layouts, and the
 * cryptographic vectors.
 *
 * <p>Expected values come from the accepted Integrity Format and Keys contract
 * and from the published RFC 8032 vectors. Signatures are additionally verified
 * with the JDK, independently of the production signing code. The fixture takes
 * the Integrity Mode under test, so every mode proves the extension its mode
 * requires and the chain it maintains.</p>
 */
class IntegrityExtensionAcceptanceTest {

    private static final UUID DATABASE_UUID = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
    private static final String EMPTY_SHA256 =
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    private static final String ED25519_PUBLIC =
            "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a";
    private static final String ED25519_SIGNATURE =
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b4"
                    + "6bd25bf5f0595bbe24655141438e7a100b";

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> integrity;
    private static Map<IntegrityMode, SegmentView> segment;
    private static ModulePathProcess.Result crypto;

    @BeforeAll
    static void runFixtures() throws Exception {
        integrity = LogFixtureModes.run("integrity", directory.resolve("integrity"));
        segment = new EnumMap<>(IntegrityMode.class);
        for (Map.Entry<IntegrityMode, ModulePathProcess.Result> entry : integrity.entrySet()) {
            segment.put(entry.getKey(),
                    SegmentView.parse(LogBytes.unhex(entry.getValue().property("mode.0.hex"))));
        }
        crypto = LogFixtureModule.run("crypto", directory.resolve("crypto"));
    }

    @Test
    void everyCommitCarriesExactlyTheExtensionItsModeRequires() {
        LogFixtureModes.each(integrity, (mode, output) -> {
            assertEquals(Integer.toString(LogFixtureModes.expectedExtensionLength(mode)),
                    output.property("mode.extension.length"),
                    "The fixture builds the extension its mode requires in " + mode);
            assertEquals(LogFixtureModes.KEY_ID, output.property("mode.keyId"), "in " + mode);
            List<SegmentView.Transaction> transactions = segment.get(mode).transactions();
            assertEquals(3, transactions.size(), "Two commits and one abort in " + mode);
            for (SegmentView.Transaction transaction : transactions) {
                if (transaction.terminal().isCommit()) {
                    LogFixtureModes.assertModeExtension(mode, transaction);
                }
            }
        });
    }

    @Test
    void noneModeStoresNoIntegrityExtension() {
        IntegrityMode mode = IntegrityMode.NONE;
        ModulePathProcess.Result output = integrity.get(mode);

        assertEquals("0", output.property("mode.extension.length"), "in " + mode);
        SegmentView.Transaction transaction = segment.get(mode).transactions().get(0);
        LogFixtureModes.assertModeExtension(mode, transaction);
        assertEquals("00".repeat(32), output.property("mode.initialHead"),
                "NONE starts from the zero chain head in " + mode);
    }

    @Test
    void theGenesisHashIsBoundToTheDatabaseUuid() {
        byte[] expected = LogBytes.sha256(
                LogBytes.domain("OZimDB/HashChainGenesis/v1"), LogBytes.uuidBytes(DATABASE_UUID));

        assertEquals(LogBytes.hex(expected), crypto.property("chain.genesis"));
        LogFixtureModes.eachChained(integrity, (mode, output) ->
                assertEquals(LogBytes.hex(expected), output.property("mode.initialHead"),
                        "A chained mode starts from the genesis hash in " + mode));
    }

    @Test
    void aChainedExtensionIsTheSeventyByteChainBlock() {
        LogFixtureModes.eachChained(integrity, (mode, output) -> {
            byte[] extension = extension(segment.get(mode).transactions().get(0));
            byte[] chainBlock = LogBytes.slice(extension, 0, LogFixtureModes.CHAINED_EXTENSION_LENGTH);
            byte[] genesis = LogBytes.unhex(output.property("mode.initialHead"));

            if (mode == IntegrityMode.HASH_CHAIN) {
                assertEquals(LogFixtureModes.CHAINED_EXTENSION_LENGTH, extension.length,
                        "The chained-mode extension is exactly 70 bytes in " + mode);
            }
            assertArrayEquals(new byte[] {0x01, 0x00}, LogBytes.slice(chainBlock, 0, 2),
                    "The extension version is exactly 1.0 in " + mode);
            assertEquals(1, LogBytes.u16(chainBlock, 2),
                    "SHA-256 is chain algorithm identifier 1 in " + mode);
            assertEquals(0, LogBytes.u16(chainBlock, 4), "The extension flags are zero in " + mode);
            assertArrayEquals(genesis, LogBytes.slice(chainBlock, 6, 32),
                    "The first commit's previous head is the genesis hash in " + mode);
        });
    }

    @Test
    void theChainHeadIsTheCanonicalCommittedTransactionPreimage() {
        LogFixtureModes.eachChained(integrity, (mode, output) -> {
            List<SegmentView.Transaction> transactions = segment.get(mode).transactions();
            byte[] genesis = LogBytes.unhex(output.property("mode.initialHead"));
            byte[] firstExtension = extension(transactions.get(0));
            byte[] firstHead = LogBytes.slice(firstExtension, 38, 32);

            assertArrayEquals(
                    recomputeHead(genesis, transactions.get(0)),
                    firstHead,
                    "The chain head is SHA-256 over the domain-separated committed transaction preimage in "
                            + mode);

            byte[] thirdExtension = extension(transactions.get(2));
            assertArrayEquals(firstHead, LogBytes.slice(thirdExtension, 6, 32),
                    "The second commit links to the first commit's head in " + mode);
            byte[] thirdHead = LogBytes.slice(thirdExtension, 38, 32);
            assertArrayEquals(
                    recomputeHead(firstHead, transactions.get(2)),
                    thirdHead,
                    "The second commit's head is computed from the first commit's head in " + mode);
            assertEquals(LogBytes.hex(thirdHead), output.property("mode.head"),
                    "The fixture reports the head of the last commit in " + mode);
        });
    }

    @Test
    void anAbortRecordCarriesNoIntegrityFieldsAndNeverAdvancesTheChain() {
        LogFixtureModes.eachChained(integrity, (mode, output) -> {
            SegmentView.Frame abort = segment.get(mode).framesOfType(6).get(0);

            assertEquals(62, abort.length(), "An ABORT carries only the 42-byte abort payload in " + mode);
            SegmentView.assertPayloadPrefix(abort.payload());
            assertEquals(1, LogBytes.u8(abort.payload(), 4),
                    "Explicit rollback is reason 1 in " + mode);
            assertEquals(2, abort.transactionId(),
                    "The abort terminates the second reservation in " + mode);

            List<SegmentView.Transaction> transactions = segment.get(mode).transactions();
            byte[] firstHead = LogBytes.slice(extension(transactions.get(0)), 38, 32);
            byte[] thirdPrevious = LogBytes.slice(extension(transactions.get(2)), 6, 32);
            assertArrayEquals(firstHead, thirdPrevious,
                    "The commit after an abort links to the last committed head, not to the abort, in " + mode);
        });
    }

    @Test
    void aSignedExtensionAppendsTheEnvelopeAfterTheChainBlock() throws Exception {
        IntegrityMode mode = IntegrityMode.SIGNED_HASH_CHAIN;
        ModulePathProcess.Result output = integrity.get(mode);
        byte[] extension = extension(segment.get(mode).transactions().get(0));
        int keyIdLength = LogFixtureModes.KEY_ID_LENGTH;

        assertEquals(LogFixtureModes.SIGNED_EXTENSION_LENGTH + keyIdLength, extension.length,
                "The signed-mode extension is exactly 178 + key_id_length bytes in " + mode);
        assertEquals(1, LogBytes.u8(extension, 70), "The envelope major version is 1 in " + mode);
        assertEquals(0, LogBytes.u8(extension, 71), "The envelope minor version is 0 in " + mode);
        assertEquals(1, LogBytes.u16(extension, 72),
                "Pure Ed25519 is signature algorithm identifier 1 in " + mode);
        assertEquals(keyIdLength, LogBytes.u32(extension, 74),
                "The envelope carries the Key ID length in " + mode);
        assertEquals(LogFixtureModes.KEY_ID, new String(LogBytes.slice(extension, 78, keyIdLength),
                java.nio.charset.StandardCharsets.UTF_8), "The envelope carries the Key ID bytes in " + mode);
        byte[] fingerprint = LogBytes.slice(extension, 78 + keyIdLength, 32);
        assertEquals(64, LogBytes.u32(extension, 110 + keyIdLength),
                "The signature is exactly 64 bytes in " + mode);
        byte[] signature = LogBytes.slice(extension, 114 + keyIdLength, 64);

        byte[] encodedPublicKey = LogBytes.unhex(output.property("mode.publicKey"));
        byte[] rawPublicKey = LogBytes.slice(encodedPublicKey, encodedPublicKey.length - 32, 32);
        assertArrayEquals(
                LogBytes.sha256(
                        LogBytes.domain("OZimDB/PublicKeyFingerprint/v1"),
                        LogBytes.be16(1),
                        rawPublicKey),
                fingerprint,
                "The envelope carries the domain-separated raw-public-key fingerprint in " + mode);

        byte[] head = LogBytes.slice(extension, 38, 32);
        byte[] preimage = commitPreimage(1L, head, fingerprint);
        assertTrue(
                verify(encodedPublicKey, preimage, signature),
                "The commit signature verifies with the JDK against the signing key in " + mode);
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
        assertEquals(Integer.toString(LogFixtureModes.CHAINED_EXTENSION_LENGTH),
                crypto.property("extension.chained.length"));
        assertEquals(Integer.toString(LogFixtureModes.SIGNED_EXTENSION_LENGTH + LogFixtureModes.KEY_ID_LENGTH),
                crypto.property("extension.signed.length"));
        assertEquals(Integer.toString(LogFixtureModes.ENVELOPE_LENGTH + LogFixtureModes.KEY_ID_LENGTH),
                crypto.property("envelope.length"));
        assertEquals("0", crypto.property("extension.none.length"));
        assertEquals(LogBytes.hex(LogBytes.unhex(crypto.property("chain.genesis"))),
                crypto.property("extension.decoded.previous"));
        assertEquals(crypto.property("chain.head"), crypto.property("extension.decoded.head"));
        assertEquals(LogFixtureModes.KEY_ID, crypto.property("extension.decoded.keyId"));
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
        byte[] keyId = LogBytes.ascii(LogFixtureModes.KEY_ID);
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
