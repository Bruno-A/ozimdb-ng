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
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/** Independently verifies signed non-genesis checkpoint and Manifest anchors. */
class CheckpointSignatureAcceptanceTest {

    private static final byte[] KEY_ID = "fixture-key".getBytes(StandardCharsets.UTF_8);

    @TempDir
    static Path workspace;

    @Test
    void signedModeAuthenticatesTheNonGenesisPairWithOneFrozenSignerIdentity() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace,
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=capture");

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());
            CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(result.property("checkpoint.2.hex")));
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
            assertEquals(expectedModeId(mode), checkpoint.integrityMode());
            assertEquals(expectedModeId(mode), manifest.integrityMode());
            assertEquals(2, checkpoint.sequence());
            assertEquals(2, manifest.checkpointSequence());
        });

        IntegrityModes.eachSigned(results, (mode, result) -> {
            CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(result.property("checkpoint.2.hex")));
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
            byte[] checkpointEnvelope = checkpoint.signature();
            byte[] manifestEnvelope = manifest.signature();
            byte[] fingerprint = assertEnvelope(checkpointEnvelope);
            assertArrayEquals(fingerprint, assertEnvelope(manifestEnvelope),
                    "Both artifacts pin the same active signer identity");
            assertArrayEquals(fingerprint, expectedFingerprint(result.property("signed.publicKey")),
                    "The envelope carries the domain-separated raw-public-key fingerprint");

            byte[] checkpointPrefix = LogBytes.slice(
                    checkpoint.bytes(), 0, CheckpointView.HEADER_LENGTH + (int) checkpoint.contentLength() + 32);
            assertTrue(verify(
                            result.property("signed.publicKey"),
                            signaturePreimage("OZimDB/CheckpointSignature/v1", checkpointPrefix, fingerprint),
                            rawSignature(checkpointEnvelope)),
                    "The non-genesis checkpoint signature verifies with the JDK");
            assertTrue(verify(
                            result.property("signed.publicKey"),
                            signaturePreimage("OZimDB/ManifestSignature/v1", manifest.signedPrefix(), fingerprint),
                            rawSignature(manifestEnvelope)),
                    "The non-genesis Manifest signature verifies with the JDK");
            assertEquals("A1|1", result.property("reopen.person"),
                    "Signed checkpoint-aware reopen verifies both anchors before replay");
        });
    }

    private static int expectedModeId(IntegrityMode mode) {
        return switch (mode) {
            case NONE -> CheckpointView.MODE_NONE;
            case HASH_CHAIN -> CheckpointView.MODE_HASH_CHAIN;
            case SIGNED_HASH_CHAIN -> CheckpointView.MODE_SIGNED_HASH_CHAIN;
        };
    }

    private static byte[] assertEnvelope(byte[] envelope) {
        assertEquals(108 + KEY_ID.length, envelope.length);
        assertEquals(1, LogBytes.u8(envelope, 0));
        assertEquals(0, LogBytes.u8(envelope, 1));
        assertEquals(1, LogBytes.u16(envelope, 2));
        assertEquals(KEY_ID.length, LogBytes.u32(envelope, 4));
        assertArrayEquals(KEY_ID, LogBytes.slice(envelope, 8, KEY_ID.length));
        assertEquals(64, LogBytes.u32(envelope, 8 + KEY_ID.length + 32));
        return LogBytes.slice(envelope, 8 + KEY_ID.length, 32);
    }

    private static byte[] expectedFingerprint(String publicKeyHex) {
        byte[] x509 = LogBytes.unhex(publicKeyHex);
        byte[] raw = LogBytes.slice(x509, x509.length - 32, 32);
        return LogBytes.sha256(
                LogBytes.domain("OZimDB/PublicKeyFingerprint/v1"), LogBytes.be16(1), raw);
    }

    private static byte[] signaturePreimage(String domain, byte[] prefix, byte[] fingerprint) {
        return LogBytes.concat(
                LogBytes.domain(domain), prefix, LogBytes.be32(KEY_ID.length), KEY_ID, fingerprint);
    }

    private static byte[] rawSignature(byte[] envelope) {
        return LogBytes.slice(envelope, envelope.length - 64, 64);
    }

    private static boolean verify(String publicKeyHex, byte[] preimage, byte[] signature) {
        try {
            PublicKey publicKey = KeyFactory.getInstance("Ed25519")
                    .generatePublic(new X509EncodedKeySpec(LogBytes.unhex(publicKeyHex)));
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(publicKey);
            verifier.update(preimage);
            return verifier.verify(signature);
        } catch (Exception exception) {
            throw new AssertionError("The signature could not be verified with the JDK", exception);
        }
    }
}
