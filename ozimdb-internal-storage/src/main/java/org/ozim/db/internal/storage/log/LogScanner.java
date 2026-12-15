package org.ozim.db.internal.storage.log;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.ozim.db.api.integrity.IntegrityMode;

/**
 * The strictly read-only validating scan of a mutation log.
 *
 * <p>The scan walks contiguous segments by ascending sequence, validates every
 * header and frame, drives the BEGIN/mutation/terminal state machine, checks
 * the canonical mutation order and the commit binding, and derives the
 * high-water marks. It never writes, truncates, or renames anything. Segment
 * bytes are read through the durable-storage seam, so a read failure is the
 * environmental {@code IO_ERROR}, never a fabricated corruption finding.</p>
 */
final class LogScanner {

    private final MutationLogConfig config;
    private final List<LogRecord> records = new ArrayList<>();

    private long transactionHighWater;
    private long committedTransactionId;
    private long oidHighWater;
    private long indexHighWater;
    private long committedTransactions;
    private long mutationRecords;

    private boolean reserved;
    private long currentTransactionId;
    private long transactionsBegun;
    private boolean currentImport;
    private final java.util.Set<Long> currentSchemaClasses = new java.util.HashSet<>();
    private int mutationCount;
    private MessageDigest digest;
    private MutationRecord.Ordering lastOrdering;
    private long maximumOid;
    private long maximumIndexId;

    private TailState tailState = TailState.CLEAN;
    private long activeSequence;
    private long activeLength;
    private long activeCompleteLength;
    private long completedSegments;

    private LogScanner(MutationLogConfig config) {
        this.config = config;
    }

    /**
     * Scans a mutation log.
     *
     * @param config the log configuration
     * @return the scan result
     */
    static LogScan scan(MutationLogConfig config) {
        return new LogScanner(config).run();
    }

    private LogScan run() {
        try {
            return scanInternal();
        } catch (MutationLogException failure) {
            throw new MutationLogException(
                    failure.failure(),
                    failure.getMessage(),
                    failure.detail(),
                    failure.getCause(),
                    snapshot());
        }
    }

    private LogScan snapshot() {
        LogScan.UnresolvedTransaction unresolved = reserved && digest != null
                ? new LogScan.UnresolvedTransaction(currentTransactionId, mutationCount, digest.digest())
                : null;
        return new LogScan(
                records,
                new HighWaterMarks(transactionHighWater, committedTransactionId, oidHighWater, indexHighWater),
                activeSequence,
                activeLength,
                activeCompleteLength,
                tailState,
                unresolved,
                committedTransactions,
                mutationRecords,
                completedSegments);
    }

    private LogScan scanInternal() {
        List<Path> files = listSegments();
        if (files.isEmpty()) {
            return LogScan.empty();
        }

        long expectedSequence = 1;
        for (int index = 0; index < files.size(); index++) {
            Path file = files.get(index);
            long sequence = SegmentLayout.sequenceOf(file).orElseThrow();
            if (sequence != expectedSequence) {
                throw new MutationLogException(
                        MutationLogFailure.CORRUPTION,
                        "Segment sequences are not contiguous from 1",
                        new CorruptionDetail(
                                SegmentLayout.relativeName(sequence), null, sequence, null, null,
                                Long.toString(expectedSequence), Long.toString(sequence)),
                        null);
            }
            boolean isFinal = index == files.size() - 1;
            byte[] content = read(file, sequence);
            decodeHeader(content, sequence);
            activeSequence = sequence;
            activeLength = content.length;
            activeCompleteLength = content.length;
            scanSegment(content, sequence, isFinal);
            completedSegments++;
            expectedSequence = sequence + 1;
        }

        if (reserved) {
            if (tailState != TailState.PARTIAL_FINAL_FRAME) {
                tailState = TailState.UNTERMINATED_TRANSACTION;
            }
        }
        LogScan.UnresolvedTransaction unresolved = reserved
                ? new LogScan.UnresolvedTransaction(currentTransactionId, mutationCount, digest.digest())
                : null;
        return new LogScan(
                records,
                new HighWaterMarks(transactionHighWater, committedTransactionId, oidHighWater, indexHighWater),
                activeSequence,
                activeLength,
                activeCompleteLength,
                tailState,
                unresolved,
                committedTransactions,
                mutationRecords,
                completedSegments);
    }

    private List<Path> listSegments() {
        Path directory = config.mutationsDirectory();
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.filter(Files::isRegularFile)
                    .filter(path -> SegmentLayout.sequenceOf(path).isPresent())
                    .sorted(Comparator.comparingLong(path -> SegmentLayout.sequenceOf(path).orElseThrow()))
                    .toList();
        } catch (IOException exception) {
            throw new MutationLogException(
                    MutationLogFailure.IO_ERROR,
                    "Cannot list the mutation segments in " + directory,
                    null,
                    exception);
        }
    }

    private byte[] read(Path file, long sequence) {
        try {
            return config.storage().read(file);
        } catch (IOException exception) {
            throw new MutationLogException(
                    MutationLogFailure.IO_ERROR,
                    "Cannot read segment " + SegmentLayout.relativeName(sequence),
                    new CorruptionDetail(SegmentLayout.relativeName(sequence), null, sequence, null, null, null, null),
                    exception);
        }
    }

    private void decodeHeader(byte[] content, long sequence) {
        if (content.length < StorageFormat.SEGMENT_HEADER_LENGTH) {
            throw corrupt(
                    MutationLogFailure.CORRUPTION,
                    sequence,
                    0L,
                    null,
                    "at least " + StorageFormat.SEGMENT_HEADER_LENGTH + " header bytes",
                    Integer.toString(content.length),
                    "A segment is shorter than its header");
        }
        long expectedPrevious = sequence == 1 ? 0L : sequence - 1;
        SegmentHeader.decode(
                Frame.slice(content, 0, StorageFormat.SEGMENT_HEADER_LENGTH),
                SegmentLayout.relativeName(sequence),
                sequence,
                expectedPrevious,
                config.databaseUuid(),
                config.integrityModeId());
    }

    private void scanSegment(byte[] content, long segmentSequence, boolean isFinal) {
        int position = StorageFormat.SEGMENT_HEADER_LENGTH;
        while (position < content.length) {
            int remaining = content.length - position;
            if (remaining < 4) {
                if (isTrailingZeroRegion(content, position)) {
                    throw trailingZeroCorrupt(segmentSequence, position);
                }
                endSegment(segmentSequence, position, isFinal, "fewer than four frame-length bytes");
                return;
            }
            long declared = u32At(content, position);
            if (declared < StorageFormat.MIN_FRAME_LENGTH) {
                if (declared == 0 && isTrailingZeroRegion(content, position)) {
                    throw trailingZeroCorrupt(segmentSequence, position);
                }
                throw corrupt(
                        MutationLogFailure.INVALID_FRAME,
                        segmentSequence,
                        (long) position,
                        null,
                        "at least " + StorageFormat.MIN_FRAME_LENGTH,
                        Long.toString(declared),
                        "A frame is shorter than the minimum frame");
            }
            if (declared > config.maxFrameLengthBytes()) {
                throw corrupt(
                        MutationLogFailure.INVALID_FRAME,
                        segmentSequence,
                        (long) position,
                        null,
                        "at most " + config.maxFrameLengthBytes(),
                        Long.toString(declared),
                        "A frame exceeds the configured maximum frame length");
            }
            if (declared > remaining) {
                endSegment(segmentSequence, position, isFinal, "a short incomplete frame");
                return;
            }
            int frameLength = (int) declared;
            int expectedCrc = Crc32c.of(content, position, frameLength - StorageFormat.FRAME_CRC_LENGTH);
            int actualCrc = trailingCrc(content, position + frameLength);
            if (expectedCrc != actualCrc) {
                throw new MutationLogException(
                        MutationLogFailure.CRC_MISMATCH,
                        "A complete frame CRC does not match its coverage",
                        new CorruptionDetail(
                                SegmentLayout.relativeName(segmentSequence),
                                (long) position,
                                segmentSequence,
                                u16At(content, position + 4),
                                u64At(content, position + 8),
                                Integer.toHexString(expectedCrc),
                                Integer.toHexString(actualCrc)),
                        null);
            }
            decodeFrame(content, segmentSequence, position, frameLength);
            position += frameLength;
        }
    }

    private void endSegment(long segmentSequence, int position, boolean isFinal, String reason) {
        if (!isFinal) {
            throw corrupt(
                    MutationLogFailure.CORRUPTION,
                    segmentSequence,
                    (long) position,
                    null,
                    "a complete frame boundary",
                    "a short fragment",
                    "An interior segment ends in " + reason);
        }
        activeCompleteLength = position;
        tailState = TailState.PARTIAL_FINAL_FRAME;
    }

    private void decodeFrame(byte[] content, long segmentSequence, int position, int frameLength) {
        int typeId = u16At(content, position + 4);
        int flags = u16At(content, position + 6);
        long transactionId = u64At(content, position + 8);
        byte[] frame = Frame.slice(content, position, frameLength);
        byte[] payload = Frame.slice(
                content,
                position + StorageFormat.FRAME_HEADER_LENGTH,
                frameLength - StorageFormat.FRAME_HEADER_LENGTH - StorageFormat.FRAME_CRC_LENGTH);
        CorruptionDetail detail = new CorruptionDetail(
                SegmentLayout.relativeName(segmentSequence),
                (long) position,
                segmentSequence,
                typeId,
                transactionId,
                null,
                null);
        RecordType type = RecordType.ofId(typeId);
        if (type == null) {
            if ((flags & StorageFormat.FLAG_SKIPPABLE_OPTIONAL) == 0) {
                throw new MutationLogException(
                        MutationLogFailure.UNKNOWN_CORE_RECORD,
                        "An unknown record type without the skippable flag is fatal",
                        new CorruptionDetail(
                                detail.artifact(), detail.byteOffset(), detail.segmentSequence(),
                                detail.recordTypeId(), detail.transactionId(),
                                "a version-1 core record type", Integer.toString(typeId)),
                        null);
            }
            if ((flags & ~StorageFormat.FLAG_SKIPPABLE_OPTIONAL) != 0) {
                throw new MutationLogException(
                        MutationLogFailure.INVALID_FRAME,
                        "A skippable record sets no flag bit other than the skippable flag",
                        new CorruptionDetail(
                                detail.artifact(), detail.byteOffset(), detail.segmentSequence(),
                                detail.recordTypeId(), detail.transactionId(),
                                Integer.toHexString(StorageFormat.FLAG_SKIPPABLE_OPTIONAL),
                                Integer.toHexString(flags)),
                        null);
            }
            if (reserved) {
                throw boundary(detail, "a skippable record outside a reservation",
                        "an unknown record inside a reservation",
                        "A skippable record inside a reservation would make the commit binding ambiguous");
            }
            return;
        }
        if (flags != 0) {
            throw new MutationLogException(
                    MutationLogFailure.INVALID_FRAME,
                    "A version-1 core record carries zero flags",
                    new CorruptionDetail(
                            detail.artifact(), detail.byteOffset(), detail.segmentSequence(),
                            detail.recordTypeId(), detail.transactionId(), "0", Integer.toHexString(flags)),
                    null);
        }
        interpret(type, flags, transactionId, payload, frame, detail);
    }

    private void interpret(
            RecordType type,
            int flags,
            long transactionId,
            byte[] payload,
            byte[] frame,
            CorruptionDetail detail) {
        switch (type) {
            case TRANSACTION_BEGIN -> {
                if (reserved) {
                    throw boundary(detail, "no open reservation", "a nested TRANSACTION_BEGIN",
                            "A TRANSACTION_BEGIN may not appear inside an open reservation");
                }
                if (transactionId <= 0) {
                    throw boundary(detail, "a positive transaction identity", Long.toString(transactionId),
                            "A reservation carries a positive transaction identity");
                }
                if (transactionId <= transactionHighWater) {
                    throw boundary(
                            detail,
                            "a transaction identity greater than " + transactionHighWater,
                            Long.toString(transactionId),
                            "Transaction identities increase monotonically across the whole log");
                }
                requirePayloadPrefix(payload, detail);
                if (payload.length != StorageFormat.PAYLOAD_PREFIX_LENGTH) {
                    throw boundary(detail, Long.toString(StorageFormat.PAYLOAD_PREFIX_LENGTH),
                            Integer.toString(payload.length),
                            "A TRANSACTION_BEGIN payload carries only the version prefix");
                }
                reserved = true;
                currentTransactionId = transactionId;
                // The multi-define shape is identifiable without a format
                // change as the first transaction of the scanned log carrying
                // identity 1: exactly the State Restore import transaction of
                // a fresh database. A crafted log mimicking that shape is a
                // restore-shaped log by construction; every later transaction
                // is held to one SCHEMA_DEFINE per Class ID.
                currentImport = transactionsBegun == 0 && transactionId == 1;
                transactionsBegun++;
                currentSchemaClasses.clear();
                mutationCount = 0;
                digest = newDigest();
                lastOrdering = null;
                maximumOid = 0;
                maximumIndexId = 0;
                transactionHighWater = Math.max(transactionHighWater, transactionId);
                record(type, flags, transactionId, payload, detail);
            }
            case SCHEMA_DEFINE, INDEX_DEFINE, INDEX_DROP, OBJECT_PUT, OBJECT_DELETE -> {
                requireReserved(detail, type);
                requirePayloadPrefix(payload, detail);
                MutationRecord.Ordering ordering = decodeMutation(type, payload, detail);
                if (lastOrdering != null && ordering.compareTo(lastOrdering) <= 0) {
                    throw new MutationLogException(
                            MutationLogFailure.ORDERING_VIOLATION,
                            "Mutation records are not in canonical ascending order",
                            detail,
                            null);
                }
                if (type == RecordType.SCHEMA_DEFINE
                        && !currentImport
                        && !currentSchemaClasses.add(ordering.id())) {
                    throw new MutationLogException(
                            MutationLogFailure.ORDERING_VIOLATION,
                            "A transaction other than the first publishes at most one SCHEMA_DEFINE "
                                    + "per Class ID; several ascending defines for one Class ID are "
                                    + "the State Restore import shape only",
                            detail,
                            null);
                }
                lastOrdering = ordering;
                digest.update(frame);
                mutationCount++;
                mutationRecords++;
                record(type, flags, transactionId, payload, detail);
            }
            case COMMIT -> {
                requireReserved(detail, type);
                decodeCommit(payload, detail);
                reserved = false;
                committedTransactionId = Math.max(committedTransactionId, currentTransactionId);
                transactionHighWater = Math.max(transactionHighWater, currentTransactionId);
                oidHighWater = Math.max(oidHighWater, maximumOid);
                indexHighWater = Math.max(indexHighWater, maximumIndexId);
                committedTransactions++;
                record(type, flags, transactionId, payload, detail);
            }
            case ABORT -> {
                requireReserved(detail, type);
                decodeAbort(payload, detail);
                reserved = false;
                transactionHighWater = Math.max(transactionHighWater, currentTransactionId);
                record(type, flags, transactionId, payload, detail);
            }
            default -> throw new MutationLogException(
                    MutationLogFailure.UNKNOWN_CORE_RECORD, "Unhandled record type " + type, detail, null);
        }
    }

    private MutationRecord.Ordering decodeMutation(RecordType type, byte[] payload, CorruptionDetail detail) {
        Reader reader = new Reader(payload);
        reader.skip(StorageFormat.PAYLOAD_PREFIX_LENGTH);
        switch (type) {
            case SCHEMA_DEFINE -> {
                long classId = reader.u64();
                long schemaVersion = reader.u32();
                if (classId <= 0 || schemaVersion <= 0 || schemaVersion > Integer.MAX_VALUE) {
                    throw boundary(detail, "a positive Class ID and schema version",
                            classId + "/" + schemaVersion, "A schema define identity is positive");
                }
                return new MutationRecord.Ordering(MutationRecord.ORDER_SCHEMA_DEFINE, classId, (int) schemaVersion);
            }
            case INDEX_DEFINE, INDEX_DROP -> {
                long indexId = reader.u64();
                if (indexId <= 0) {
                    throw boundary(detail, "a positive Index ID", Long.toString(indexId),
                            "An index identity is positive");
                }
                int orderClass = type == RecordType.INDEX_DROP
                        ? MutationRecord.ORDER_INDEX_DROP
                        : MutationRecord.ORDER_INDEX_DEFINE;
                if (type == RecordType.INDEX_DEFINE) {
                    maximumIndexId = Math.max(maximumIndexId, indexId);
                }
                return new MutationRecord.Ordering(orderClass, indexId, 0);
            }
            case OBJECT_PUT -> {
                long oid = reader.u64();
                long classId = reader.u64();
                long schemaVersion = reader.u32();
                long fieldCount = reader.u32();
                requireObjectIdentity(detail, oid, classId, schemaVersion, fieldCount);
                maximumOid = Math.max(maximumOid, oid);
                return new MutationRecord.Ordering(MutationRecord.ORDER_OBJECT, oid, 0);
            }
            case OBJECT_DELETE -> {
                long oid = reader.u64();
                long classId = reader.u64();
                long lastSchemaVersion = reader.u32();
                requireObjectIdentity(detail, oid, classId, lastSchemaVersion, 0);
                maximumOid = Math.max(maximumOid, oid);
                return new MutationRecord.Ordering(MutationRecord.ORDER_OBJECT, oid, 0);
            }
            default -> throw new MutationLogException(
                    MutationLogFailure.INVALID_FRAME, "Not a mutation record: " + type, detail, null);
        }
    }

    private void requireObjectIdentity(
            CorruptionDetail detail, long oid, long classId, long schemaVersion, long fieldCount) {
        if (oid <= 0 || classId <= 0 || schemaVersion <= 0 || schemaVersion > Integer.MAX_VALUE) {
            throw boundary(detail, "a positive OID, Class ID, and schema version",
                    oid + "/" + classId + "/" + schemaVersion, "An object identity is positive");
        }
        if (fieldCount > Integer.MAX_VALUE) {
            throw boundary(detail, "a field count within the addressable range", Long.toString(fieldCount),
                    "An object field count is within the addressable range");
        }
    }

    private void decodeCommit(byte[] payload, CorruptionDetail detail) {
        requirePayloadPrefix(payload, detail);
        Reader reader = new Reader(payload);
        reader.skip(StorageFormat.PAYLOAD_PREFIX_LENGTH);
        reader.i64();
        long nanoseconds = reader.u32();
        if (nanoseconds > 999_999_999) {
            throw boundary(detail, "0..999999999", Long.toString(nanoseconds), "Commit nanoseconds are in range");
        }
        long count = reader.u32();
        byte[] mutationDigest = reader.raw(32);
        long integrityLength = reader.u32();
        if (integrityLength > reader.remaining()) {
            throw new MutationLogException(
                    MutationLogFailure.INVALID_FRAME,
                    "A commit integrity length exceeds the remaining payload",
                    detail,
                    null);
        }
        byte[] integrity = reader.raw((int) integrityLength);
        if (reader.hasRemaining()) {
            throw new MutationLogException(MutationLogFailure.INVALID_FRAME, "A commit payload has trailing bytes", detail, null);
        }
        if (count == 0) {
            throw new MutationLogException(
                    MutationLogFailure.CORRUPTION,
                    "A committed transaction must carry at least one net mutation; an empty commit is aborted instead",
                    detail,
                    null);
        }
        if (count != mutationCount) {
            throw new MutationLogException(
                    MutationLogFailure.CORRUPTION,
                    "A commit mutation count does not match its mutation frames",
                    new CorruptionDetail(
                            detail.artifact(), detail.byteOffset(), detail.segmentSequence(), detail.recordTypeId(),
                            detail.transactionId(), Integer.toString(mutationCount), Long.toString(count)),
                    null);
        }
        if (!java.util.Arrays.equals(mutationDigest, digest.digest())) {
            throw new MutationLogException(
                    MutationLogFailure.CORRUPTION,
                    "A commit mutation digest does not bind its mutation frames",
                    new CorruptionDetail(
                            detail.artifact(), detail.byteOffset(), detail.segmentSequence(), detail.recordTypeId(),
                            detail.transactionId(), "matching digest", "differing digest"),
                    null);
        }
        if (config.integrityMode() == IntegrityMode.NONE && integrity.length != 0) {
            throw new MutationLogException(
                    MutationLogFailure.CORRUPTION,
                    "NONE mode forbids commit integrity extension bytes",
                    detail,
                    null);
        }
    }

    private void decodeAbort(byte[] payload, CorruptionDetail detail) {
        requirePayloadPrefix(payload, detail);
        Reader reader = new Reader(payload);
        reader.skip(StorageFormat.PAYLOAD_PREFIX_LENGTH);
        AbortReason reason = AbortReason.ofId(reader.u8());
        if (reason == null) {
            throw new MutationLogException(MutationLogFailure.CORRUPTION, "An abort reason is 1 or 2", detail, null);
        }
        int reservedByte = reader.u8();
        if (reservedByte != 0) {
            throw new MutationLogException(MutationLogFailure.CORRUPTION, "An abort reserved byte is zero", detail, null);
        }
        long count = reader.u32();
        byte[] mutationDigest = reader.raw(32);
        if (reader.hasRemaining()) {
            throw new MutationLogException(MutationLogFailure.INVALID_FRAME, "An abort payload has trailing bytes", detail, null);
        }
        if (count != mutationCount) {
            throw new MutationLogException(
                    MutationLogFailure.CORRUPTION,
                    "An abort mutation count does not match its retained mutation frames",
                    detail,
                    null);
        }
        if (!java.util.Arrays.equals(mutationDigest, digest.digest())) {
            throw new MutationLogException(
                    MutationLogFailure.CORRUPTION,
                    "An abort mutation digest does not bind its retained mutation frames",
                    detail,
                    null);
        }
    }

    private void requireReserved(CorruptionDetail detail, RecordType type) {
        if (!reserved) {
            throw boundary(detail, "an open TRANSACTION_BEGIN", "no open reservation",
                    "A " + type + " record appears without an open reservation");
        }
        if (detail.transactionId() != currentTransactionId) {
            throw boundary(detail, Long.toString(currentTransactionId), Long.toString(detail.transactionId()),
                    "A record inside a reservation carries the reserved transaction identity");
        }
    }

    private void requirePayloadPrefix(byte[] payload, CorruptionDetail detail) {
        Frame.requirePayloadPrefix(payload, detail);
    }

    private void record(RecordType type, int flags, long transactionId, byte[] payload, CorruptionDetail detail) {
        records.add(new LogRecord(
                type, flags, transactionId, payload, detail.segmentSequence(), detail.byteOffset()));
    }

    private MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new MutationLogException(MutationLogFailure.IO_ERROR, "The runtime provides no SHA-256", null, exception);
        }
    }

    private MutationLogException boundary(CorruptionDetail detail, String expected, String actual, String message) {
        return new MutationLogException(
                MutationLogFailure.TRANSACTION_BOUNDARY_ERROR,
                message,
                new CorruptionDetail(
                        detail.artifact(), detail.byteOffset(), detail.segmentSequence(), detail.recordTypeId(),
                        detail.transactionId(), expected, actual),
                null);
    }

    private MutationLogException corrupt(
            MutationLogFailure failure,
            long segmentSequence,
            Long byteOffset,
            Integer recordTypeId,
            String expected,
            String actual,
            String message) {
        return new MutationLogException(
                failure,
                message,
                new CorruptionDetail(
                        SegmentLayout.relativeName(segmentSequence), byteOffset, segmentSequence, recordTypeId,
                        null, expected, actual),
                null);
    }

    private MutationLogException trailingZeroCorrupt(long segmentSequence, int position) {
        return corrupt(
                MutationLogFailure.INVALID_FRAME,
                segmentSequence,
                (long) position,
                null,
                "a complete frame or a non-zero incomplete final frame",
                "a trailing zero region",
                "A segment ends in a trailing zero region, which version 1 never"
                        + " writes and never preallocates");
    }

    private static boolean isTrailingZeroRegion(byte[] content, int position) {
        for (int index = position; index < content.length; index++) {
            if (content[index] != 0) {
                return false;
            }
        }
        return true;
    }

    private static long u32At(byte[] bytes, int offset) {
        return ((long) (bytes[offset] & 0xFF) << 24)
                | ((long) (bytes[offset + 1] & 0xFF) << 16)
                | ((long) (bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF);
    }

    private static int u16At(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }

    private static long u64At(byte[] bytes, int offset) {
        long value = 0;
        for (int index = 0; index < 8; index++) {
            value = (value << 8) | (bytes[offset + index] & 0xFFL);
        }
        return value;
    }

    private static int trailingCrc(byte[] bytes, int end) {
        int offset = end - StorageFormat.FRAME_CRC_LENGTH;
        return (int) (((long) (bytes[offset] & 0xFF) << 24)
                | ((long) (bytes[offset + 1] & 0xFF) << 16)
                | ((long) (bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF));
    }
}
