package org.ozimdb.fixture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.internal.storage.seam.NioDurableStorage;
import org.ozim.db.internal.storage.log.CommitRequest;
import org.ozim.db.internal.storage.log.CorruptionDetail;
import org.ozim.db.internal.storage.log.LogScan;
import org.ozim.db.internal.storage.log.LogTransaction;
import org.ozim.db.internal.storage.log.MutationLog;
import org.ozim.db.internal.storage.log.MutationLogConfig;
import org.ozim.db.internal.storage.log.SegmentLayout;
import org.ozim.db.internal.storage.log.MutationLogException;

/**
 * The strictly read-only scan, tail classification, and corruption scenarios.
 */
final class ScanScenarios {

    private static final long SEGMENT_SIZE = 4096;
    private static final long NARROW_SEGMENT_SIZE = 124;

    private ScanScenarios() {
    }

    static void scan(Path directory) throws IOException {
        Path base = directory.resolve("clean");
        seed(base, SEGMENT_SIZE);
        String before = snapshot(base);
        LogScan result = MutationLog.inspect(LogFixture.config(
                base, IntegrityMode.NONE, new NioDurableStorage(), SEGMENT_SIZE));
        LogFixture.print("scan.tail", result.tailState());
        LogFixture.print("scan.commits", result.committedTransactionCount());
        LogFixture.print("scan.mutations", result.mutationRecordCount());
        LogFixture.print("scan.highWater", result.highWaterMarks().transactionHighWater());
        LogFixture.print("scan.committed", result.highWaterMarks().committedTransactionId());
        LogFixture.print("scan.oidHighWater", result.highWaterMarks().oidHighWater());
        LogFixture.print("scan.indexHighWater", result.highWaterMarks().indexHighWater());
        LogFixture.print("scan.segment", result.activeSegmentSequence());
        LogFixture.print("scan.records", result.records().size());
        LogFixture.print("scan.unchanged", before.equals(snapshot(base)));
    }

    static void tail(Path directory) throws IOException {
        Path unterminated = directory.resolve("unterminated");
        MutationLog unterminatedLog =
                LogFixture.open(unterminated, IntegrityMode.NONE, new NioDurableStorage(), SEGMENT_SIZE);
        LogTransaction unterminatedTransaction = unterminatedLog.begin();
        unterminatedTransaction.append(LogFixture.put(1, (byte) 0x01));
        // The scenario models a process death with an unresolved reservation, so the
        // log is deliberately not closed: close refuses to abandon a reservation.
        inspect("unterminated", unterminated);

        Path shortCommit = directory.resolve("short-commit");
        seed(shortCommit, SEGMENT_SIZE);
        truncateLast(shortCommit, 10);
        inspect("shortCommit", shortCommit);

        Path partialBegin = directory.resolve("partial-begin");
        seed(partialBegin, SEGMENT_SIZE);
        appendPartialBeginFrame(partialBegin);
        inspect("partialBegin", partialBegin);
    }

    static void corruptions(Path directory) throws IOException {
        Path flippedPayload = directory.resolve("flipped-payload");
        seed(flippedPayload, SEGMENT_SIZE);
        byte[] payloadBytes = firstSegment(flippedPayload);
        payloadBytes[100] ^= 0x01;
        writeSegment(flippedPayload, 0, payloadBytes);
        inspect("flippedPayload", flippedPayload);

        Path flippedCrc = directory.resolve("flipped-crc");
        seed(flippedCrc, SEGMENT_SIZE);
        byte[] crcBytes = firstSegment(flippedCrc);
        crcBytes[crcBytes.length - 1] ^= 0x01;
        writeSegment(flippedCrc, 0, crcBytes);
        inspect("flippedCrc", flippedCrc);

        Path reserved = directory.resolve("reserved");
        seed(reserved, SEGMENT_SIZE);
        byte[] reservedBytes = firstSegment(reserved);
        reservedBytes[33] = 0x01;
        Segments.refreshHeaderCrc(reservedBytes);
        writeSegment(reserved, 0, reservedBytes);
        inspect("reserved", reserved);

        Path unknownCore = directory.resolve("unknown-core");
        seed(unknownCore, SEGMENT_SIZE);
        appendPatchedFrame(unknownCore, 99, 0, null);
        inspect("unknownCore", unknownCore);

        Path unknownSkippable = directory.resolve("unknown-skippable");
        seed(unknownSkippable, SEGMENT_SIZE);
        appendPatchedFrame(unknownSkippable, 99, 1, null);
        inspect("unknownSkippable", unknownSkippable);

        Path skippableInside = directory.resolve("skippable-inside");
        seed(skippableInside, SEGMENT_SIZE);
        insertSkippableInsideReservation(skippableInside);
        inspect("skippableInside", skippableInside);

        Path nonMonotonic = directory.resolve("non-monotonic");
        seed(nonMonotonic, SEGMENT_SIZE);
        patchSecondReservation(nonMonotonic, 1L);
        inspect("nonMonotonic", nonMonotonic);

        Path zeroCount = directory.resolve("zero-count");
        seed(zeroCount, SEGMENT_SIZE);
        dropFirstMutationAndEmptyItsCommit(zeroCount);
        inspect("zeroCount", zeroCount);

        Path recordFlags = directory.resolve("record-flags");
        seed(recordFlags, SEGMENT_SIZE);
        patchRecordFlags(recordFlags, 80, 0xFFFF);
        inspect("recordFlags", recordFlags);

        Path duplicateBegin = directory.resolve("duplicate-begin");
        seed(duplicateBegin, SEGMENT_SIZE);
        insertPatchedBegin(duplicateBegin, 2L);
        inspect("duplicateBegin", duplicateBegin);

        Path commitWithoutBegin = directory.resolve("commit-without-begin");
        seed(commitWithoutBegin, SEGMENT_SIZE);
        removeBegin(commitWithoutBegin);
        inspect("commitWithoutBegin", commitWithoutBegin);

        Path wrongCount = directory.resolve("wrong-count");
        seed(wrongCount, SEGMENT_SIZE);
        patchCommitCount(wrongCount, 5);
        inspect("wrongCount", wrongCount);

        Path hugeLength = directory.resolve("huge-length");
        seed(hugeLength, SEGMENT_SIZE);
        patchFrameLength(hugeLength, 0xFFFF_FFFFL);
        inspect("hugeLength", hugeLength);

        Path tinyLength = directory.resolve("tiny-length");
        seed(tinyLength, SEGMENT_SIZE);
        patchFrameLength(tinyLength, 4L);
        inspect("tinyLength", tinyLength);

        Path interior = directory.resolve("interior");
        seedMulti(interior);
        truncateSegment(interior, 0, 10);
        inspect("interior", interior);

        Path gap = directory.resolve("gap");
        seedMulti(gap);
        Files.delete(SegmentLayout.fileFor(SegmentLayout.directory(gap), 2));
        inspect("gap", gap);

        Path link = directory.resolve("link");
        seedMulti(link);
        byte[] linkBytes = segment(link, 1);
        Segments.setU64(linkBytes, 44, 0L);
        Segments.refreshHeaderCrc(linkBytes);
        writeSegment(link, 1, linkBytes);
        inspect("link", link);

        Path uuid = directory.resolve("uuid");
        seed(uuid, SEGMENT_SIZE);
        inspectWith("uuid", uuid, UUID.fromString("00000000-0000-0000-0000-000000000009"), IntegrityMode.NONE);

        Path mode = directory.resolve("mode");
        seed(mode, SEGMENT_SIZE);
        inspectWith("mode", mode, LogFixture.DATABASE_UUID, IntegrityMode.HASH_CHAIN);
    }

    private static void seed(Path directory, long segmentSize) throws IOException {
        try (MutationLog log = LogFixture.open(directory, IntegrityMode.NONE, new NioDurableStorage(), segmentSize)) {
            LogTransaction first = log.begin();
            first.append(LogFixture.put(1, (byte) 0x01));
            first.commit(new CommitRequest(1_700_000_000L, 0, new byte[0]));
            LogTransaction second = log.begin();
            second.append(LogFixture.delete(2));
            second.commit(new CommitRequest(1_700_000_001L, 0, new byte[0]));
        }
    }

    private static void seedMulti(Path directory) throws IOException {
        seed(directory, NARROW_SEGMENT_SIZE);
    }

    private static void inspect(String id, Path directory) {
        inspectWith(id, directory, LogFixture.DATABASE_UUID, IntegrityMode.NONE);
    }

    private static void inspectWith(String id, Path directory, UUID databaseUuid, IntegrityMode mode) {
        MutationLogConfig config = MutationLogConfig.builder(
                        SegmentLayout.directory(directory), databaseUuid, mode, new NioDurableStorage())
                .segmentSizeBytes(SEGMENT_SIZE)
                .build();
        try {
            LogScan result = MutationLog.inspect(config);
            LogFixture.print("case." + id, result.tailState().name());
        } catch (MutationLogException exception) {
            LogFixture.print("case." + id, exception.failure().name());
            CorruptionDetail detail = exception.detail();
            if (detail != null) {
                LogFixture.print(id + ".artifact", detail.artifact());
                LogFixture.print(id + ".offset", detail.byteOffset());
                LogFixture.print(id + ".expected", detail.expected());
                LogFixture.print(id + ".actual", detail.actual());
            }
        }
    }

    private static String snapshot(Path directory) throws IOException {
        StringBuilder text = new StringBuilder();
        for (Path file : Segments.files(SegmentLayout.directory(directory))) {
            text.append(file.getFileName()).append(':').append(Segments.hex(Segments.read(file))).append('\n');
        }
        return text.toString();
    }

    private static byte[] firstSegment(Path directory) throws IOException {
        return segment(directory, 0);
    }

    private static byte[] segment(Path directory, int index) throws IOException {
        List<Path> files = Segments.files(SegmentLayout.directory(directory));
        return Segments.read(files.get(index));
    }

    private static void writeSegment(Path directory, int index, byte[] content) throws IOException {
        List<Path> files = Segments.files(SegmentLayout.directory(directory));
        Segments.write(files.get(index), content);
    }

    private static void truncateLast(Path directory, int bytes) throws IOException {
        List<Path> files = Segments.files(SegmentLayout.directory(directory));
        Path last = files.get(files.size() - 1);
        byte[] content = Segments.read(last);
        Segments.write(last, Segments.slice(content, 0, content.length - bytes));
    }

    private static void truncateSegment(Path directory, int index, int bytes) throws IOException {
        byte[] content = segment(directory, index);
        writeSegment(directory, index, Segments.slice(content, 0, content.length - bytes));
    }

    private static void appendPartialBeginFrame(Path directory) throws IOException {
        byte[] content = firstSegment(directory);
        byte[] begin = Segments.slice(content, 56, 24);
        writeSegment(directory, 0, Segments.concat(content, Segments.slice(begin, 0, 10)));
    }

    private static void appendPatchedFrame(Path directory, int typeId, int flags, Long transactionId)
            throws IOException {
        byte[] content = firstSegment(directory);
        byte[] frame = Segments.slice(content, 56, 24).clone();
        Segments.setU16(frame, 4, typeId);
        Segments.setU16(frame, 6, flags);
        if (transactionId != null) {
            Segments.setU64(frame, 8, transactionId);
        }
        Segments.refreshFrameCrc(frame, 0, frame.length);
        writeSegment(directory, 0, Segments.concat(content, frame));
    }

    private static void insertPatchedBegin(Path directory, long transactionId) throws IOException {
        byte[] content = firstSegment(directory);
        byte[] begin = Segments.slice(content, 56, 24).clone();
        Segments.setU64(begin, 8, transactionId);
        Segments.refreshFrameCrc(begin, 0, begin.length);
        writeSegment(directory, 0, Segments.concat(
                Segments.slice(content, 0, 80), begin, Segments.slice(content, 80, content.length - 80)));
    }

    private static void insertSkippableInsideReservation(Path directory) throws IOException {
        byte[] content = firstSegment(directory);
        byte[] frame = Segments.slice(content, 56, 24).clone();
        Segments.setU16(frame, 4, 99);
        Segments.setU16(frame, 6, 1);
        Segments.refreshFrameCrc(frame, 0, frame.length);
        writeSegment(directory, 0, Segments.concat(
                Segments.slice(content, 0, 80), frame, Segments.slice(content, 80, content.length - 80)));
    }

    private static void patchRecordFlags(Path directory, int offset, int flags) throws IOException {
        byte[] content = firstSegment(directory);
        int length = (int) Segments.frameLength(content, offset);
        Segments.setU16(content, offset + 6, flags);
        Segments.refreshFrameCrc(content, offset, length);
        writeSegment(directory, 0, content);
    }

    private static void removeBegin(Path directory) throws IOException {
        byte[] content = firstSegment(directory);
        writeSegment(directory, 0, Segments.concat(
                Segments.slice(content, 0, 56), Segments.slice(content, 80, content.length - 80)));
    }

    private static void patchCommitCount(Path directory, long count) throws IOException {
        byte[] content = firstSegment(directory);
        List<Integer> offsets = Segments.frameOffsets(content);
        int commitOffset = offsets.get(offsets.size() - 1);
        int length = (int) Segments.frameLength(content, commitOffset);
        Segments.setU32(content, commitOffset + 32, count);
        Segments.refreshFrameCrc(content, commitOffset, length);
        writeSegment(directory, 0, content);
    }

    private static void patchSecondReservation(Path directory, long transactionId) throws IOException {
        byte[] content = firstSegment(directory);
        List<Integer> offsets = Segments.frameOffsets(content);
        int begin = offsets.get(3);
        int length = (int) Segments.frameLength(content, begin);
        Segments.setU64(content, begin + 8, transactionId);
        Segments.refreshFrameCrc(content, begin, length);
        writeSegment(directory, 0, content);
    }

    private static void dropFirstMutationAndEmptyItsCommit(Path directory) throws IOException {
        byte[] content = firstSegment(directory);
        List<Integer> offsets = Segments.frameOffsets(content);
        int mutation = offsets.get(1);
        int mutationLength = (int) Segments.frameLength(content, mutation);
        byte[] trimmed = Segments.concat(
                Segments.slice(content, 0, mutation),
                Segments.slice(content, mutation + mutationLength, content.length - mutation - mutationLength));
        List<Integer> shifted = Segments.frameOffsets(trimmed);
        int commit = shifted.get(1);
        int commitLength = (int) Segments.frameLength(trimmed, commit);
        Segments.setU32(trimmed, commit + 32, 0L);
        System.arraycopy(emptyDigest(), 0, trimmed, commit + 36, 32);
        Segments.refreshFrameCrc(trimmed, commit, commitLength);
        writeSegment(directory, 0, trimmed);
    }

    private static byte[] emptyDigest() {
        try {
            return java.security.MessageDigest.getInstance("SHA-256").digest();
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new AssertionError(exception);
        }
    }

    private static void patchFrameLength(Path directory, long length) throws IOException {
        byte[] content = firstSegment(directory);
        Segments.setU32(content, 80, length);
        writeSegment(directory, 0, content);
    }
}
