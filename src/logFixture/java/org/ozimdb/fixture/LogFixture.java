package org.ozimdb.fixture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.internal.storage.seam.DurableStorage;
import org.ozim.db.internal.storage.seam.NioDurableStorage;
import org.ozim.db.internal.storage.log.AbortReason;
import org.ozim.db.internal.storage.log.CommitRequest;
import org.ozim.db.internal.storage.log.LogTransaction;
import org.ozim.db.internal.storage.log.MutationLog;
import org.ozim.db.internal.storage.log.MutationLogConfig;
import org.ozim.db.internal.storage.log.MutationRecord;
import org.ozim.db.internal.storage.log.SegmentLayout;
import org.ozim.db.internal.storage.log.MutationLogException;
import org.ozim.db.test.support.storage.RecordingDurableStorage;

/**
 * The version-1 mutation-log acceptance fixture.
 *
 * <p>The fixture is a real named module compiled as {@code
 * ozimdb.internal.engine}, so it reads the production storage and crypto
 * packages exactly as the real engine will. It prints the raw segment bytes and
 * the observable outcomes; the acceptance tests parse those bytes and assert the
 * storage contract independently.</p>
 *
 * <p>Usage: {@code LogFixture <scenario> <directory> [integrity-mode]}.</p>
 */
public final class LogFixture {

    static final UUID DATABASE_UUID = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");

    private LogFixture() {
    }

    /**
     * Runs one scenario.
     *
     * @param args the scenario name, the scratch directory, and the integrity
     *     mode under test
     * @throws Exception when the scenario fails unexpectedly
     */
    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            throw new IllegalArgumentException("Usage: LogFixture <scenario> <directory>");
        }
        Path directory = Path.of(args[1]);
        Files.createDirectories(directory);
        IntegrityMode mode = args.length > 2 ? IntegrityMode.valueOf(args[2]) : IntegrityMode.NONE;
        switch (args[0]) {
            case "crypto" -> IntegrityScenarios.crypto(directory);
            case "codec-types" -> CodecScenarios.types();
            case "codec-values" -> CodecScenarios.values();
            case "codec-schema-define" -> CodecScenarios.schemaDefine();
            case "codec-object" -> CodecScenarios.object();
            case "genesis-envelopes" -> PublicationScenarios.envelopes();
            case "checkpoint-chunking" -> PublicationScenarios.chunking();
            default -> runModeAware(args[0], directory, mode);
        }
        System.out.println("scenario.ok=true");
    }

    /**
     * Runs one scenario that builds its durable artifacts under the integrity
     * mode under test.
     *
     * <p>These scenarios report the facts of their mode, so the acceptance suite
     * can assert the mode-correct commit framing without reaching into the
     * fixture.</p>
     *
     * @param scenario the scenario name
     * @param directory the scratch directory
     * @param mode the integrity mode under test
     * @throws Exception when the scenario fails unexpectedly
     */
    private static void runModeAware(String scenario, Path directory, IntegrityMode mode) throws Exception {
        printMode(mode);
        switch (scenario) {
            case "header" -> header(directory, mode);
            case "frames" -> frames(directory, mode);
            case "sequence" -> sequence(directory, mode);
            case "rotation" -> rotation(directory, mode);
            case "highwater" -> highwater(directory, mode);
            case "scan" -> ScanScenarios.scan(directory, mode);
            case "scan-tail" -> ScanScenarios.tail(directory, mode);
            case "scan-corruptions" -> ScanScenarios.corruptions(directory, mode);
            case "repair" -> RecoveryScenarios.repair(directory, mode);
            case "repair-fatal" -> RecoveryScenarios.fatal(directory, mode);
            case "repair-highwater" -> RecoveryScenarios.highWater(directory, mode);
            case "integrity" -> IntegrityScenarios.integrity(directory, mode);
            case "hardening" -> HardeningScenarios.run(directory, mode);
            case "codec-log-roundtrip" -> CodecScenarios.logRoundTrip(directory, mode);
            case "codec-catalog-log" -> CodecScenarios.catalogLogRoundTrip(directory, mode);
            case "genesis-publication" -> PublicationScenarios.publication(directory.resolve("publication"), mode);
            case "genesis-faults" -> PublicationScenarios.faults(directory.resolve("faults"), mode);
            default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
        }
    }

    /**
     * Reports the facts every scenario of one integrity mode shares.
     *
     * <p>The acceptance suite reads the extension length and the Key ID from
     * here, so it can assert the mode-correct commit framing without reaching
     * into the fixture.</p>
     *
     * @param mode the integrity mode under test
     */
    static void printMode(IntegrityMode mode) {
        IntegrityContext context = IntegrityContext.of(mode);
        print("mode.name", mode.name());
        print("mode.extension.length", context.extensionLength());
        print("mode.keyId", context.keyId());
        print("mode.keyId.length", context.keyIdLength());
    }

    static void print(String key, Object value) {
        System.out.println(key + "=" + value);
    }

    static String kindNames(RecordingDurableStorage recorder) {
        return recorder.kinds().stream().map(Enum::name).reduce((left, right) -> left + "," + right).orElse("");
    }

    static void printSegments(Path directory) throws IOException {
        printSegments("segment", directory);
    }

    static void printSegments(String prefix, Path directory) throws IOException {
        List<Path> files = Segments.files(SegmentLayout.directory(directory));
        print(prefix + ".count", files.size());
        for (int index = 0; index < files.size(); index++) {
            Path file = files.get(index);
            print(prefix + "." + index + ".name", file.getFileName().toString());
            print(prefix + "." + index + ".hex", Segments.hex(Segments.read(file)));
        }
    }

    static MutationLogConfig config(
            Path directory, IntegrityMode mode, DurableStorage seam, long segmentSizeBytes) {
        return MutationLogConfig.builder(
                        SegmentLayout.directory(directory), DATABASE_UUID, mode, seam)
                .segmentSizeBytes(segmentSizeBytes)
                .build();
    }

    static MutationLog open(
            Path directory, IntegrityMode mode, DurableStorage seam, long segmentSizeBytes) throws IOException {
        Files.createDirectories(SegmentLayout.directory(directory));
        return MutationLog.open(config(directory, mode, seam, segmentSizeBytes));
    }

    static MutationRecord put(long oid, byte... body) {
        return new MutationRecord.ObjectPut(oid, 3, 2, 1, body);
    }

    static MutationRecord delete(long oid) {
        return new MutationRecord.ObjectDelete(oid, 3, 2);
    }

    private static void header(Path directory, IntegrityMode mode) throws IOException {
        try (MutationLog log = open(directory, mode, new NioDurableStorage(), 1024)) {
            LogTransaction transaction = log.begin();
            transaction.abort(AbortReason.EXPLICIT_ROLLBACK);
        }
        printSegments(directory);
    }

    private static void frames(Path directory, IntegrityMode mode) throws IOException {
        IntegrityContext context = IntegrityContext.of(mode);
        try (MutationLog log = open(directory, mode, new NioDurableStorage(), 4096)) {
            LogTransaction transaction = log.begin();
            print("transaction.id", transaction.transactionId());
            transaction.append(put(7, (byte) 0x01, (byte) 0x02));
            transaction.append(delete(9));
            print("transaction.count", transaction.mutationCount());
            print("transaction.digest", Segments.hex(transaction.mutationDigest()));
            context.commit(transaction, 1_700_000_000L, 123_456_789);
        }
        printSegments(directory);
    }

    private static void sequence(Path directory, IntegrityMode mode) throws IOException {
        IntegrityContext context = IntegrityContext.of(mode);
        RecordingDurableStorage recorder = RecordingDurableStorage.delegatingTo(new NioDurableStorage());
        try (MutationLog log = open(directory, mode, recorder, 4096)) {
            LogTransaction transaction = log.begin();
            print("reserve.kinds", kindNames(recorder));
            print("reserve.lastWrite", recorder.of(RecordingDurableStorage.Kind.WRITE).get(0).artifactName());

            recorder.reset();
            transaction.append(put(1, (byte) 0x01));
            transaction.append(delete(2));
            print("append.kinds", kindNames(recorder));

            recorder.reset();
            context.commit(transaction, 1_700_000_000L);
            print("commit.kinds", kindNames(recorder));

            LogTransaction empty = log.begin();
            try {
                // The empty transaction is rejected before its commit record is
                // written, so it carries no extension and never advances the chain.
                empty.commit(new CommitRequest(1_700_000_001L, 0, new byte[0]));
                print("empty.outcome", "committed");
            } catch (MutationLogException exception) {
                print("empty.outcome", exception.failure());
            }

            LogTransaction unordered = log.begin();
            try {
                unordered.append(put(9, (byte) 0x01));
                unordered.append(put(7, (byte) 0x01));
                print("unordered.outcome", "accepted");
            } catch (MutationLogException exception) {
                print("unordered.outcome", exception.failure());
            }
            unordered.abort(AbortReason.EXPLICIT_ROLLBACK);

            LogTransaction metadata = log.begin();
            try {
                metadata.append(put(1, (byte) 0x01));
                metadata.append(new MutationRecord.SchemaDefine(4, 1, new byte[] {0x00, 0x01}));
                print("metadata.outcome", "accepted");
            } catch (MutationLogException exception) {
                print("metadata.outcome", exception.failure());
            }
            metadata.abort(AbortReason.EXPLICIT_ROLLBACK);

            LogTransaction duplicate = log.begin();
            try {
                // Schema defines for one Class ID must ascend by version within
                // a transaction (the State Restore import publishes several).
                duplicate.append(new MutationRecord.SchemaDefine(5, 2, new byte[] {0x00, 0x01}));
                duplicate.append(new MutationRecord.SchemaDefine(5, 1, new byte[] {0x00, 0x01}));
                print("duplicate.outcome", "accepted");
            } catch (MutationLogException exception) {
                print("duplicate.outcome", exception.failure());
            }
            duplicate.abort(AbortReason.EXPLICIT_ROLLBACK);

            LogTransaction liveMulti = log.begin();
            try {
                // A live transaction publishes at most one SCHEMA_DEFINE per
                // Class ID, even with ascending versions; several defines for
                // one class are the State Restore import shape only.
                liveMulti.append(new MutationRecord.SchemaDefine(6, 1, new byte[] {0x00, 0x01}));
                liveMulti.append(new MutationRecord.SchemaDefine(6, 2, new byte[] {0x00, 0x01}));
                print("liveMulti.outcome", "accepted");
            } catch (MutationLogException exception) {
                print("liveMulti.outcome", exception.failure());
            }
            liveMulti.abort(AbortReason.EXPLICIT_ROLLBACK);

            LogTransaction afterCommit = log.begin();
            afterCommit.append(put(1, (byte) 0x01));
            context.commit(afterCommit, 1_700_000_002L);
            try {
                afterCommit.append(put(2, (byte) 0x01));
                print("late.outcome", "accepted");
            } catch (MutationLogException exception) {
                print("late.outcome", exception.failure());
            } catch (IllegalStateException exception) {
                print("late.outcome", "rejected:" + exception.getClass().getSimpleName());
            }
        }
        Path importDirectory = directory.resolve("import-shape");
        try (MutationLog importLog = open(importDirectory, mode, new NioDurableStorage(), 4096)) {
            LogTransaction importTransaction = importLog.beginImport();
            importTransaction.append(new MutationRecord.SchemaDefine(7, 1, new byte[] {0x00, 0x01}));
            importTransaction.append(new MutationRecord.SchemaDefine(7, 2, new byte[] {0x00, 0x01}));
            context.commit(importTransaction, 1_700_000_003L);
            print("importWriter.outcome", "committed");
        }
        var importScan = MutationLog.inspect(config(importDirectory, mode, new NioDurableStorage(), 4096));
        print("importScan.commits", importScan.committedTransactionCount());
        printSegments(directory);
    }

    private static void rotation(Path directory, IntegrityMode mode) throws IOException {
        Path exact = directory.resolve("exact");
        IntegrityContext exactContext = IntegrityContext.of(mode);
        try (MutationLog log = open(exact, mode, new NioDurableStorage(), 124)) {
            LogTransaction transaction = log.begin();
            transaction.append(delete(1));
            exactContext.commit(transaction, 1_700_000_000L);
        }
        print("exact.count", Segments.files(SegmentLayout.directory(exact)).size());
        print("exact.first", Segments.read(Segments.files(SegmentLayout.directory(exact)).get(0)).length);

        Path over = directory.resolve("over");
        IntegrityContext overContext = IntegrityContext.of(mode);
        try (MutationLog log = open(over, mode, new NioDurableStorage(), 123)) {
            LogTransaction transaction = log.begin();
            transaction.append(delete(1));
            overContext.commit(transaction, 1_700_000_000L);
        }
        print("over.count", Segments.files(SegmentLayout.directory(over)).size());
        print("over.first", Segments.read(Segments.files(SegmentLayout.directory(over)).get(0)).length);

        Path oversized = directory.resolve("oversized");
        IntegrityContext oversizedContext = IntegrityContext.of(mode);
        try (MutationLog log = open(oversized, mode, new NioDurableStorage(), 80)) {
            LogTransaction transaction = log.begin();
            transaction.append(put(1, new byte[200]));
            oversizedContext.commit(transaction, 1_700_000_000L);
        }
        List<Path> oversizedFiles = Segments.files(SegmentLayout.directory(oversized));
        print("oversized.count", oversizedFiles.size());
        print("oversized.second", Segments.read(oversizedFiles.get(1)).length);

        Path spanning = directory.resolve("spanning");
        IntegrityContext spanningContext = IntegrityContext.of(mode);
        RecordingDurableStorage recorder = RecordingDurableStorage.delegatingTo(new NioDurableStorage());
        try (MutationLog log = open(spanning, mode, recorder, 100)) {
            LogTransaction transaction = log.begin();
            transaction.append(put(1, new byte[10]));
            transaction.append(delete(2));
            recorder.reset();
            spanningContext.commit(transaction, 1_700_000_000L);
            print("spanning.kinds", kindNames(recorder));
            print("spanning.forced", String.join(",", recorder.of(RecordingDurableStorage.Kind.FORCE).stream()
                    .map(operation -> operation.artifactName()).toList()));
        }
        print("spanning.count", Segments.files(SegmentLayout.directory(spanning)).size());

        Path sealed = directory.resolve("sealed");
        IntegrityContext sealedContext = IntegrityContext.of(mode);
        byte[] firstSegment;
        try (MutationLog log = open(sealed, mode, new NioDurableStorage(), 100)) {
            LogTransaction first = log.begin();
            first.append(put(1, new byte[10]));
            sealedContext.commit(first, 1_700_000_000L);
            firstSegment = Segments.read(Segments.files(SegmentLayout.directory(sealed)).get(0));
            LogTransaction second = log.begin();
            second.append(put(2, new byte[10]));
            sealedContext.commit(second, 1_700_000_001L);
        }
        List<Path> sealedFiles = Segments.files(SegmentLayout.directory(sealed));
        print("sealed.count", sealedFiles.size());
        print("sealed.unchanged", java.util.Arrays.equals(
                firstSegment, Segments.read(sealedFiles.get(0))));
    }

    private static void highwater(Path directory, IntegrityMode mode) throws IOException {
        Path transactions = directory.resolve("transactions");
        try (MutationLog log = open(transactions, mode, new NioDurableStorage(), 4096)) {
            LogTransaction first = log.begin();
            print("transactions.first", first.transactionId());
            first.abort(AbortReason.EXPLICIT_ROLLBACK);
            LogTransaction second = log.begin();
            print("transactions.second", second.transactionId());
            second.abort(AbortReason.EXPLICIT_ROLLBACK);
            print("transactions.highWater", log.highWaterMarks().transactionHighWater());
            print("transactions.committed", log.highWaterMarks().committedTransactionId());
        }

        Path oids = directory.resolve("oids");
        IntegrityContext oidContext = IntegrityContext.of(mode);
        try (MutationLog log = open(oids, mode, new NioDurableStorage(), 4096)) {
            LogTransaction aborted = log.begin();
            long provisional = aborted.allocateOid();
            aborted.append(put(provisional, (byte) 0x01));
            aborted.abort(AbortReason.EXPLICIT_ROLLBACK);
            print("oids.reused", provisional);

            LogTransaction committed = log.begin();
            long committedOid = committed.allocateOid();
            committed.append(put(committedOid, (byte) 0x01));
            print("oids.committed", committedOid);
            oidContext.commit(committed, 1_700_000_000L);
            print("oids.highWater", log.highWaterMarks().oidHighWater());

            LogTransaction next = log.begin();
            print("oids.next", next.allocateOid());
            next.abort(AbortReason.EXPLICIT_ROLLBACK);
        }

        Path indexes = directory.resolve("indexes");
        IntegrityContext indexContext = IntegrityContext.of(mode);
        try (MutationLog log = open(indexes, mode, new NioDurableStorage(), 4096)) {
            LogTransaction define = log.begin();
            long indexId = define.allocateIndexId();
            define.append(new MutationRecord.IndexDefine(indexId, new byte[] {0x00, 0x00, 0x00, 0x01}));
            define.append(put(1, (byte) 0x01));
            indexContext.commit(define, 1_700_000_000L);
            print("indexes.defined", indexId);

            LogTransaction drop = log.begin();
            drop.append(new MutationRecord.IndexDrop(indexId));
            drop.append(put(2, (byte) 0x01));
            indexContext.commit(drop, 1_700_000_001L);
            print("indexes.afterDrop", log.highWaterMarks().indexHighWater());

            LogTransaction next = log.begin();
            print("indexes.next", next.allocateIndexId());
            next.abort(AbortReason.EXPLICIT_ROLLBACK);
        }
    }
}
