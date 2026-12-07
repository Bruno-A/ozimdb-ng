package org.ozim.db.internal.storage.publication;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;
import org.ozim.db.api.integrity.IntegrityMode;

/**
 * The immutable version-1 {@code MANIFEST}.
 *
 * <pre>
 * magic[8] major u8 minor u8 flags u16 header_length u32 = 152
 * database_uuid[16] integrity_mode u8 reserved[3]
 * creation_epoch_seconds i64 creation_nanoseconds u32
 * checkpoint_sequence u64 transaction_id u64
 * checkpoint_epoch_seconds i64 checkpoint_nanoseconds u32
 * checkpoint_length u64 checkpoint_sha256[32] chain_head[32]
 * header_crc32c u32
 * signature_length u32 signature_bytes[signature_length]
 * </pre>
 *
 * <p>The header CRC covers the fixed fields through {@code chain_head}. The
 * manifest changes only at database creation and checkpoint publication. The
 * signature envelope is supplied opaquely by the caller and is mandatory only
 * in signed mode.</p>
 */
public final class Manifest {

    /** The exact fixed layout length through {@code header_crc32c}. */
    public static final int HEADER_LENGTH = PublicationFormat.MANIFEST_HEADER_LENGTH;

    /** The exact signed prefix length, ending after {@code chain_head}. */
    public static final int SIGNED_PREFIX_LENGTH = PublicationFormat.MANIFEST_SIGNED_PREFIX_LENGTH;

    /** The checkpoint SHA-256 and chain-head length. */
    public static final int DIGEST_LENGTH = PublicationFormat.SHA256_LENGTH;

    private static final String DEFAULT_ARTIFACT = PublicationNames.MANIFEST;

    /**
     * Supplies the signature envelope of the signed prefix.
     *
     * <p>The signed prefix is the exact manifest bytes through
     * {@code chain_head}, excluding the header CRC and the signature fields.</p>
     */
    @FunctionalInterface
    public interface Signer {

        /**
         * Signs the exact signed prefix.
         *
         * @param signedPrefix the manifest bytes through {@code chain_head}
         * @return the complete signature envelope, empty outside signed mode
         */
        byte[] sign(byte[] signedPrefix);
    }

    /**
     * Returns the signer of an unsigned manifest.
     *
     * @return a signer that returns no envelope bytes
     */
    public static Signer unsigned() {
        return signedPrefix -> new byte[0];
    }

    /**
     * The checkpoint binding recorded by one manifest.
     *
     * @param sequence the referenced checkpoint generation sequence
     * @param transactionId the referenced committed transaction identity
     * @param capturedAt the referenced checkpoint capture instant
     * @param length the complete referenced checkpoint file length
     * @param sha256 the referenced checkpoint trailer SHA-256
     */
    public record CheckpointBinding(
            long sequence, long transactionId, Instant capturedAt, long length, byte[] sha256) {

        /**
         * Validates and copies the binding.
         *
         * @throws IllegalArgumentException when a required value is null or outside its range
         */
        public CheckpointBinding {
            if (capturedAt == null || sha256 == null || sha256.length != DIGEST_LENGTH) {
                throw new IllegalArgumentException("A binding requires a capture instant and a 32-byte digest");
            }
            if (sequence < 1 || transactionId < 0 || length < 0) {
                throw new IllegalArgumentException("A binding sequence, transaction, or length is outside its range");
            }
            sha256 = sha256.clone();
        }

        /**
         * Returns a copy of the checkpoint SHA-256.
         *
         * @return the 32-byte digest
         */
        @Override
        public byte[] sha256() {
            return sha256.clone();
        }
    }

    private final byte[] encoded;
    private final UUID databaseUuid;
    private final IntegrityMode integrityMode;
    private final Instant createdAt;
    private final CheckpointBinding binding;
    private final byte[] chainHead;
    private final byte[] signature;

    private Manifest(
            byte[] encoded,
            UUID databaseUuid,
            IntegrityMode integrityMode,
            Instant createdAt,
            CheckpointBinding binding,
            byte[] chainHead,
            byte[] signature) {
        this.encoded = encoded;
        this.databaseUuid = databaseUuid;
        this.integrityMode = integrityMode;
        this.createdAt = createdAt;
        this.binding = binding;
        this.chainHead = chainHead;
        this.signature = signature;
    }

    /**
     * Builds the initial manifest that binds the genesis checkpoint.
     *
     * @param databaseUuid the database identity
     * @param integrityMode the fixed integrity mode
     * @param createdAt the database creation instant
     * @param checkpoint the genesis checkpoint
     * @param chainHead the mode-correct chain head, 32 bytes
     * @param signer the signature-envelope supplier, {@link #unsigned()} outside signed mode
     * @return the encoded initial manifest
     * @throws IllegalArgumentException when an argument is null or a length is wrong
     * @throws PublicationException when an identity or signature rule is violated
     */
    public static Manifest initial(
            UUID databaseUuid,
            IntegrityMode integrityMode,
            Instant createdAt,
            Checkpoint checkpoint,
            byte[] chainHead,
            Signer signer) {
        Objects.requireNonNull(databaseUuid, "Database UUID cannot be null");
        Objects.requireNonNull(integrityMode, "Integrity mode cannot be null");
        Objects.requireNonNull(createdAt, "Creation instant cannot be null");
        Objects.requireNonNull(checkpoint, "Checkpoint cannot be null");
        Objects.requireNonNull(chainHead, "Chain head cannot be null");
        Objects.requireNonNull(signer, "Signer cannot be null");
        if (chainHead.length != DIGEST_LENGTH) {
            throw new IllegalArgumentException("A chain head is exactly " + DIGEST_LENGTH + " bytes");
        }
        if (integrityMode == IntegrityMode.NONE && !allZero(chainHead)) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "NONE mode stores 32 zero bytes as the chain head",
                    new PublicationDetail(
                            DEFAULT_ARTIFACT, 116L, checkpoint.header().sequence(), "32 zero bytes",
                            PublicationBytes.hex(chainHead)));
        }
        if (checkpoint.header().integrityMode() != integrityMode) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "The manifest and its checkpoint carry different integrity modes",
                    new PublicationDetail(
                            DEFAULT_ARTIFACT,
                            32L,
                            checkpoint.header().sequence(),
                            integrityMode.name(),
                            checkpoint.header().integrityMode().name()));
        }
        CheckpointBinding binding = new CheckpointBinding(
                checkpoint.header().sequence(),
                checkpoint.header().transactionId(),
                checkpoint.header().capturedAt(),
                checkpoint.encodedLength(),
                checkpoint.digest());
        byte[] prefix = prefix(databaseUuid, integrityMode, createdAt, binding, chainHead);
        int crc = Crc32c.of(prefix, 0, prefix.length);
        byte[] header = PublicationBytes.concat(prefix, PublicationBytes.u32(crc));
        byte[] signature = signer.sign(prefix.clone());
        if (signature == null) {
            throw new PublicationException(PublicationFailure.INVALID_FIELD, "A signer returned no envelope bytes");
        }
        Checkpoint.requireSignatureMode(integrityMode, signature.length, DEFAULT_ARTIFACT, binding.sequence());
        byte[] encoded = PublicationBytes.concat(header, PublicationBytes.u32(signature.length), signature);
        return new Manifest(encoded, databaseUuid, integrityMode, createdAt, binding, chainHead.clone(), signature);
    }

    /**
     * Decodes and validates one complete manifest.
     *
     * @param encoded the encoded manifest
     * @return the decoded manifest
     * @throws IllegalArgumentException when the input is null
     * @throws PublicationException when the artifact is not a valid version-1 manifest
     */
    public static Manifest decode(byte[] encoded) {
        return decode(encoded, DEFAULT_ARTIFACT);
    }

    /**
     * Decodes and validates one complete manifest under an artifact name.
     *
     * @param encoded the encoded manifest
     * @param artifact the database-relative artifact name used in failures
     * @return the decoded manifest
     * @throws IllegalArgumentException when an argument is null
     * @throws PublicationException when the artifact is not a valid version-1 manifest
     */
    public static Manifest decode(byte[] encoded, String artifact) {
        Objects.requireNonNull(encoded, "Encoded manifest cannot be null");
        Objects.requireNonNull(artifact, "Artifact cannot be null");
        int minimum = HEADER_LENGTH + PublicationFormat.SIGNATURE_LENGTH_FIELD_LENGTH;
        if (encoded.length < minimum) {
            throw invalid(artifact, 0L, "at least " + minimum + " bytes", encoded.length + " bytes",
                    "A manifest is shorter than its fixed layout");
        }
        if (!Arrays.equals(PublicationFormat.MAGIC, Arrays.copyOfRange(encoded, 0, PublicationFormat.MAGIC.length))) {
            throw invalid(artifact, 0L, "magic OZIMDB\\r\\n", "other bytes", "The artifact is not a manifest");
        }
        int expectedCrc = Crc32c.of(encoded, 0, SIGNED_PREFIX_LENGTH);
        int actualCrc = (int) ((long) (encoded[SIGNED_PREFIX_LENGTH] & 0xFF) << 24
                | (long) (encoded[SIGNED_PREFIX_LENGTH + 1] & 0xFF) << 16
                | (long) (encoded[SIGNED_PREFIX_LENGTH + 2] & 0xFF) << 8
                | (encoded[SIGNED_PREFIX_LENGTH + 3] & 0xFF));
        if (expectedCrc != actualCrc) {
            throw new PublicationException(
                    PublicationFailure.CRC_MISMATCH,
                    "The manifest header CRC does not cover the fixed fields through chain_head",
                    new PublicationDetail(
                            artifact,
                            (long) SIGNED_PREFIX_LENGTH,
                            null,
                            Integer.toHexString(expectedCrc),
                            Integer.toHexString(actualCrc)));
        }
        ByteReader reader = new ByteReader(encoded, 0, HEADER_LENGTH, artifact);
        reader.skip(PublicationFormat.MAGIC.length);
        int major = reader.u8();
        int minor = reader.u8();
        if (major != PublicationFormat.MAJOR || minor != PublicationFormat.MINOR) {
            throw new PublicationException(
                    PublicationFailure.UNSUPPORTED_VERSION,
                    "Unsupported manifest version " + major + "." + minor,
                    new PublicationDetail(artifact, 8L, null, "1.0", major + "." + minor));
        }
        int flags = reader.u16();
        if (flags != 0) {
            throw invalid(artifact, 10L, "0", Integer.toHexString(flags), "Version-1 manifest flags are zero");
        }
        long headerLength = reader.u32();
        if (headerLength != HEADER_LENGTH) {
            throw invalid(artifact, 12L, Integer.toString(HEADER_LENGTH), Long.toString(headerLength),
                    "The manifest header length is 152");
        }
        UUID databaseUuid = new UUID(reader.u64(), reader.u64());
        int modeId = reader.u8();
        int reservedFirst = reader.u8();
        int reservedSecond = reader.u8();
        int reservedThird = reader.u8();
        if (reservedFirst != 0 || reservedSecond != 0 || reservedThird != 0) {
            throw invalid(artifact, 33L, "0,0,0", reservedFirst + "," + reservedSecond + "," + reservedThird,
                    "The reserved header bytes are zero");
        }
        long creationEpoch = reader.i64();
        long creationNanos = reader.u32();
        Checkpoint.requireNanoseconds(artifact, 44L, creationNanos);
        long sequence = reader.u64();
        long transactionId = reader.u64();
        long checkpointEpoch = reader.i64();
        long checkpointNanos = reader.u32();
        Checkpoint.requireNanoseconds(artifact, 72L, checkpointNanos);
        long checkpointLength = reader.u64();
        if (checkpointLength < 0) {
            throw invalid(artifact, 76L, "a non-negative length", Long.toString(checkpointLength),
                    "A checkpoint length cannot be negative");
        }
        byte[] checkpointSha256 = reader.raw(DIGEST_LENGTH);
        byte[] chainHead = reader.raw(DIGEST_LENGTH);
        IntegrityMode integrityMode = PublicationFormat.modeOf(modeId, artifact, 32L);
        if (sequence < 1) {
            throw invalid(artifact, 48L, "a positive sequence", Long.toString(sequence),
                    "Checkpoint sequences are positive");
        }
        if (transactionId < 0) {
            throw invalid(artifact, 56L, "a non-negative transaction identity", Long.toString(transactionId),
                    "A transaction identity cannot be negative");
        }
        if (integrityMode == IntegrityMode.NONE && !allZero(chainHead)) {
            throw invalid(artifact, 116L, "32 zero bytes", PublicationBytes.hex(chainHead),
                    "NONE mode stores 32 zero bytes as the chain head");
        }
        int signatureLengthOffset = HEADER_LENGTH;
        long declaredSignatureLength = PublicationBytes.u32At(encoded, signatureLengthOffset);
        if (declaredSignatureLength < 0
                || declaredSignatureLength > Integer.MAX_VALUE
                || signatureLengthOffset + 4 + declaredSignatureLength != encoded.length) {
            throw invalid(artifact, 152L, "the remaining artifact length",
                    Long.toString(declaredSignatureLength), "The signature length consumes the manifest exactly");
        }
        int signatureLength = (int) declaredSignatureLength;
        if (integrityMode == IntegrityMode.SIGNED_HASH_CHAIN && signatureLength == 0) {
            throw invalid(artifact, 152L, "a signature envelope", "0",
                    "Signed mode requires a manifest signature");
        }
        if (integrityMode != IntegrityMode.SIGNED_HASH_CHAIN && signatureLength != 0) {
            throw invalid(artifact, 152L, "0", Integer.toString(signatureLength),
                    "Outside signed mode the manifest signature length is zero");
        }
        byte[] signature = Arrays.copyOfRange(encoded, HEADER_LENGTH + 4, encoded.length);
        CheckpointBinding binding = new CheckpointBinding(
                sequence,
                transactionId,
                Instant.ofEpochSecond(checkpointEpoch, checkpointNanos),
                checkpointLength,
                checkpointSha256);
        return new Manifest(
                encoded.clone(),
                databaseUuid,
                integrityMode,
                Instant.ofEpochSecond(creationEpoch, creationNanos),
                binding,
                chainHead,
                signature);
    }

    /**
     * Returns the database identity.
     *
     * @return the database UUID
     */
    public UUID databaseUuid() {
        return databaseUuid;
    }

    /**
     * Returns the fixed integrity mode.
     *
     * @return the integrity mode
     */
    public IntegrityMode integrityMode() {
        return integrityMode;
    }

    /**
     * Returns the database creation instant.
     *
     * @return the creation instant
     */
    public Instant createdAt() {
        return createdAt;
    }

    /**
     * Returns the checkpoint binding recorded by this manifest.
     *
     * @return the binding
     */
    public CheckpointBinding binding() {
        return binding;
    }

    /**
     * Returns the referenced checkpoint sequence.
     *
     * @return the sequence
     */
    public long checkpointSequence() {
        return binding.sequence();
    }

    /**
     * Returns the referenced committed transaction identity.
     *
     * @return the transaction identity
     */
    public long transactionId() {
        return binding.transactionId();
    }

    /**
     * Returns the referenced checkpoint capture instant.
     *
     * @return the capture instant
     */
    public Instant checkpointCapturedAt() {
        return binding.capturedAt();
    }

    /**
     * Returns the complete referenced checkpoint length.
     *
     * @return the checkpoint file length
     */
    public long checkpointLength() {
        return binding.length();
    }

    /**
     * Returns the referenced checkpoint trailer SHA-256.
     *
     * @return a copy of the 32-byte digest
     */
    public byte[] checkpointSha256() {
        return binding.sha256();
    }

    /**
     * Returns the chain head bound by this manifest.
     *
     * @return a copy of the 32-byte chain head
     */
    public byte[] chainHead() {
        return chainHead.clone();
    }

    /**
     * Returns the stored signature envelope bytes.
     *
     * @return a copy of the envelope bytes, empty outside signed mode
     */
    public byte[] signature() {
        return signature.clone();
    }

    /**
     * Returns the exact signed prefix.
     *
     * @return a copy of the first 148 bytes
     */
    public byte[] signedPrefix() {
        return Arrays.copyOfRange(encoded, 0, SIGNED_PREFIX_LENGTH);
    }

    /**
     * Returns the exact encoded artifact.
     *
     * @return a copy of the encoded bytes
     */
    public byte[] encoded() {
        return encoded.clone();
    }

    /**
     * Returns the encoded artifact length.
     *
     * @return the exact byte length
     */
    public int encodedLength() {
        return encoded.length;
    }

    /**
     * Requires this manifest to bind the given checkpoint exactly.
     *
     * @param checkpoint the referenced checkpoint
     * @throws IllegalArgumentException when the checkpoint is null
     * @throws PublicationException with {@code BINDING_MISMATCH} when any bound value differs
     */
    public void requireBinds(Checkpoint checkpoint) {
        Objects.requireNonNull(checkpoint, "Checkpoint cannot be null");
        Checkpoint.Header header = checkpoint.header();
        boolean binds = binding.sequence() == header.sequence()
                && binding.transactionId() == header.transactionId()
                && binding.capturedAt().equals(header.capturedAt())
                && binding.length() == checkpoint.encodedLength()
                && Arrays.equals(binding.sha256(), checkpoint.digest());
        if (!binds) {
            throw new PublicationException(
                    PublicationFailure.BINDING_MISMATCH,
                    "The manifest does not bind the referenced checkpoint",
                    new PublicationDetail(
                            DEFAULT_ARTIFACT,
                            null,
                            binding.sequence(),
                            describe(header, checkpoint),
                            describe(binding)));
        }
    }

    private static byte[] prefix(
            UUID databaseUuid,
            IntegrityMode integrityMode,
            Instant createdAt,
            CheckpointBinding binding,
            byte[] chainHead) {
        ByteWriter writer = new ByteWriter(HEADER_LENGTH)
                .raw(PublicationFormat.MAGIC)
                .u8(PublicationFormat.MAJOR)
                .u8(PublicationFormat.MINOR)
                .u16(0)
                .u32(HEADER_LENGTH)
                .uuid(databaseUuid)
                .u8(PublicationFormat.modeId(integrityMode))
                .u8(0)
                .u8(0)
                .u8(0)
                .i64(createdAt.getEpochSecond())
                .u32(createdAt.getNano())
                .u64(binding.sequence())
                .u64(binding.transactionId())
                .i64(binding.capturedAt().getEpochSecond())
                .u32(binding.capturedAt().getNano())
                .u64(binding.length())
                .raw(binding.sha256())
                .raw(chainHead);
        byte[] prefix = writer.toByteArray();
        if (prefix.length != SIGNED_PREFIX_LENGTH) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "The manifest fixed fields do not sum to the signed prefix length",
                    new PublicationDetail(
                            DEFAULT_ARTIFACT, null, binding.sequence(),
                            Integer.toString(SIGNED_PREFIX_LENGTH), Integer.toString(prefix.length)));
        }
        return prefix;
    }

    private static String describe(Checkpoint.Header header, Checkpoint checkpoint) {
        return "sequence=" + header.sequence()
                + ",transaction=" + header.transactionId()
                + ",captured=" + header.capturedAt()
                + ",length=" + checkpoint.encodedLength()
                + ",sha256=" + PublicationBytes.hex(checkpoint.digest());
    }

    private static String describe(CheckpointBinding binding) {
        return "sequence=" + binding.sequence()
                + ",transaction=" + binding.transactionId()
                + ",captured=" + binding.capturedAt()
                + ",length=" + binding.length()
                + ",sha256=" + PublicationBytes.hex(binding.sha256());
    }

    private static boolean allZero(byte[] bytes) {
        for (byte value : bytes) {
            if (value != 0) {
                return false;
            }
        }
        return true;
    }

    private static PublicationException invalid(
            String artifact, Long offset, String expected, String actual, String message) {
        return new PublicationException(
                PublicationFailure.INVALID_FIELD,
                message,
                new PublicationDetail(artifact, offset, null, expected, actual));
    }
}
