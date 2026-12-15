package org.ozim.db.internal.storage.publication;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.ozim.db.api.integrity.IntegrityMode;

/**
 * One immutable version-1 checkpoint generation.
 *
 * <pre>
 * header[112]
 * content blocks
 * sha256[32]
 * signature_length u32
 * signature_bytes[signature_length]
 * </pre>
 *
 * <p>The header CRC covers every preceding header byte. The trailer SHA-256
 * covers the header and the ordered content blocks. The signature envelope is
 * supplied opaquely by the caller and is mandatory only in signed mode; this
 * package frames it and never interprets it.</p>
 */
public final class Checkpoint {

    /** The exact checkpoint header length in bytes. */
    public static final int HEADER_LENGTH = PublicationFormat.CHECKPOINT_HEADER_LENGTH;

    /** The trailer SHA-256 length in bytes. */
    public static final int TRAILER_DIGEST_LENGTH = PublicationFormat.SHA256_LENGTH;

    /** The trailer signature-length field length in bytes. */
    public static final int SIGNATURE_LENGTH_FIELD_LENGTH = PublicationFormat.SIGNATURE_LENGTH_FIELD_LENGTH;

    private static final String DEFAULT_ARTIFACT = PublicationNames.CHECKPOINTS + "/checkpoint";

    /**
     * Supplies the signature envelope of the signed prefix.
     *
     * <p>The signed prefix is the exact checkpoint bytes through the trailing
     * SHA-256. The returned envelope is stored opaquely.</p>
     */
    @FunctionalInterface
    public interface Signer {

        /**
         * Signs the exact signed prefix.
         *
         * @param signedPrefix the checkpoint bytes through the trailing SHA-256
         * @return the complete signature envelope, empty outside signed mode
         */
        byte[] sign(byte[] signedPrefix);
    }

    /**
     * Returns the signer of an unsigned checkpoint.
     *
     * @return a signer that returns no envelope bytes
     */
    public static Signer unsigned() {
        return signedPrefix -> new byte[0];
    }

    /**
     * The fixed header of one checkpoint.
     *
     * @param databaseUuid the database identity
     * @param sequence the checkpoint generation sequence, at least {@code 1}
     * @param transactionId the latest committed transaction identity, {@code 0} at genesis
     * @param capturedAt the frozen capture instant
     * @param integrityMode the integrity mode
     * @param schemaCount the total retained descriptor count
     * @param indexCount the total current index-definition count
     * @param objectCount the total live-object count
     * @param oidHighWater the greatest ever committed OID, {@code 0} at genesis; a State Restore import
     *        checkpoint may carry the source target's floor above this database's own committed greatest
     * @param indexHighWater the greatest ever committed Index ID, {@code 0} at genesis; a State Restore
     *        import checkpoint may carry the source target's floor likewise
     * @param transactionHighWater the greatest reserved, committed, or aborted transaction identity
     */
    public record Header(
            UUID databaseUuid,
            long sequence,
            long transactionId,
            Instant capturedAt,
            IntegrityMode integrityMode,
            long schemaCount,
            long indexCount,
            long objectCount,
            long oidHighWater,
            long indexHighWater,
            long transactionHighWater) {

        /**
         * Validates the header invariants.
         *
         * @throws IllegalArgumentException when a required value is null or a count is outside its range
         * @throws PublicationException with {@code HIGH_WATER_MISMATCH} when the committed identity exceeds the
         *     transaction high-water
         */
        public Header {
            if (databaseUuid == null || capturedAt == null || integrityMode == null) {
                throw new IllegalArgumentException("The database identity, capture instant, and mode are required");
            }
            if (sequence < 1) {
                throw new IllegalArgumentException("A checkpoint sequence is positive");
            }
            if (transactionId < 0) {
                throw new IllegalArgumentException("A transaction identity cannot be negative");
            }
            requireCount("schema count", schemaCount);
            requireCount("index count", indexCount);
            requireCount("object count", objectCount);
            if (oidHighWater < 0 || indexHighWater < 0 || transactionHighWater < 0) {
                throw new IllegalArgumentException("A high-water mark cannot be negative");
            }
            if (transactionHighWater < transactionId) {
                throw new PublicationException(
                        PublicationFailure.HIGH_WATER_MISMATCH,
                        "The committed transaction identity exceeds the transaction high-water",
                        new PublicationDetail(null, null, sequence, transactionId + "", transactionHighWater + ""));
            }
        }

        private static void requireCount(String label, long value) {
            if (value < 0 || value > PublicationFormat.U32_MAXIMUM) {
                throw new IllegalArgumentException(
                        "The " + label + " is in 0.." + PublicationFormat.U32_MAXIMUM + " but was " + value);
            }
        }
    }

    private final byte[] encoded;
    private final Header header;
    private final List<CheckpointBlock.Frame> blocks;
    private final byte[] digest;
    private final byte[] signature;

    private Checkpoint(byte[] encoded, Header header, List<CheckpointBlock.Frame> blocks, byte[] digest, byte[] signature) {
        this.encoded = encoded;
        this.header = header;
        this.blocks = List.copyOf(blocks);
        this.digest = digest;
        this.signature = signature;
    }

    /**
     * Builds the genesis checkpoint at transaction {@code 0} and sequence {@code 1}.
     *
     * <p>The checkpoint is exactly the 112-byte version-1 header, one zero-entry
     * schema, index-definition, and object block, the trailer SHA-256, and the
     * mode-correct signature.</p>
     *
     * @param databaseUuid the database identity
     * @param integrityMode the fixed integrity mode
     * @param capturedAt the frozen capture instant
     * @param signer the signature-envelope supplier, {@link #unsigned()} outside signed mode
     * @return the encoded genesis checkpoint
     * @throws IllegalArgumentException when an argument is null or the mode is inconsistent with the signer
     * @throws PublicationException when the signature rules are violated
     */
    public static Checkpoint genesis(
            UUID databaseUuid, IntegrityMode integrityMode, Instant capturedAt, Signer signer) {
        Header header = new Header(databaseUuid, 1L, 0L, capturedAt, integrityMode, 0L, 0L, 0L, 0L, 0L, 0L);
        List<CheckpointBlock.Frame> blocks = List.of(
                CheckpointBlock.Frame.empty(CheckpointBlock.TYPE_SCHEMA),
                CheckpointBlock.Frame.empty(CheckpointBlock.TYPE_INDEX_DEFINITION),
                CheckpointBlock.Frame.empty(CheckpointBlock.TYPE_OBJECT));
        return encode(header, blocks, signer);
    }

    /**
     * Builds one immutable checkpoint from a frozen header and ordered blocks.
     *
     * @param header the frozen capture metadata
     * @param blocks the complete ordered content blocks
     * @param signer the pinned signature-envelope supplier
     * @return the encoded checkpoint
     * @throws IllegalArgumentException when an argument is null
     * @throws PublicationException when the signature rules are violated
     */
    public static Checkpoint capture(Header header, List<CheckpointBlock.Frame> blocks, Signer signer) {
        return encode(header, blocks, signer);
    }

    /**
     * Decodes and validates one complete checkpoint.
     *
     * @param encoded the encoded checkpoint
     * @return the decoded checkpoint
     * @throws IllegalArgumentException when the input is null
     * @throws PublicationException when the artifact is not a valid version-1 checkpoint
     */
    public static Checkpoint decode(byte[] encoded) {
        return decode(encoded, DEFAULT_ARTIFACT);
    }

    /**
     * Decodes and validates one complete checkpoint under an artifact name.
     *
     * @param encoded the encoded checkpoint
     * @param artifact the database-relative artifact name used in failures
     * @return the decoded checkpoint
     * @throws IllegalArgumentException when an argument is null
     * @throws PublicationException when the artifact is not a valid version-1 checkpoint
     */
    public static Checkpoint decode(byte[] encoded, String artifact) {
        Objects.requireNonNull(encoded, "Encoded checkpoint cannot be null");
        Objects.requireNonNull(artifact, "Artifact cannot be null");
        int minimum = HEADER_LENGTH + TRAILER_DIGEST_LENGTH + SIGNATURE_LENGTH_FIELD_LENGTH;
        if (encoded.length < minimum) {
            throw invalid(artifact, 0L, "at least " + minimum + " bytes", encoded.length + " bytes",
                    "A checkpoint is shorter than its header and empty trailer");
        }
        if (!Arrays.equals(PublicationFormat.MAGIC, Arrays.copyOfRange(encoded, 0, PublicationFormat.MAGIC.length))) {
            throw invalid(artifact, 0L, "magic OZIMDB\\r\\n", "other bytes", "The artifact is not a checkpoint");
        }
        ByteReader reader = new ByteReader(encoded, 0, HEADER_LENGTH, artifact);
        int crcOffset = HEADER_LENGTH - 4;
        int expectedCrc = Crc32c.of(encoded, 0, crcOffset);
        int actualCrc = Crc32c.trailing(Arrays.copyOfRange(encoded, 0, HEADER_LENGTH), HEADER_LENGTH);
        if (expectedCrc != actualCrc) {
            throw new PublicationException(
                    PublicationFailure.CRC_MISMATCH,
                    "The checkpoint header CRC does not cover every preceding header byte",
                    new PublicationDetail(
                            artifact, (long) crcOffset, null, Integer.toHexString(expectedCrc), Integer.toHexString(actualCrc)));
        }
        reader.skip(PublicationFormat.MAGIC.length);
        int major = reader.u8();
        int minor = reader.u8();
        if (major != PublicationFormat.MAJOR || minor != PublicationFormat.MINOR) {
            throw new PublicationException(
                    PublicationFailure.UNSUPPORTED_VERSION,
                    "Unsupported checkpoint version " + major + "." + minor,
                    new PublicationDetail(artifact, 8L, null, "1.0", major + "." + minor));
        }
        int flags = reader.u16();
        if (flags != 0) {
            throw invalid(artifact, 10L, "0", Integer.toHexString(flags), "Version-1 checkpoint flags are zero");
        }
        long headerLength = reader.u32();
        if (headerLength != HEADER_LENGTH) {
            throw invalid(artifact, 12L, Integer.toString(HEADER_LENGTH), Long.toString(headerLength),
                    "The checkpoint header length is 112");
        }
        UUID databaseUuid = new UUID(reader.u64(), reader.u64());
        long sequence = reader.u64();
        long transactionId = reader.u64();
        long epochSeconds = reader.i64();
        long nanoseconds = reader.u32();
        requireNanoseconds(artifact, 56L, nanoseconds);
        int modeId = reader.u8();
        int reservedFirst = reader.u8();
        int reservedSecond = reader.u8();
        int reservedThird = reader.u8();
        if (reservedFirst != 0 || reservedSecond != 0 || reservedThird != 0) {
            throw invalid(artifact, 61L, "0,0,0", reservedFirst + "," + reservedSecond + "," + reservedThird,
                    "The reserved header bytes are zero");
        }
        long schemaCount = reader.u32();
        long indexCount = reader.u32();
        long objectCount = reader.u32();
        long oidHighWater = reader.u64();
        long indexHighWater = reader.u64();
        long transactionHighWater = reader.u64();
        long contentLength = reader.u64();
        if (contentLength < 0 || contentLength > encoded.length - minimum) {
            throw invalid(artifact, 100L, "a length within the artifact", Long.toString(contentLength),
                    "The checkpoint content length is outside the artifact");
        }
        IntegrityMode integrityMode = PublicationFormat.modeOf(modeId, artifact, 60L);
        if (sequence < 1) {
            throw invalid(artifact, 32L, "a positive sequence", Long.toString(sequence),
                    "Checkpoint sequences are positive");
        }
        if (transactionHighWater < transactionId) {
            throw new PublicationException(
                    PublicationFailure.HIGH_WATER_MISMATCH,
                    "The committed transaction identity exceeds the transaction high-water",
                    new PublicationDetail(
                            artifact, 92L, sequence, Long.toString(transactionId), Long.toString(transactionHighWater)));
        }
        int contentEnd = (int) ((long) HEADER_LENGTH + contentLength);
        List<CheckpointBlock.Frame> blocks = new ArrayList<>();
        int position = HEADER_LENGTH;
        while (position < contentEnd) {
            CheckpointBlock.Frame frame = CheckpointBlock.decode(encoded, position, contentEnd, artifact);
            blocks.add(frame);
            position = nextBlockOffset(encoded, position, contentEnd, artifact);
        }
        if (position != contentEnd) {
            throw invalid(artifact, (long) position, "the content boundary", Integer.toString(contentEnd),
                    "The blocks do not cover content_length exactly");
        }
        byte[] digest = Arrays.copyOfRange(encoded, contentEnd, contentEnd + TRAILER_DIGEST_LENGTH);
        byte[] expectedDigest = PublicationBytes.sha256(encoded, 0, contentEnd);
        if (!Arrays.equals(expectedDigest, digest)) {
            throw new PublicationException(
                    PublicationFailure.DIGEST_MISMATCH,
                    "The checkpoint trailer SHA-256 does not cover its header and blocks",
                    new PublicationDetail(
                            artifact,
                            (long) contentEnd,
                            sequence,
                            PublicationBytes.hex(expectedDigest),
                            PublicationBytes.hex(digest)));
        }
        int signatureLengthOffset = contentEnd + TRAILER_DIGEST_LENGTH;
        long declaredSignatureLength = u32(encoded, signatureLengthOffset, artifact, signatureLengthOffset);
        if (declaredSignatureLength < 0
                || declaredSignatureLength > Integer.MAX_VALUE
                || signatureLengthOffset + SIGNATURE_LENGTH_FIELD_LENGTH + declaredSignatureLength != encoded.length) {
            throw invalid(artifact, (long) signatureLengthOffset, "the remaining artifact length",
                    Long.toString(declaredSignatureLength), "The signature length consumes the artifact exactly");
        }
        int signatureLength = (int) declaredSignatureLength;
        if (integrityMode == IntegrityMode.SIGNED_HASH_CHAIN && signatureLength == 0) {
            throw invalid(artifact, (long) signatureLengthOffset, "a signature envelope", "0",
                    "Signed mode requires a checkpoint signature");
        }
        if (integrityMode != IntegrityMode.SIGNED_HASH_CHAIN && signatureLength != 0) {
            throw invalid(artifact, (long) signatureLengthOffset, "0", Integer.toString(signatureLength),
                    "Outside signed mode the checkpoint signature length is zero");
        }
        Header header = new Header(
                databaseUuid,
                sequence,
                transactionId,
                Instant.ofEpochSecond(epochSeconds, nanoseconds),
                integrityMode,
                schemaCount,
                indexCount,
                objectCount,
                oidHighWater,
                indexHighWater,
                transactionHighWater);
        byte[] signature = Arrays.copyOfRange(
                encoded, signatureLengthOffset + SIGNATURE_LENGTH_FIELD_LENGTH, encoded.length);
        return new Checkpoint(encoded.clone(), header, blocks, digest, signature);
    }

    /**
     * Returns the fixed header.
     *
     * @return the header
     */
    public Header header() {
        return header;
    }

    /**
     * Returns the ordered content blocks.
     *
     * @return the immutable block list
     */
    public List<CheckpointBlock.Frame> blocks() {
        return blocks;
    }

    /**
     * Returns the trailer SHA-256.
     *
     * @return a copy of the 32-byte digest
     */
    public byte[] digest() {
        return digest.clone();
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
     * Returns the exact signed prefix, ending after the trailer SHA-256.
     *
     * @return a copy of the bytes through the trailer digest
     */
    public byte[] signedPrefix() {
        return Arrays.copyOfRange(
                encoded, 0, encoded.length - SIGNATURE_LENGTH_FIELD_LENGTH - signature.length);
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

    private static Checkpoint encode(Header header, List<CheckpointBlock.Frame> blocks, Signer signer) {
        Objects.requireNonNull(header, "Header cannot be null");
        Objects.requireNonNull(blocks, "Blocks cannot be null");
        Objects.requireNonNull(signer, "Signer cannot be null");
        ByteWriter contentWriter = new ByteWriter();
        for (CheckpointBlock.Frame block : blocks) {
            contentWriter.raw(CheckpointBlock.encode(block));
        }
        byte[] content = contentWriter.toByteArray();
        ByteWriter headerWriter = new ByteWriter(HEADER_LENGTH).raw(PublicationFormat.MAGIC)
                .u8(PublicationFormat.MAJOR)
                .u8(PublicationFormat.MINOR)
                .u16(0)
                .u32(HEADER_LENGTH)
                .uuid(header.databaseUuid())
                .u64(header.sequence())
                .u64(header.transactionId())
                .i64(header.capturedAt().getEpochSecond())
                .u32(header.capturedAt().getNano())
                .u8(PublicationFormat.modeId(header.integrityMode()))
                .u8(0)
                .u8(0)
                .u8(0)
                .u32(header.schemaCount())
                .u32(header.indexCount())
                .u32(header.objectCount())
                .u64(header.oidHighWater())
                .u64(header.indexHighWater())
                .u64(header.transactionHighWater())
                .u64(content.length);
        byte[] withoutCrc = headerWriter.toByteArray();
        int crc = Crc32c.of(withoutCrc, 0, withoutCrc.length);
        byte[] headerBytes = new ByteWriter(HEADER_LENGTH)
                .raw(withoutCrc)
                .u32(Integer.toUnsignedLong(crc))
                .toByteArray();
        byte[] prefix = PublicationBytes.concat(headerBytes, content);
        byte[] digest = PublicationBytes.sha256(prefix, 0, prefix.length);
        byte[] signedPrefix = PublicationBytes.concat(prefix, digest);
        byte[] signature = signer.sign(signedPrefix.clone());
        if (signature == null) {
            throw new PublicationException(PublicationFailure.INVALID_FIELD, "A signer returned no envelope bytes");
        }
        requireSignatureMode(header.integrityMode(), signature.length, null, header.sequence());
        byte[] encoded = PublicationBytes.concat(
                signedPrefix, PublicationBytes.u32(signature.length), signature);
        return new Checkpoint(encoded, header, blocks, digest, signature);
    }

    private static int nextBlockOffset(byte[] encoded, int offset, int end, String artifact) {
        long declared = u32(encoded, offset + 4, artifact, offset + 4L);
        if (declared < CheckpointBlock.MINIMUM_LENGTH || declared > end - offset) {
            throw invalid(artifact, (long) offset, "12.." + (end - offset), Long.toString(declared),
                    "A checkpoint block length is outside the content");
        }
        return offset + (int) declared;
    }

    static void requireSignatureMode(IntegrityMode mode, int signatureLength, String artifact, long sequence) {
        if (mode == IntegrityMode.SIGNED_HASH_CHAIN && signatureLength == 0) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "Signed mode requires a signature envelope",
                    new PublicationDetail(artifact, null, sequence, "a signature envelope", "0"));
        }
        if (mode != IntegrityMode.SIGNED_HASH_CHAIN && signatureLength != 0) {
            throw new PublicationException(
                    PublicationFailure.INVALID_FIELD,
                    "Outside signed mode the signature length is zero",
                    new PublicationDetail(artifact, null, sequence, "0", Integer.toString(signatureLength)));
        }
    }

    static void requireNanoseconds(String artifact, long offset, long nanoseconds) {
        if (nanoseconds < 0 || nanoseconds > 999_999_999L) {
            throw invalid(artifact, offset, "0..999999999", Long.toString(nanoseconds),
                    "A timestamp nanosecond value is in range");
        }
    }

    private static long u32(byte[] bytes, int offset, String artifact, long reportedOffset) {
        if (offset < 0 || offset + 4 > bytes.length) {
            throw invalid(artifact, reportedOffset, "four bytes", Integer.toString(bytes.length),
                    "A u32 field is outside the artifact");
        }
        return ((long) (bytes[offset] & 0xFF) << 24)
                | ((long) (bytes[offset + 1] & 0xFF) << 16)
                | ((long) (bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF);
    }

    private static PublicationException invalid(
            String artifact, Long offset, String expected, String actual, String message) {
        return new PublicationException(
                PublicationFailure.INVALID_FIELD,
                message,
                new PublicationDetail(artifact, offset, null, expected, actual));
    }

}
