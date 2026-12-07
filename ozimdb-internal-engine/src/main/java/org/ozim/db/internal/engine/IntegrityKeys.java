package org.ozim.db.internal.engine;

import java.security.PublicKey;
import java.util.Arrays;
import java.util.Collection;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.integrity.SigningKey;
import org.ozim.db.api.integrity.SigningKeyProvider;
import org.ozim.db.api.integrity.VerificationKey;
import org.ozim.db.api.integrity.VerificationKeyProvider;
import org.ozim.db.internal.crypto.integrity.CheckpointSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.CryptoException;
import org.ozim.db.internal.crypto.integrity.Ed25519;
import org.ozim.db.internal.crypto.integrity.HashChain;
import org.ozim.db.internal.crypto.integrity.ManifestSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.PublicKeyFingerprint;
import org.ozim.db.internal.crypto.integrity.SignatureEnvelope;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.Manifest;

/**
 * The snapshot of the configured integrity mode, signer, and trusted keys.
 *
 * <p>The providers are invoked once, when the open executes, and their results
 * are validated before any filesystem side effect. Signed write access requires
 * exactly one active signer; signed open requires at least one trusted
 * verification key. Key identities and fingerprints must be unique and bound,
 * as the Integrity Format and Keys contract requires.</p>
 */
final class IntegrityKeys {

    private final IntegrityMode mode;
    private final SigningKey signingKey;
    private final Map<KeyId, VerificationKey> trustedKeys;
    private final byte[] signingFingerprint;

    private IntegrityKeys(
            IntegrityMode mode,
            SigningKey signingKey,
            Map<KeyId, VerificationKey> trustedKeys,
            byte[] signingFingerprint) {
        this.mode = mode;
        this.signingKey = signingKey;
        this.trustedKeys = trustedKeys;
        this.signingFingerprint = signingFingerprint;
    }

    static IntegrityKeys snapshot(EngineConfiguration configuration) {
        IntegrityMode mode = configuration.integrityMode();
        if (mode != IntegrityMode.SIGNED_HASH_CHAIN) {
            return new IntegrityKeys(mode, null, Map.of(), null);
        }
        if (!Ed25519.isAvailable()) {
            throw EngineFailures.cryptoUnavailable(
                    "ed25519", "The runtime cannot sign or verify Ed25519, so signed mode fails closed", null);
        }
        SigningKeyProvider signerProvider = configuration.signer();
        VerificationKeyProvider verifierProvider = configuration.verifier();
        if (signerProvider == null || verifierProvider == null) {
            throw EngineFailures.keyConfiguration(
                    null, "configuration", "Signed mode requires a signer and a verification-key provider");
        }
        SigningKey signing = activeKey(signerProvider);
        Map<KeyId, VerificationKey> trusted = trustedKeys(verifierProvider);
        if (!Ed25519.formsPair(signing.privateKey(), signing.publicKey())) {
            throw EngineFailures.keyConfiguration(
                    signing.id(), "configuration", "The active signing key is not a matching Ed25519 pair");
        }
        byte[] signingFingerprint = fingerprint(signing.publicKey(), signing.id());
        return new IntegrityKeys(mode, signing, Map.copyOf(trusted), signingFingerprint);
    }

    byte[] chainHead(UUID databaseUuid) {
        if (mode == IntegrityMode.NONE) {
            return HashChain.noneHead();
        }
        return HashChain.genesis(databaseUuid);
    }

    Checkpoint.Signer checkpointSigner() {
        if (mode != IntegrityMode.SIGNED_HASH_CHAIN) {
            return Checkpoint.unsigned();
        }
        return prefix -> {
            try {
                byte[] signature = Ed25519.sign(
                        signingKey.privateKey(),
                        CheckpointSignaturePreimage.build(prefix, signingKey.id(), signingFingerprint));
                return SignatureEnvelope.of(signingKey.id(), signingFingerprint, signature).encode();
            } catch (CryptoException exception) {
                throw EngineFailures.signingFailed(
                        signingKey.id(), "checkpoint", "The genesis checkpoint could not be signed", exception);
            }
        };
    }

    Manifest.Signer manifestSigner() {
        if (mode != IntegrityMode.SIGNED_HASH_CHAIN) {
            return Manifest.unsigned();
        }
        return prefix -> {
            try {
                byte[] signature = Ed25519.sign(
                        signingKey.privateKey(),
                        ManifestSignaturePreimage.build(prefix, signingKey.id(), signingFingerprint));
                return SignatureEnvelope.of(signingKey.id(), signingFingerprint, signature).encode();
            } catch (CryptoException exception) {
                throw EngineFailures.signingFailed(
                        signingKey.id(), "MANIFEST", "The initial manifest could not be signed", exception);
            }
        };
    }

    void verify(Manifest manifest) {
        if (mode != IntegrityMode.SIGNED_HASH_CHAIN) {
            return;
        }
        SignatureEnvelope envelope = decode(manifest.signature(), "MANIFEST");
        VerificationKey key = trusted(envelope, "MANIFEST");
        try {
            byte[] preimage = ManifestSignaturePreimage.build(
                    manifest.signedPrefix(), envelope.keyId(), envelope.publicKeyFingerprint());
            if (!Ed25519.verify(key.publicKey(), preimage, envelope.signature())) {
                throw EngineFailures.verificationFailed(
                        envelope.keyId(), "MANIFEST", "The manifest signature does not verify");
            }
        } catch (CryptoException exception) {
            throw EngineFailures.verificationFailed(
                    envelope.keyId(), "MANIFEST", "The manifest signature could not be verified");
        }
    }

    void verify(Checkpoint checkpoint) {
        if (mode != IntegrityMode.SIGNED_HASH_CHAIN) {
            return;
        }
        String artifact = org.ozim.db.internal.storage.publication.CheckpointLayout.relativeName(
                checkpoint.header().sequence());
        SignatureEnvelope envelope = decode(checkpoint.signature(), artifact);
        VerificationKey key = trusted(envelope, artifact);
        try {
            byte[] preimage = CheckpointSignaturePreimage.build(
                    checkpoint.signedPrefix(), envelope.keyId(), envelope.publicKeyFingerprint());
            if (!Ed25519.verify(key.publicKey(), preimage, envelope.signature())) {
                throw EngineFailures.verificationFailed(
                        envelope.keyId(), artifact, "The checkpoint signature does not verify");
            }
        } catch (CryptoException exception) {
            throw EngineFailures.verificationFailed(
                    envelope.keyId(), artifact, "The checkpoint signature could not be verified");
        }
    }

    private SignatureEnvelope decode(byte[] envelope, String artifact) {
        try {
            return SignatureEnvelope.decode(envelope);
        } catch (CryptoException exception) {
            throw EngineFailures.verificationFailed(null, artifact, "The signature envelope is malformed");
        }
    }

    private VerificationKey trusted(SignatureEnvelope envelope, String artifact) {
        VerificationKey key = trustedKeys.get(envelope.keyId());
        if (key == null
                || !Arrays.equals(fingerprint(key.publicKey(), key.id()), envelope.publicKeyFingerprint())) {
            throw EngineFailures.verificationFailed(
                    envelope.keyId(), artifact, "The signing key is not part of the trusted verification set");
        }
        return key;
    }

    private static SigningKey activeKey(SigningKeyProvider provider) {
        SigningKey key;
        try {
            key = provider.activeKey();
        } catch (RuntimeException exception) {
            throw EngineFailures.keyConfiguration(
                    null, "configuration", "The signing-key provider failed: " + exception.getMessage());
        }
        if (key == null) {
            throw EngineFailures.keyConfiguration(
                    null, "configuration", "The signing-key provider returned no active key");
        }
        return key;
    }

    private static Map<KeyId, VerificationKey> trustedKeys(VerificationKeyProvider provider) {
        Collection<VerificationKey> keys;
        try {
            keys = provider.trustedKeys();
        } catch (RuntimeException exception) {
            throw EngineFailures.keyConfiguration(
                    null, "configuration", "The verification-key provider failed: " + exception.getMessage());
        }
        if (keys == null || keys.isEmpty()) {
            throw EngineFailures.keyConfiguration(
                    null, "configuration", "Signed open requires at least one trusted verification key");
        }
        Map<KeyId, VerificationKey> trusted = new LinkedHashMap<>();
        Map<String, KeyId> byFingerprint = new LinkedHashMap<>();
        for (VerificationKey key : keys) {
            if (key == null || key.id() == null || key.publicKey() == null) {
                throw EngineFailures.keyConfiguration(null, "configuration", "A trusted verification key is missing");
            }
            byte[] fingerprint = fingerprint(key.publicKey(), key.id());
            if (trusted.putIfAbsent(key.id(), key) != null) {
                throw EngineFailures.keyConfiguration(
                        key.id(), "configuration", "A Key ID is registered more than once");
            }
            KeyId existing = byFingerprint.putIfAbsent(HexFormat.of().formatHex(fingerprint), key.id());
            if (existing != null) {
                throw EngineFailures.keyConfiguration(
                        key.id(), "configuration", "One public-key fingerprint is bound to more than one Key ID");
            }
        }
        return trusted;
    }

    private static byte[] fingerprint(PublicKey publicKey, KeyId keyId) {
        try {
            return PublicKeyFingerprint.of(
                    PublicKeyFingerprint.ALGORITHM_ID_ED25519, Ed25519.rawPublicKey(publicKey));
        } catch (CryptoException exception) {
            throw EngineFailures.keyConfiguration(
                    keyId, "ed25519", "A configured key is not an Ed25519 public key");
        }
    }
}
