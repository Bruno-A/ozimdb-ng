package org.ozim.db.internal.crypto.integrity;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.ozim.db.api.integrity.KeyId;

/**
 * The signature envelope stored in signed commit, checkpoint, and manifest
 * fields.
 *
 * <pre>
 * envelope_major u8 = 1
 * envelope_minor u8 = 0
 * signature_algorithm_id u16 = 1
 * key_id_length u32
 * key_id[key_id_length]
 * public_key_fingerprint[32]
 * signature_length u32 = 64
 * signature[64]
 * </pre>
 *
 * <p>The envelope's key metadata is bound by the signature rather than treated
 * as a trust root, so a caller must resolve the fingerprint against externally
 * trusted keys before accepting it.</p>
 */
public final class SignatureEnvelope {

    /** The accepted envelope major version. */
    public static final int ENVELOPE_MAJOR = 1;

    /** The accepted envelope minor version. */
    public static final int ENVELOPE_MINOR = 0;

    /** The accepted signature algorithm identifier. */
    public static final int SIGNATURE_ALGORITHM_ID = 1;

    /** The envelope length excluding the Key ID bytes. */
    public static final int FIXED_LENGTH = 108;

    /** The greatest accepted Key ID length in bytes. */
    public static final int MAX_KEY_ID_LENGTH = 128;

    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private final KeyId keyId;
    private final byte[] keyIdBytes;
    private final byte[] publicKeyFingerprint;
    private final byte[] signature;

    private SignatureEnvelope(KeyId keyId, byte[] keyIdBytes, byte[] publicKeyFingerprint, byte[] signature) {
        this.keyId = keyId;
        this.keyIdBytes = keyIdBytes;
        this.publicKeyFingerprint = publicKeyFingerprint;
        this.signature = signature;
    }

    /**
     * Creates an envelope from already validated material.
     *
     * @param keyId the external key identity
     * @param publicKeyFingerprint the 32-byte raw fingerprint
     * @param signature the 64-byte raw Ed25519 signature
     * @return the envelope
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static SignatureEnvelope of(KeyId keyId, byte[] publicKeyFingerprint, byte[] signature) {
        if (keyId == null) {
            throw new IllegalArgumentException("Key ID cannot be null");
        }
        if (publicKeyFingerprint == null || publicKeyFingerprint.length != PublicKeyFingerprint.LENGTH) {
            throw new CryptoException(
                    CryptoFailure.MALFORMED_ENVELOPE,
                    "A public-key fingerprint is exactly " + PublicKeyFingerprint.LENGTH + " bytes");
        }
        if (signature == null || signature.length != Ed25519.SIGNATURE_LENGTH) {
            throw new CryptoException(
                    CryptoFailure.MALFORMED_ENVELOPE,
                    "An Ed25519 signature is exactly " + Ed25519.SIGNATURE_LENGTH + " bytes");
        }
        byte[] keyIdBytes = keyId.value().getBytes(StandardCharsets.UTF_8);
        if (keyIdBytes.length < 1 || keyIdBytes.length > MAX_KEY_ID_LENGTH) {
            throw new CryptoException(
                    CryptoFailure.MALFORMED_ENVELOPE, "A Key ID is 1.." + MAX_KEY_ID_LENGTH + " UTF-8 bytes");
        }
        return new SignatureEnvelope(
                keyId, keyIdBytes, publicKeyFingerprint.clone(), signature.clone());
    }

    /**
     * Returns the external key identity.
     *
     * @return the key identity
     */
    public KeyId keyId() {
        return keyId;
    }

    /**
     * Returns the exact strict-UTF-8 Key ID bytes.
     *
     * @return a copy of the Key ID bytes
     */
    public byte[] keyIdBytes() {
        return keyIdBytes.clone();
    }

    /**
     * Returns the raw public-key fingerprint.
     *
     * @return a copy of the 32-byte fingerprint
     */
    public byte[] publicKeyFingerprint() {
        return publicKeyFingerprint.clone();
    }

    /**
     * Returns the raw Ed25519 signature.
     *
     * @return a copy of the 64-byte signature
     */
    public byte[] signature() {
        return signature.clone();
    }

    /**
     * Returns the encoded envelope length.
     *
     * @return {@code 108 + key_id_length}
     */
    public int encodedLength() {
        return (int) (FIXED_LENGTH + (long) keyIdBytes.length);
    }

    /**
     * Encodes the envelope exactly.
     *
     * @return the encoded bytes
     */
    public byte[] encode() {
        return new ByteWriter()
                .u8(ENVELOPE_MAJOR)
                .u8(ENVELOPE_MINOR)
                .u16(SIGNATURE_ALGORITHM_ID)
                .u32(keyIdBytes.length)
                .raw(keyIdBytes)
                .raw(publicKeyFingerprint)
                .u32(Ed25519.SIGNATURE_LENGTH)
                .raw(signature)
                .toByteArray();
    }

    /**
     * Decodes one exact envelope, rejecting unknown versions, algorithms, and
     * trailing bytes.
     *
     * @param encoded the encoded envelope
     * @return the envelope
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static SignatureEnvelope decode(byte[] encoded) {
        return decode(new ByteReader(encoded));
    }

    static SignatureEnvelope decode(ByteReader reader) {
        int major = reader.u8();
        int minor = reader.u8();
        if (major != ENVELOPE_MAJOR || minor != ENVELOPE_MINOR) {
            throw new CryptoException(
                    CryptoFailure.UNSUPPORTED_VERSION,
                    "Unsupported signature envelope version " + major + "." + minor);
        }
        int algorithm = reader.u16();
        if (algorithm != SIGNATURE_ALGORITHM_ID) {
            throw new CryptoException(
                    CryptoFailure.UNSUPPORTED_ALGORITHM,
                    "Unsupported signature algorithm identifier " + algorithm);
        }
        long keyIdLength = reader.u32();
        if (keyIdLength < 1 || keyIdLength > MAX_KEY_ID_LENGTH) {
            throw new CryptoException(
                    CryptoFailure.MALFORMED_ENVELOPE, "A Key ID is 1.." + MAX_KEY_ID_LENGTH + " UTF-8 bytes");
        }
        byte[] keyIdBytes = reader.raw((int) keyIdLength);
        KeyId keyId = KeyId.of(strictUtf8(keyIdBytes));
        byte[] fingerprint = reader.raw(PublicKeyFingerprint.LENGTH);
        long signatureLength = reader.u32();
        if (signatureLength != Ed25519.SIGNATURE_LENGTH) {
            throw new CryptoException(
                    CryptoFailure.MALFORMED_ENVELOPE,
                    "An Ed25519 signature is exactly " + Ed25519.SIGNATURE_LENGTH + " bytes");
        }
        byte[] signature = reader.raw(Ed25519.SIGNATURE_LENGTH);
        return new SignatureEnvelope(keyId, keyIdBytes, fingerprint, signature);
    }

    /**
     * Decodes strict UTF-8 text, rejecting a byte-order mark, malformed
     * sequences, and unpaired surrogates.
     *
     * @param bytes the encoded text
     * @return the decoded text
     */
    static String strictUtf8(byte[] bytes) {
        if (bytes.length >= UTF8_BOM.length
                && Arrays.equals(Arrays.copyOfRange(bytes, 0, UTF8_BOM.length), UTF8_BOM)) {
            throw new CryptoException(CryptoFailure.MALFORMED_ENVELOPE, "Strict UTF-8 text has no byte-order mark");
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException exception) {
            throw new CryptoException(CryptoFailure.MALFORMED_ENVELOPE, "Encoded text is not strict UTF-8", exception);
        }
    }
}
