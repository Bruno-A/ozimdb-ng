package org.ozim.db.internal.engine;

import java.util.Arrays;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import org.ozim.db.api.exception.IntegrityException;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.integrity.VerificationIssueCode;
import org.ozim.db.api.integrity.VerificationKey;
import org.ozim.db.api.integrity.VerificationKeyProvider;
import org.ozim.db.api.integrity.VerificationPhase;
import org.ozim.db.internal.crypto.integrity.CheckpointSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.CryptoException;
import org.ozim.db.internal.crypto.integrity.Ed25519;
import org.ozim.db.internal.crypto.integrity.ManifestSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.SignatureEnvelope;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.Manifest;

/**
 * The key-trust half of full-history verification: trust configuration,
 * signature-envelope decoding, Key ID/fingerprint binding across the whole
 * traversal, and Ed25519 verification against the externally trusted set.
 *
 * <p>A Key ID is permanently bound to the first fingerprint it appears with;
 * a later artifact presenting the same Key ID under a different fingerprint
 * is {@code KEY_ID_REUSE} at that artifact. Envelope metadata is never a
 * trust root: every signature resolves through the configured trusted keys.
 * A malformed signature encoding that the JDK rejects with a
 * {@code SignatureException} is a signature that does not verify, not
 * unavailable crypto.</p>
 */
final class HistoryEnvelopeVerifier {

    private Map<KeyId, VerificationKey> trustedKeys = Map.of();
    private final Map<KeyId, byte[]> keyBindings = new LinkedHashMap<>();

    void configureTrust(IntegrityMode mode, VerificationKeyProvider provider) {
        if (mode != IntegrityMode.SIGNED_HASH_CHAIN) {
            trustedKeys = Map.of();
            return;
        }
        if (!Ed25519.isAvailable()) {
            throw VerificationFailures.failure(VerificationFailures.issue(
                    VerificationIssueCode.CRYPTO_UNAVAILABLE,
                    VerificationPhase.CONFIGURATION,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "Ed25519",
                    "unavailable"));
        }
        if (provider == null) {
            throw VerificationFailures.failure(VerificationFailures.issue(
                    VerificationIssueCode.MISSING_TRUST_CONFIGURATION,
                    VerificationPhase.CONFIGURATION,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null));
        }
        Collection<VerificationKey> supplied;
        try {
            supplied = provider.trustedKeys();
        } catch (RuntimeException exception) {
            throw VerificationFailures.failure(VerificationFailures.issue(
                    VerificationIssueCode.INVALID_KEY_CONFIGURATION,
                    VerificationPhase.CONFIGURATION,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null));
        }
        if (supplied == null || supplied.isEmpty()) {
            throw VerificationFailures.failure(VerificationFailures.issue(
                    VerificationIssueCode.MISSING_TRUST_CONFIGURATION,
                    VerificationPhase.CONFIGURATION,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null));
        }
        try {
            trustedKeys = Map.copyOf(IntegrityKeys.trustedMap(supplied));
        } catch (IntegrityException exception) {
            throw VerificationFailures.failure(VerificationFailures.issue(
                    VerificationIssueCode.INVALID_KEY_CONFIGURATION,
                    VerificationPhase.CONFIGURATION,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    exception.context() == null ? null : exception.context().keyId(),
                    null,
                    null));
        }
    }

    void verifyManifestSignature(Manifest manifest) {
        SignatureEnvelope envelope = decodeEnvelope(
                manifest.signature(),
                VerificationPhase.MANIFEST,
                org.ozim.db.internal.storage.publication.PublicationNames.MANIFEST,
                null);
        byte[] preimage = ManifestSignaturePreimage.build(
                manifest.signedPrefix(), envelope.keyId(), envelope.publicKeyFingerprint());
        checkEnvelope(
                envelope,
                preimage,
                VerificationPhase.MANIFEST,
                org.ozim.db.internal.storage.publication.PublicationNames.MANIFEST,
                null,
                null,
                null,
                null,
                null);
    }

    void verifyCheckpointSignature(Checkpoint checkpoint, String artifact) {
        SignatureEnvelope envelope = decodeEnvelope(
                checkpoint.signature(),
                VerificationPhase.CHECKPOINT,
                artifact,
                checkpoint.header().sequence());
        byte[] preimage = CheckpointSignaturePreimage.build(
                checkpoint.signedPrefix(), envelope.keyId(), envelope.publicKeyFingerprint());
        checkEnvelope(
                envelope,
                preimage,
                VerificationPhase.CHECKPOINT,
                artifact,
                null,
                checkpoint.header().sequence(),
                null,
                null,
                null);
    }

    /**
     * Quietly tells whether one checkpoint's signature verifies under the
     * trusted set, for unpublished-generation eligibility. Any failure makes
     * the generation ineligible; it never affects the authoritative verdict.
     *
     * @param checkpoint the candidate checkpoint
     * @return {@code true} when its signature verifies
     */
    boolean signatureValid(Checkpoint checkpoint) {
        try {
            SignatureEnvelope envelope = SignatureEnvelope.decode(checkpoint.signature());
            VerificationKey key = trustedKeys.get(envelope.keyId());
            if (key == null
                    || !Arrays.equals(
                            IntegrityKeys.fingerprint(key.publicKey(), key.id()),
                            envelope.publicKeyFingerprint())) {
                return false;
            }
            byte[] preimage = CheckpointSignaturePreimage.build(
                    checkpoint.signedPrefix(), envelope.keyId(), envelope.publicKeyFingerprint());
            return Ed25519.verify(key.publicKey(), preimage, envelope.signature());
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private SignatureEnvelope decodeEnvelope(
            byte[] bytes, VerificationPhase phase, String artifact, Long checkpointSeq) {
        if (bytes.length == 0) {
            throw VerificationFailures.failure(VerificationFailures.issue(
                    VerificationIssueCode.MISSING_SIGNATURE,
                    phase,
                    artifact,
                    null,
                    checkpointSeq,
                    null,
                    null,
                    null,
                    null,
                    null));
        }
        try {
            return SignatureEnvelope.decode(bytes);
        } catch (CryptoException exception) {
            throw VerificationFailures.failure(VerificationFailures.mapCrypto(
                    exception, phase, artifact, null, checkpointSeq, null, null, null, null));
        }
    }

    void checkEnvelope(
            SignatureEnvelope envelope,
            byte[] preimage,
            VerificationPhase signaturePhase,
            String artifact,
            Long byteOffset,
            Long checkpointSeq,
            Long segmentSequence,
            Long recordTypeId,
            Long transactionId) {
        byte[] bound = keyBindings.get(envelope.keyId());
        if (bound != null && !Arrays.equals(bound, envelope.publicKeyFingerprint())) {
            throw VerificationFailures.failure(VerificationFailures.issue(
                    VerificationIssueCode.KEY_ID_REUSE,
                    VerificationPhase.KEY,
                    artifact,
                    byteOffset,
                    checkpointSeq,
                    segmentSequence,
                    recordTypeId,
                    transactionId,
                    envelope.keyId(),
                    HexFormat.of().formatHex(bound),
                    HexFormat.of().formatHex(envelope.publicKeyFingerprint())));
        }
        VerificationKey trusted = trustedKeys.get(envelope.keyId());
        if (trusted == null) {
            throw VerificationFailures.failure(VerificationFailures.issue(
                    VerificationIssueCode.UNTRUSTED_KEY,
                    VerificationPhase.KEY,
                    artifact,
                    byteOffset,
                    checkpointSeq,
                    segmentSequence,
                    recordTypeId,
                    transactionId,
                    envelope.keyId(),
                    "trusted verification key",
                    envelope.keyId().value()));
        }
        byte[] trustedFingerprint = IntegrityKeys.fingerprint(trusted.publicKey(), trusted.id());
        if (!Arrays.equals(trustedFingerprint, envelope.publicKeyFingerprint())) {
            throw VerificationFailures.failure(VerificationFailures.issue(
                    VerificationIssueCode.KEY_FINGERPRINT_MISMATCH,
                    VerificationPhase.KEY,
                    artifact,
                    byteOffset,
                    checkpointSeq,
                    segmentSequence,
                    recordTypeId,
                    transactionId,
                    envelope.keyId(),
                    HexFormat.of().formatHex(trustedFingerprint),
                    HexFormat.of().formatHex(envelope.publicKeyFingerprint())));
        }
        keyBindings.put(envelope.keyId(), envelope.publicKeyFingerprint());
        boolean verified;
        try {
            verified = Ed25519.verify(trusted.publicKey(), preimage, envelope.signature());
        } catch (CryptoException exception) {
            if (exception.getCause() instanceof java.security.SignatureException) {
                throw VerificationFailures.failure(VerificationFailures.issue(
                        VerificationIssueCode.SIGNATURE_MISMATCH,
                        signaturePhase,
                        artifact,
                        byteOffset,
                        checkpointSeq,
                        segmentSequence,
                        recordTypeId,
                        transactionId,
                        envelope.keyId(),
                        "valid signature",
                        "invalid signature"));
            }
            throw VerificationFailures.failure(VerificationFailures.mapCrypto(
                    exception, VerificationPhase.KEY, artifact, byteOffset, checkpointSeq, segmentSequence,
                    recordTypeId, transactionId, envelope.keyId()));
        }
        if (!verified) {
            throw VerificationFailures.failure(VerificationFailures.issue(
                    VerificationIssueCode.SIGNATURE_MISMATCH,
                    signaturePhase,
                    artifact,
                    byteOffset,
                    checkpointSeq,
                    segmentSequence,
                    recordTypeId,
                    transactionId,
                    envelope.keyId(),
                    "valid signature",
                    "invalid signature"));
        }
    }
}
