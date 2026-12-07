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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the genesis pair a real database creation publishes.
 *
 * <p>The artifacts are written by the real engine in a child JVM, decoded by the
 * suite's own contract decoder, and the signatures are verified with the JDK.
 * The expectations come from the Storage Format Contract and the Integrity
 * Format and Keys contract, never from the production codec.</p>
 */
class GenesisArtifactsAcceptanceTest {

    private static final int KEY_ID_LENGTH = "fixture-key".getBytes(StandardCharsets.UTF_8).length;

    @TempDir
    static Path workspace;

    @Test
    void theCreatedGenesisCheckpointAndManifestMatchTheVersionOneLayout() throws Exception {
        ModulePathProcess.Result result = create("none", "mode=NONE");

        ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
        CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(
                result.property("checkpoint.checkpoint-0000000000000001.bin.hex")));

        assertEquals(1, manifest.checkpointSequence());
        assertEquals(0, manifest.transactionId());
        assertEquals(112, checkpoint.declaredHeaderLength());
        assertEquals(1, checkpoint.sequence());
        assertEquals(0, checkpoint.transactionId());
        assertEquals(manifest.databaseUuid(), checkpoint.databaseUuid());
        assertEquals(0, checkpoint.integrityMode());
        assertEquals(0, manifest.integrityMode());
        assertEquals(36, checkpoint.contentLength(), "Three zero-entry blocks");
        List<CheckpointView.Block> blocks = checkpoint.blocks();
        assertEquals(3, blocks.size());
        for (int index = 0; index < blocks.size(); index++) {
            assertEquals(index + 1, blocks.get(index).type());
            assertEquals(12, blocks.get(index).length());
        }
        assertArrayEquals(
                LogBytes.sha256(LogBytes.slice(checkpoint.bytes(), 0, 112 + 36)),
                checkpoint.digest(),
                "The trailer SHA-256 covers the header and blocks");
        assertEquals(0, checkpoint.signatureLength());
        assertEquals(0, manifest.signatureLength());
        assertEquals(checkpoint.encodedLength(), manifest.checkpointLength());
        assertArrayEquals(checkpoint.digest(), manifest.checkpointSha256());
        assertEquals(checkpoint.capturedAt(), manifest.checkpointCapturedAt());
        assertArrayEquals(new byte[32], manifest.chainHead(), "NONE stores 32 zero bytes");
        assertEquals(LogBytes.crc32c(manifest.signedPrefix(), 0, 148), manifest.headerCrc());
        assertEquals(30, LogBytes.unhex(result.property("lock.hex")).length, "LOCK is 30 bytes");
        assertLock(result, manifest.databaseUuid());
        assertTrue(manifest.createdAt().isBefore(Instant.now().plusSeconds(60)));
    }

    @Test
    void hashChainModeBindsTheGenesisHash() throws Exception {
        ModulePathProcess.Result result = create("hash", "mode=HASH_CHAIN");
        ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));

        byte[] expected = LogBytes.sha256(
                LogBytes.domain("OZimDB/HashChainGenesis/v1"), LogBytes.uuidBytes(manifest.databaseUuid()));
        assertEquals(1, manifest.integrityMode());
        assertArrayEquals(expected, manifest.chainHead(), "The manifest carries the genesis hash");
        assertEquals(0, manifest.signatureLength());
    }

    @Test
    void signedModeSignsBothGenesisArtifacts() throws Exception {
        Path database = workspace.resolve("signed").resolve("database");
        java.nio.file.Files.createDirectories(database.getParent());
        ModulePathProcess.Result result = CreationFixture.run(
                workspace, database, "mode=SIGNED_HASH_CHAIN", "reopen=true");
        assertEquals("opened", result.property("outcome"));
        assertEquals("opened", result.property("reopen.outcome"),
                "A signed reopen verifies the authoritative pair");
        ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
        CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(
                result.property("checkpoint.checkpoint-0000000000000001.bin.hex")));
        byte[] publicKey = LogBytes.unhex(result.property("signed.publicKey"));
        byte[] fingerprint = checkpointFingerprint(publicKey);

        assertEquals(2, manifest.integrityMode());
        assertEquals(2, checkpoint.integrityMode());
        assertEquals(108 + KEY_ID_LENGTH, checkpoint.signatureLength());
        assertEquals(108 + KEY_ID_LENGTH, manifest.signatureLength());

        byte[] checkpointEnvelope = checkpoint.signature();
        assertEquals(fingerprint(checkpointEnvelope), LogBytes.hex(fingerprint));
        byte[] checkpointPrefix = LogBytes.slice(checkpoint.bytes(), 0, 112 + 36 + 32);
        assertTrue(verify(
                publicKey,
                preimage("OZimDB/CheckpointSignature/v1", checkpointPrefix, fingerprint),
                rawSignature(checkpointEnvelope)), "The genesis checkpoint signature verifies");

        byte[] manifestEnvelope = manifest.signature();
        assertTrue(verify(
                publicKey,
                preimage("OZimDB/ManifestSignature/v1", manifest.signedPrefix(), fingerprint),
                rawSignature(manifestEnvelope)), "The initial manifest signature verifies");
    }

    private ModulePathProcess.Result create(String name, String mode) throws java.io.IOException {
        Path database = workspace.resolve(name).resolve("database");
        java.nio.file.Files.createDirectories(database.getParent());
        ModulePathProcess.Result result = CreationFixture.run(workspace, database, mode);
        assertEquals("opened", result.property("outcome"));
        return result;
    }

    private static void assertLock(ModulePathProcess.Result result, UUID databaseUuid) {
        byte[] lock = LogBytes.unhex(result.property("lock.hex"));
        assertArrayEquals(
                new byte[] {0x4F, 0x5A, 0x49, 0x4D, 0x44, 0x42, 0x0D, 0x0A},
                LogBytes.slice(lock, 0, 8),
                "LOCK carries the format magic");
        assertEquals(1, LogBytes.u8(lock, 8));
        assertEquals(0, LogBytes.u8(lock, 9));
        assertEquals(databaseUuid, new UUID(LogBytes.u64(lock, 10), LogBytes.u64(lock, 18)));
        assertEquals(LogBytes.crc32c(lock, 0, 26), (int) LogBytes.u32(lock, 26));
    }

    private static byte[] checkpointFingerprint(byte[] encodedPublicKey) throws Exception {
        KeyFactory factory = KeyFactory.getInstance("Ed25519");
        PublicKey publicKey = factory.generatePublic(new X509EncodedKeySpec(encodedPublicKey));
        byte[] raw = rawPublicKey(publicKey);
        return LogBytes.sha256(
                LogBytes.domain("OZimDB/PublicKeyFingerprint/v1"), LogBytes.be16(1), raw);
    }

    private static byte[] rawPublicKey(PublicKey publicKey) {
        byte[] encoded = publicKey.getEncoded();
        return LogBytes.slice(encoded, encoded.length - 32, 32);
    }

    private static String fingerprint(byte[] envelope) {
        return LogBytes.hex(LogBytes.slice(envelope, 8 + KEY_ID_LENGTH, 32));
    }

    private static byte[] rawSignature(byte[] envelope) {
        return LogBytes.slice(envelope, 8 + KEY_ID_LENGTH + 32 + 4, 64);
    }

    private static byte[] preimage(String domain, byte[] prefix, byte[] fingerprint) {
        return LogBytes.concat(
                LogBytes.domain(domain),
                prefix,
                LogBytes.be32(KEY_ID_LENGTH),
                "fixture-key".getBytes(StandardCharsets.UTF_8),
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
