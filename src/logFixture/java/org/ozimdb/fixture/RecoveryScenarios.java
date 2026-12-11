package org.ozimdb.fixture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.internal.storage.log.AbortReason;
import org.ozim.db.internal.storage.log.CommitRequest;
import org.ozim.db.internal.storage.log.HighWaterMarks;
import org.ozim.db.internal.storage.log.LogScan;
import org.ozim.db.internal.storage.log.LogTransaction;
import org.ozim.db.internal.storage.log.MutationLog;
import org.ozim.db.internal.storage.log.MutationLogConfig;
import org.ozim.db.internal.storage.log.MutationLogException;
import org.ozim.db.internal.storage.log.MutationLogFailure;
import org.ozim.db.internal.storage.log.MutationRecord;
import org.ozim.db.internal.storage.log.SegmentLayout;
import org.ozim.db.internal.storage.seam.NioDurableStorage;
import org.ozim.db.test.support.storage.RecordingDurableStorage;

/** Eligible crash-tail repair, fatal non-repair, and recovered allocator scenarios. */
final class RecoveryScenarios {

    private static final long SEGMENT_SIZE = 4096;
    private static final long NARROW_SEGMENT_SIZE = 124;

    private RecoveryScenarios() {
    }

    static void repair(Path directory, IntegrityMode mode) throws IOException {
        repairCase(directory, "short-commit", false, false, SEGMENT_SIZE, mode);
        repairCase(directory, "partial-begin", false, true, SEGMENT_SIZE, mode);
        repairCase(directory, "unterminated", true, false, SEGMENT_SIZE, mode);
        repairCase(directory, "spanning", true, false, NARROW_SEGMENT_SIZE, mode);
        partialAbort(directory, mode);
    }

    static void fatal(Path directory, IntegrityMode mode) throws IOException {
        fatalCase(directory, "bad-crc", MutationLogFailure.CRC_MISMATCH, mode);
        fatalCase(directory, "interior", MutationLogFailure.CORRUPTION, mode);
        fatalCase(directory, "interior-unterminated", MutationLogFailure.TRANSACTION_BOUNDARY_ERROR, mode);
        fatalCase(directory, "gap", MutationLogFailure.CORRUPTION, mode);
        fatalCase(directory, "duplicate", MutationLogFailure.TRANSACTION_BOUNDARY_ERROR, mode);
        fatalCase(directory, "duplicate-terminal", MutationLogFailure.TRANSACTION_BOUNDARY_ERROR, mode);
        fatalCase(directory, "link", MutationLogFailure.CORRUPTION, mode);
        fatalCase(directory, "trailing-zeros", MutationLogFailure.INVALID_FRAME, mode);
    }

    static void highWater(Path directory, IntegrityMode mode) throws IOException {
        Path scanned = directory.resolve("scanned");
        seedHighWater(scanned, mode);
        MutationLog scannedLog = MutationLog.openRecovering(config(scanned, new NioDurableStorage(), mode), null);
        printMarks("scanned", scannedLog.highWaterMarks());
        LogTransaction scannedNext = scannedLog.begin();
        LogFixture.print("scanned.nextTransaction", scannedNext.transactionId());
        LogFixture.print("scanned.nextOid", scannedNext.allocateOid());
        LogFixture.print("scanned.nextIndex", scannedNext.allocateIndexId());
        scannedNext.abort(AbortReason.EXPLICIT_ROLLBACK);
        scannedLog.close();

        Path anchored = directory.resolve("anchored");
        seedHighWater(anchored, mode);
        HighWaterMarks checkpoint = new HighWaterMarks(10, 1, 5, 4);
        MutationLog anchoredLog = MutationLog.openRecovering(config(anchored, new NioDurableStorage(), mode), checkpoint);
        printMarks("anchored", anchoredLog.highWaterMarks());
        LogTransaction anchoredNext = anchoredLog.begin();
        LogFixture.print("anchored.nextTransaction", anchoredNext.transactionId());
        LogFixture.print("anchored.nextOid", anchoredNext.allocateOid());
        LogFixture.print("anchored.nextIndex", anchoredNext.allocateIndexId());
        anchoredNext.abort(AbortReason.EXPLICIT_ROLLBACK);
        anchoredLog.close();
    }

    private static void repairCase(
            Path directory,
            String name,
            boolean unresolved,
            boolean partialBegin,
            long segmentSize,
            IntegrityMode mode)
            throws IOException {
        Path target = directory.resolve(name);
        if (unresolved) {
            MutationLog log = LogFixture.open(target, mode, new NioDurableStorage(), segmentSize);
            LogTransaction transaction = log.begin();
            transaction.append(LogFixture.put(1, new byte[10]));
            transaction.append(LogFixture.delete(2));
        } else {
            seed(target, segmentSize, mode);
            if (partialBegin) {
                appendPartialBegin(target, 3);
            } else {
                truncateLast(target, 10);
            }
        }
        LogFixture.print(name + ".before", tail(target, mode));
        List<byte[]> before = snapshotBytes(target);
        RecordingDurableStorage recorder = RecordingDurableStorage.delegatingTo(new NioDurableStorage());
        MutationLog recovered = MutationLog.openRecovering(config(target, recorder, segmentSize, mode), null);
        LogFixture.print(name + ".after", tail(target, mode));
        LogFixture.print(name + ".prefixUnchanged", prefixUnchanged(before, snapshotBytes(target)));
        printMarks(name, recovered.highWaterMarks());
        printOperations(name, recorder, target);
        LogFixture.printSegments(name, target);

        RecordingDurableStorage second = RecordingDurableStorage.delegatingTo(new NioDurableStorage());
        MutationLog reopened = MutationLog.openRecovering(config(target, second, segmentSize, mode), null);
        LogFixture.print(name + ".secondOperations", second.operations().size());
        LogTransaction next = reopened.begin();
        LogFixture.print(name + ".nextTransaction", next.transactionId());
        next.abort(AbortReason.EXPLICIT_ROLLBACK);
        reopened.close();
        recovered.close();
    }

    private static void partialAbort(Path directory, IntegrityMode mode) throws IOException {
        Path target = directory.resolve("partial-abort");
        try (MutationLog log = LogFixture.open(target, mode, new NioDurableStorage(), SEGMENT_SIZE)) {
            LogTransaction transaction = log.begin();
            transaction.append(LogFixture.put(1, (byte) 1));
            transaction.abort(AbortReason.EXPLICIT_ROLLBACK);
        }
        truncateLast(target, 10);
        LogFixture.print("partial-abort.before", tail(target, mode));
        List<byte[]> before = snapshotBytes(target);
        RecordingDurableStorage recorder = RecordingDurableStorage.delegatingTo(new NioDurableStorage());
        MutationLog recovered = MutationLog.openRecovering(config(target, recorder, mode), null);
        LogFixture.print("partial-abort.after", tail(target, mode));
        LogFixture.print("partial-abort.prefixUnchanged", prefixUnchanged(before, snapshotBytes(target)));
        printOperations("partial-abort", recorder, target);
        LogFixture.printSegments("partial-abort", target);
        LogTransaction next = recovered.begin();
        LogFixture.print("partial-abort.nextTransaction", next.transactionId());
        next.abort(AbortReason.EXPLICIT_ROLLBACK);
        recovered.close();
    }

    private static void fatalCase(
            Path directory, String name, MutationLogFailure expected, IntegrityMode mode) throws IOException {
        Path target = directory.resolve(name);
        switch (name) {
            case "bad-crc" -> {
                seed(target, SEGMENT_SIZE, mode);
                List<Path> files = Segments.files(SegmentLayout.directory(target));
                Path last = files.get(files.size() - 1);
                byte[] bytes = Segments.read(last);
                bytes[bytes.length - 1] ^= 1;
                Segments.write(last, bytes);
            }
            case "interior" -> {
                seed(target, NARROW_SEGMENT_SIZE, mode);
                List<Path> files = Segments.files(SegmentLayout.directory(target));
                byte[] bytes = Segments.read(files.get(0));
                Segments.write(files.get(0), Segments.slice(bytes, 0, bytes.length - 10));
            }
            case "interior-unterminated" -> {
                seed(target, SEGMENT_SIZE, mode);
                Path first = SegmentLayout.fileFor(SegmentLayout.directory(target), 1);
                byte[] bytes = Segments.read(first);
                byte[] header = Segments.slice(bytes, 0, 56);
                byte[] begin = Segments.slice(bytes, 56, 24).clone();
                Segments.setU64(begin, 8, 1);
                Segments.refreshFrameCrc(begin, 0, begin.length);
                Segments.setU64(header, 36, 1);
                Segments.setU64(header, 44, 0);
                Segments.refreshHeaderCrc(header);
                Segments.write(first, Segments.concat(header, begin));
                byte[] secondHeader = header.clone();
                Segments.setU64(secondHeader, 36, 2);
                Segments.setU64(secondHeader, 44, 1);
                Segments.refreshHeaderCrc(secondHeader);
                byte[] secondBegin = begin.clone();
                Segments.setU64(secondBegin, 8, 3);
                Segments.refreshFrameCrc(secondBegin, 0, secondBegin.length);
                Segments.write(
                        SegmentLayout.fileFor(SegmentLayout.directory(target), 2),
                        Segments.concat(secondHeader, secondBegin));
            }
            case "gap" -> {
                seed(target, NARROW_SEGMENT_SIZE, mode);
                Files.delete(SegmentLayout.fileFor(SegmentLayout.directory(target), 2));
            }
            case "duplicate" -> {
                seed(target, SEGMENT_SIZE, mode);
                insertDuplicateBegin(target);
            }
            case "duplicate-terminal" -> {
                seed(target, SEGMENT_SIZE, mode);
                Path segment = SegmentLayout.fileFor(SegmentLayout.directory(target), 1);
                byte[] bytes = Segments.read(segment);
                List<Integer> offsets = Segments.frameOffsets(bytes);
                int terminal = offsets.get(offsets.size() - 1);
                int length = (int) Segments.frameLength(bytes, terminal);
                Segments.write(segment, Segments.concat(bytes, Segments.slice(bytes, terminal, length)));
            }
            case "trailing-zeros" -> {
                seed(target, SEGMENT_SIZE, mode);
                List<Path> files = Segments.files(SegmentLayout.directory(target));
                Path last = files.get(files.size() - 1);
                byte[] bytes = Segments.read(last);
                Segments.write(last, Segments.concat(bytes, new byte[3]));
            }
            case "link" -> {
                seed(target, NARROW_SEGMENT_SIZE, mode);
                Path second = SegmentLayout.fileFor(SegmentLayout.directory(target), 2);
                byte[] bytes = Segments.read(second);
                Segments.setU64(bytes, 44, 0);
                Segments.refreshHeaderCrc(bytes);
                Segments.write(second, bytes);
            }
            default -> throw new IllegalArgumentException(name);
        }
        String before = snapshot(target);
        String outcome;
        try {
            MutationLog log = MutationLog.openRecovering(config(target, new NioDurableStorage(), mode), null);
            log.close();
            outcome = "CLEAN";
        } catch (MutationLogException exception) {
            outcome = exception.failure().name();
        }
        LogFixture.print(name + ".outcome", outcome);
        LogFixture.print(name + ".expected", expected.name());
        LogFixture.print(name + ".unchanged", before.equals(snapshot(target)));
    }

    private static void seedHighWater(Path directory, IntegrityMode mode) throws IOException {
        IntegrityContext context = IntegrityContext.of(mode);
        MutationLog log = LogFixture.open(directory, mode, new NioDurableStorage(), SEGMENT_SIZE);
        LogTransaction committed = log.begin();
        long oid = committed.allocateOid();
        long index = committed.allocateIndexId();
        committed.append(new MutationRecord.IndexDefine(index, new byte[] {0, 0, 0, 1}));
        committed.append(LogFixture.put(oid, (byte) 1));
        context.commit(committed, 1_700_000_000L);

        LogTransaction aborted = log.begin();
        aborted.allocateOid();
        aborted.allocateIndexId();
        aborted.append(new MutationRecord.IndexDefine(2, new byte[] {0, 0, 0, 1}));
        aborted.append(LogFixture.put(2, (byte) 2));
        aborted.abort(AbortReason.EXPLICIT_ROLLBACK);

        LogTransaction unresolved = log.begin();
        unresolved.allocateOid();
        unresolved.allocateIndexId();
        unresolved.append(new MutationRecord.IndexDefine(2, new byte[] {0, 0, 0, 1}));
        unresolved.append(LogFixture.put(2, (byte) 3));
    }

    private static void seed(Path directory, long segmentSize, IntegrityMode mode) throws IOException {
        IntegrityContext context = IntegrityContext.of(mode);
        try (MutationLog log = LogFixture.open(directory, mode, new NioDurableStorage(), segmentSize)) {
            LogTransaction first = log.begin();
            first.append(LogFixture.put(1, (byte) 0x01));
            context.commit(first, 1_700_000_000L);
            LogTransaction second = log.begin();
            second.append(LogFixture.delete(2));
            context.commit(second, 1_700_000_001L);
        }
    }

    private static void appendPartialBegin(Path directory, long transactionId) throws IOException {
        Path segment = SegmentLayout.fileFor(SegmentLayout.directory(directory), 1);
        byte[] content = Segments.read(segment);
        byte[] begin = Segments.slice(content, 56, 24).clone();
        Segments.setU64(begin, 8, transactionId);
        Segments.refreshFrameCrc(begin, 0, begin.length);
        Segments.write(segment, Segments.concat(content, Segments.slice(begin, 0, 10)));
    }

    private static void insertDuplicateBegin(Path directory) throws IOException {
        Path segment = SegmentLayout.fileFor(SegmentLayout.directory(directory), 1);
        byte[] content = Segments.read(segment);
        byte[] begin = Segments.slice(content, 56, 24).clone();
        Segments.setU64(begin, 8, 2);
        Segments.refreshFrameCrc(begin, 0, begin.length);
        Segments.write(segment, Segments.concat(
                Segments.slice(content, 0, 80), begin, Segments.slice(content, 80, content.length - 80)));
    }

    private static MutationLogConfig config(Path directory, RecordingDurableStorage storage, IntegrityMode mode) {
        return config(directory, storage, SEGMENT_SIZE, mode);
    }

    private static MutationLogConfig config(
            Path directory, RecordingDurableStorage storage, long segmentSize, IntegrityMode mode) {
        return MutationLogConfig.builder(
                        SegmentLayout.directory(directory), LogFixture.DATABASE_UUID, mode, storage)
                .segmentSizeBytes(segmentSize)
                .build();
    }

    private static MutationLogConfig config(Path directory, NioDurableStorage storage, IntegrityMode mode) {
        return MutationLogConfig.builder(
                        SegmentLayout.directory(directory), LogFixture.DATABASE_UUID, mode, storage)
                .segmentSizeBytes(SEGMENT_SIZE)
                .build();
    }

    private static String tail(Path directory, IntegrityMode mode) {
        try {
            return MutationLog.inspect(config(directory, new NioDurableStorage(), mode)).tailState().name();
        } catch (MutationLogException exception) {
            return exception.failure().name();
        }
    }

    private static void printMarks(String prefix, HighWaterMarks marks) {
        LogFixture.print(prefix + ".transactionHighWater", marks.transactionHighWater());
        LogFixture.print(prefix + ".committed", marks.committedTransactionId());
        LogFixture.print(prefix + ".oidHighWater", marks.oidHighWater());
        LogFixture.print(prefix + ".indexHighWater", marks.indexHighWater());
    }

    private static void printOperations(String prefix, RecordingDurableStorage recorder, Path directory) {
        LogFixture.print(prefix + ".op.count", recorder.operations().size());
        for (int index = 0; index < recorder.operations().size(); index++) {
            RecordingDurableStorage.Operation operation = recorder.operations().get(index);
            LogFixture.print(prefix + ".op." + index + ".kind", operation.kind());
            LogFixture.print(prefix + ".op." + index + ".artifact",
                    directory.relativize(operation.artifact()).toString().replace('\\', '/'));
        }
    }

    private static String snapshot(Path directory) throws IOException {
        StringBuilder text = new StringBuilder();
        List<Path> files = Segments.files(SegmentLayout.directory(directory));
        for (int index = 0; index < files.size(); index++) {
            text.append(files.get(index).getFileName()).append(':')
                    .append(Segments.hex(Segments.read(files.get(index)))).append('\n');
        }
        return text.toString();
    }

    private static List<byte[]> snapshotBytes(Path directory) throws IOException {
        return Segments.files(SegmentLayout.directory(directory)).stream()
                .map(file -> {
                    try {
                        return Segments.read(file);
                    } catch (IOException exception) {
                        throw new java.io.UncheckedIOException(exception);
                    }
                })
                .toList();
    }

    private static boolean prefixUnchanged(List<byte[]> before, List<byte[]> after) {
        if (after.size() < before.size()) {
            return false;
        }
        for (int index = 0; index < before.size(); index++) {
            byte[] oldBytes = before.get(index);
            byte[] newBytes = after.get(index);
            int retained = oldBytes.length;
            if (index == before.size() - 1) {
                List<Integer> offsets = Segments.frameOffsets(oldBytes);
                retained = offsets.isEmpty()
                        ? 56
                        : offsets.get(offsets.size() - 1) + (int) Segments.frameLength(
                                oldBytes, offsets.get(offsets.size() - 1));
            }
            if (newBytes.length < retained || !java.util.Arrays.equals(
                    java.util.Arrays.copyOf(newBytes, retained), java.util.Arrays.copyOf(oldBytes, retained))) {
                return false;
            }
        }
        return true;
    }

    private static void truncateLast(Path directory, int count) throws IOException {
        List<Path> files = Segments.files(SegmentLayout.directory(directory));
        Path last = files.get(files.size() - 1);
        byte[] bytes = Segments.read(last);
        Segments.write(last, Segments.slice(bytes, 0, bytes.length - count));
    }

}
