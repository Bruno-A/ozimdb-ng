package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the genesis checkpoint and initial Manifest envelopes.
 *
 * <p>Every expected value is recomputed from the Storage Format Contract or
 * verified with the JDK; the suite never reuses the production codec. The
 * fixture builds the pair from the production storage codecs and prints the raw
 * bytes.</p>
 */
class GenesisEnvelopeAcceptanceTest {

    private static final UUID DATABASE_UUID = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
    private static final Instant CAPTURED_AT = Instant.ofEpochSecond(1_700_000_000L, 123_456_789L);
    private static final Instant CREATED_AT = Instant.ofEpochSecond(1_699_999_999L, 987_654_321L);
    private static final int CHECKPOINT_CONTENT_LENGTH = 3 * 12;
    private static final int KEY_ID_LENGTH = "test-key-1".getBytes(StandardCharsets.UTF_8).length;

    @TempDir
    static Path directory;

    private static ModulePathProcess.Result result;
    private static CheckpointView noneCheckpoint;
    private static ManifestView noneManifest;
    private static CheckpointView hashCheckpoint;
    private static ManifestView hashManifest;
    private static CheckpointView signedCheckpoint;
    private static ManifestView signedManifest;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModule.run("genesis-envelopes", directory);
        noneCheckpoint = CheckpointView.parse(LogBytes.unhex(result.property("none.checkpoint.hex")));
        noneManifest = ManifestView.parse(LogBytes.unhex(result.property("none.manifest.hex")));
        hashCheckpoint = CheckpointView.parse(LogBytes.unhex(result.property("hash.checkpoint.hex")));
        hashManifest = ManifestView.parse(LogBytes.unhex(result.property("hash.manifest.hex")));
        signedCheckpoint = CheckpointView.parse(LogBytes.unhex(result.property("signed.checkpoint.hex")));
        signedManifest = ManifestView.parse(LogBytes.unhex(result.property("signed.manifest.hex")));
    }

    @Test
    void theGenesisCheckpointHeaderIsTheFixed112ByteLayout() {
        CheckpointView checkpoint = noneCheckpoint;

        assertEquals(112, CheckpointView.HEADER_LENGTH, "magic[8] major minor flags header_length");
        assertEquals(112, checkpoint.declaredHeaderLength(), "header_length is 112");
        assertEquals(1, checkpoint.major(), "format major");
        assertEquals(0, checkpoint.minor(), "format minor");
        assertEquals(0, checkpoint.flags(), "version-1 flags are zero");
        assertEquals(DATABASE_UUID, checkpoint.databaseUuid(), "The database UUID is the artifact identity");
        assertEquals(1, checkpoint.sequence(), "Checkpoint sequences start at 1");
        assertEquals(0, checkpoint.transactionId(), "Genesis is transaction 0");
        assertEquals(CAPTURED_AT, checkpoint.capturedAt(), "The capture instant is frozen in the header");
        assertEquals(0, checkpoint.integrityMode(), "NONE is mode 0");
        assertArrayEquals(new byte[3], checkpoint.reserved(), "reserved[3] is zero");
        assertEquals(0, checkpoint.schemaCount(), "schema_count");
        assertEquals(0, checkpoint.indexCount(), "index_count");
        assertEquals(0, checkpoint.objectCount(), "object_count");
        assertEquals(0, checkpoint.oidHighWater(), "oid_high_water is zero at genesis");
        assertEquals(0, checkpoint.indexHighWater(), "index_high_water is zero at genesis");
        assertEquals(0, checkpoint.transactionHighWater(), "transaction_high_water is zero at genesis");
        assertEquals(LogBytes.crc32c(checkpoint.header(), 0, 108), checkpoint.headerCrc(),
                "The header CRC covers every preceding header byte");
    }

    @Test
    void theGenesisCheckpointCarriesOneEmptyBlockPerType() {
        CheckpointView checkpoint = noneCheckpoint;

        assertEquals(CHECKPOINT_CONTENT_LENGTH, checkpoint.contentLength(),
                "Three 12-byte blocks with no payload");
        List<CheckpointView.Block> blocks = checkpoint.blocks();
        assertEquals(3, blocks.size(), "One schema, one index-definition, one object block");
        for (int index = 0; index < blocks.size(); index++) {
            CheckpointView.Block block = blocks.get(index);
            assertEquals(index + 1, block.type(), "Block types are 1=schema, 2=index definition, 3=object");
            assertEquals(0, block.flags(), "Version-1 block flags are zero");
            assertEquals(12, block.length(), "An empty block is the 12-byte minimum block");
            assertEquals(0, block.payload().length, "A zero-entry block carries no payload");
            assertEquals(LogBytes.crc32c(block.raw(), 0, 8), (int) LogBytes.u32(block.raw(), 8),
                    "The block CRC covers type through payload");
        }
    }

    @Test
    void theGenesisCheckpointTrailerIsTheDigestOverEveryPrecedingByte() {
        CheckpointView checkpoint = noneCheckpoint;
        int prefixLength = CheckpointView.HEADER_LENGTH + CHECKPOINT_CONTENT_LENGTH;

        assertArrayEquals(
                LogBytes.sha256(LogBytes.slice(checkpoint.bytes(), 0, prefixLength)),
                checkpoint.digest(),
                "SHA-256 covers the header and the ordered blocks");
        assertEquals(0, checkpoint.signatureLength(), "NONE mode carries no checkpoint signature");
        assertEquals(prefixLength + 32 + 4, checkpoint.encodedLength(),
                "The trailer is sha256[32] plus signature_length u32");
    }

    @Test
    void theInitialManifestIsTheFixed152ByteLayout() {
        ManifestView manifest = noneManifest;

        assertEquals(152, ManifestView.HEADER_LENGTH,
                "magic[8] major minor flags header_length uuid mode reserved[3] timestamps and binding");
        assertEquals(152, manifest.declaredHeaderLength(), "header_length is 152");
        assertEquals(1, manifest.major(), "format major");
        assertEquals(0, manifest.minor(), "format minor");
        assertEquals(0, manifest.flags(), "version-1 flags are zero");
        assertEquals(DATABASE_UUID, manifest.databaseUuid(), "The manifest carries the database UUID");
        assertEquals(0, manifest.integrityMode(), "NONE is mode 0");
        assertArrayEquals(new byte[3], manifest.reserved(), "reserved[3] is zero");
        assertEquals(CREATED_AT, manifest.createdAt(), "The creation instant is recorded");
        assertEquals(1, manifest.checkpointSequence(), "The initial manifest references generation 1");
        assertEquals(0, manifest.transactionId(), "The initial manifest is at transaction 0");
        assertEquals(CAPTURED_AT, manifest.checkpointCapturedAt(),
                "The checkpoint timestamp is copied exactly");
        assertEquals(LogBytes.crc32c(manifest.signedPrefix(), 0, ManifestView.SIGNED_PREFIX_LENGTH),
                manifest.headerCrc(), "The header CRC covers the fixed fields through chain_head");
        assertEquals(0, manifest.signatureLength(), "NONE mode carries no manifest signature");
        assertEquals(156, manifest.encodedLength(), "A 152-byte layout plus signature_length u32");
    }

    @Test
    void theManifestBindsItsCheckpointBySequenceLengthDigestAndTransaction() {
        ManifestView manifest = noneManifest;

        assertEquals(noneCheckpoint.encodedLength(), manifest.checkpointLength(),
                "checkpoint_length is the complete checkpoint file length");
        assertArrayEquals(noneCheckpoint.digest(), manifest.checkpointSha256(),
                "checkpoint_sha256 is the checkpoint trailer digest");
        assertEquals(noneCheckpoint.sequence(), manifest.checkpointSequence());
        assertEquals(noneCheckpoint.transactionId(), manifest.transactionId());
        assertEquals(noneCheckpoint.capturedAt(), manifest.checkpointCapturedAt());
        assertEquals("bound", result.property("decode.manifest.binds"), "The pair binds exactly");
        assertEquals("BINDING_MISMATCH", result.property("decode.manifest.bindingMismatch"),
                "A different checkpoint generation does not bind");
    }

    @Test
    void noneModeStoresTheAllZeroChainHead() {
        assertArrayEquals(new byte[32], noneManifest.chainHead(), "NONE stores 32 zero bytes");
    }

    @Test
    void hashChainModeUsesTheDatabaseBoundGenesisHash() {
        byte[] expected = LogBytes.sha256(
                LogBytes.domain("OZimDB/HashChainGenesis/v1"), LogBytes.uuidBytes(DATABASE_UUID));

        assertEquals(1, hashCheckpoint.integrityMode(), "HASH_CHAIN is mode 1");
        assertEquals(1, hashManifest.integrityMode(), "HASH_CHAIN is mode 1");
        assertEquals(0, hashCheckpoint.signatureLength(), "HASH_CHAIN carries no checkpoint signature");
        assertEquals(0, hashManifest.signatureLength(), "HASH_CHAIN carries no manifest signature");
        assertArrayEquals(expected, hashManifest.chainHead(), "The manifest carries the genesis hash");
        assertEquals(LogBytes.hex(expected), result.property("hash.chainHead"),
                "The fixture reports the same contract value");
    }

    @Test
    void signedModeSignsTheGenesisCheckpointAndInitialManifest() throws Exception {
        byte[] checkpointEnvelope = signedCheckpoint.signature();
        byte[] manifestEnvelope = signedManifest.signature();

        assertEquals(2, signedCheckpoint.integrityMode(), "SIGNED_HASH_CHAIN is mode 2");
        assertEquals(2, signedManifest.integrityMode(), "SIGNED_HASH_CHAIN is mode 2");
        assertEquals(108 + KEY_ID_LENGTH, checkpointEnvelope.length, "The envelope is 108 + key_id_length");
        assertEquals(108 + KEY_ID_LENGTH, manifestEnvelope.length, "The envelope is 108 + key_id_length");

        byte[] fingerprint = LogBytes.unhex(result.property("signed.fingerprint"));
        assertEnvelope(checkpointEnvelope, fingerprint);
        assertEnvelope(manifestEnvelope, fingerprint);

        byte[] checkpointPrefix = LogBytes.slice(
                signedCheckpoint.bytes(), 0, CheckpointView.HEADER_LENGTH + CHECKPOINT_CONTENT_LENGTH + 32);
        byte[] checkpointPreimage = signaturePreimage(
                "OZimDB/CheckpointSignature/v1", checkpointPrefix, fingerprint);
        assertTrue(verify(
                        LogBytes.unhex(result.property("signed.publicKey")),
                        checkpointPreimage,
                        rawSignature(checkpointEnvelope)),
                "The genesis checkpoint signature verifies with the JDK");

        byte[] manifestPreimage = signaturePreimage(
                "OZimDB/ManifestSignature/v1", signedManifest.signedPrefix(), fingerprint);
        assertTrue(verify(
                        LogBytes.unhex(result.property("signed.publicKey")),
                        manifestPreimage,
                        rawSignature(manifestEnvelope)),
                "The initial manifest signature verifies with the JDK");

        assertArrayEquals(
                LogBytes.sha256(
                        LogBytes.domain("OZimDB/PublicKeyFingerprint/v1"),
                        LogBytes.be16(1),
                        LogBytes.unhex(result.property("signed.publicKeyRaw"))),
                fingerprint,
                "The fixture fingerprint is the domain-separated public-key digest");
    }

    @Test
    void malformedEnvelopesAndBindingsFailClosed() {
        assertEquals("ok", result.property("decode.checkpoint.roundTrip"));
        assertEquals("ok", result.property("decode.manifest.roundTrip"));
        assertEquals("INVALID_FIELD", result.property("decode.checkpoint.truncated"));
        assertEquals("UNSUPPORTED_VERSION", result.property("decode.checkpoint.version"));
        assertEquals("CRC_MISMATCH", result.property("decode.checkpoint.headerCrc"));
        assertEquals("CRC_MISMATCH", result.property("decode.checkpoint.content"));
        assertEquals("DIGEST_MISMATCH", result.property("decode.checkpoint.digest"));
        assertEquals("HIGH_WATER_MISMATCH", result.property("decode.checkpoint.highWater"));
        assertEquals("INVALID_FIELD", result.property("decode.checkpoint.trailing"));
        assertEquals("INVALID_FIELD", result.property("decode.checkpoint.signatureLength"));
        assertEquals("UNSUPPORTED_VERSION", result.property("decode.manifest.version"));
        assertEquals("CRC_MISMATCH", result.property("decode.manifest.headerCrc"));
        assertEquals("INVALID_FIELD", result.property("encode.checkpoint.signedUnsigned"),
                "Signed mode requires a checkpoint signature");
        assertEquals("INVALID_FIELD", result.property("encode.manifest.signedUnsigned"),
                "Signed mode requires a manifest signature");
        assertEquals("INVALID_FIELD", result.property("encode.manifest.noneChainHead"),
                "NONE stores the all-zero chain head");
    }

    private static void assertEnvelope(byte[] envelope, byte[] fingerprint) {
        assertEquals(1, LogBytes.u8(envelope, 0), "envelope_major");
        assertEquals(0, LogBytes.u8(envelope, 1), "envelope_minor");
        assertEquals(1, LogBytes.u16(envelope, 2), "Ed25519 algorithm ID");
        assertEquals(KEY_ID_LENGTH, LogBytes.u32(envelope, 4), "key_id_length");
        assertEquals("test-key-1",
                new String(LogBytes.slice(envelope, 8, KEY_ID_LENGTH), StandardCharsets.UTF_8));
        assertArrayEquals(fingerprint, LogBytes.slice(envelope, 8 + KEY_ID_LENGTH, 32),
                "public_key_fingerprint");
        assertEquals(64, LogBytes.u32(envelope, 8 + KEY_ID_LENGTH + 32), "signature_length is 64");
    }

    private static byte[] rawSignature(byte[] envelope) {
        return LogBytes.slice(envelope, 8 + KEY_ID_LENGTH + 32 + 4, 64);
    }

    private static byte[] signaturePreimage(String domain, byte[] prefix, byte[] fingerprint) {
        return LogBytes.concat(
                LogBytes.domain(domain),
                prefix,
                LogBytes.be32(KEY_ID_LENGTH),
                "test-key-1".getBytes(StandardCharsets.UTF_8),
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
