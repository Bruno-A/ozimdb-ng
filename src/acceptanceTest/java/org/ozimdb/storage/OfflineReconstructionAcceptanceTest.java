package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.CRC32C;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves offline transaction/timestamp resolution and checkpoint-based raw
 * reconstruction (ticket 24) through {@code OfflineHistory} in a child JVM.
 *
 * <p>Expected timestamps, mutation counts, digests, and chain heads come from
 * an independent parse of the segment bytes, never from the reconstruction
 * under test. Checkpoint defects are single-artifact tampering of copied
 * databases with every covering checksum recomputed, so only the targeted
 * validation can fail.</p>
 */
class OfflineReconstructionAcceptanceTest {

    private static final String SEGMENT = "mutations/segment-0000000000000001.log";
    private static final String CHECKPOINT_3 = "checkpoints/checkpoint-0000000000000003.bin";
    private static final String CHECKPOINT_5 = "checkpoints/checkpoint-0000000000000005.bin";

    @TempDir
    static Path workspace;

    private static Map<IntegrityMode, Path> databases;

    @BeforeAll
    static void buildDatabases() throws Exception {
        Map<IntegrityMode, ModulePathProcess.Result> builds = ApplicationFixtureModes.runAll(
                workspace,
                workspace.resolve("built"),
                (space, directory, options) -> runOffline(space, directory, options),
                "scenario=build");
        databases = new EnumMap<>(IntegrityMode.class);
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = workspace.resolve("built").resolve(mode.name());
            databases.put(mode, database);
            assertEquals("1", builds.get(mode).property("build.tx1"), mode.name());
            assertEquals("7", builds.get(mode).property("build.tx7"), mode.name());
            assertEquals("8", builds.get(mode).property("build.tx8aborted"), mode.name());
        }
    }

    @Test
    void transactionTargetsResolveExactlyInEveryMode() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = databases.get(mode);
            List<CommitMeta> commits = parseCommits(database);
            assertEquals(7, commits.size(), mode.name());
            UUID uuid = ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid();
            byte[] genesisHead = LogBytes.sha256(
                    LogBytes.domain("OZimDB/HashChainGenesis/v1"), LogBytes.uuidBytes(uuid));

            ModulePathProcess.Result genesis = reconstruct(database, mode, "tx=0");
            assertEquals("reconstructed", genesis.property("outcome"), genesis.output());
            assertEquals("0", genesis.property("target.resolvedTx"), mode.name());
            assertEquals("null", genesis.property("target.ts"), mode.name());
            assertEquals("null", genesis.property("target.mutationCount"), mode.name());
            assertEquals("null", genesis.property("target.digest"), mode.name());
            assertEquals(
                    mode == IntegrityMode.NONE ? "null" : LogBytes.hex(genesisHead),
                    genesis.property("target.chainHead"),
                    mode.name());
            assertEquals("null", genesis.property("target.signingKeyId"), mode.name());
            assertEquals("1", genesis.property("target.oidHighWater"), mode.name());
            assertEquals("0", genesis.property("state.objects.count"), mode.name());
            assertEquals("0", genesis.property("state.indexes.count"), mode.name());
            assertEquals("", genesis.property("state.schemas.classes"), mode.name());
            assertEquals("called", genesis.property("close.second"), mode.name());
            assertEquals("VALID", genesis.property("afterClose.reportStatus"), mode.name());
            assertEquals("IllegalStateException", genesis.property("afterClose.reconstruct"), mode.name());

            ModulePathProcess.Result tx1 = reconstruct(database, mode, "tx=1");
            assertMetadata(tx1, commits.get(0), mode);
            assertEquals("2", tx1.property("state.objects.count"), mode.name());
            assertEquals("A0", tx1.property("state.object.1.name"), mode.name());
            assertEquals("0", tx1.property("state.object.1.age"), mode.name());
            assertEquals("B0", tx1.property("state.object.2.name"), mode.name());
            assertEquals("101", tx1.property("state.object.1.classId"), mode.name());
            assertEquals("1", tx1.property("state.object.1.version"), mode.name());
            assertEquals("101", tx1.property("state.schemas.classes"), mode.name());
            assertEquals("1", tx1.property("state.schema.101.currentVersion"), mode.name());
            assertEquals("3", tx1.property("state.oidHighWater"), mode.name());
            assertEquals("SchemaException:CLASS_NOT_REGISTERED", tx1.property("state.catalog.personClassId"),
                    "The raw catalog carries no runtime Java binding in " + mode);

            ModulePathProcess.Result tx2 = reconstruct(database, mode, "tx=2");
            assertMetadata(tx2, commits.get(1), mode);
            assertEquals("4", tx2.property("state.objects.count"), mode.name());
            assertEquals("1", tx2.property("state.object.1.age"), mode.name());
            assertEquals("102,103", joinAfter(tx2.property("state.schemas.classes"), "101"), mode.name());
            assertEquals("5", tx2.property("state.oidHighWater"), mode.name());

            ModulePathProcess.Result tx3 = reconstruct(database, mode, "tx=3");
            assertEquals("3", tx3.property("state.indexes.count"), mode.name());
            assertEquals("1,2,3", tx3.property("state.indexes.ids"), mode.name());
            assertEquals("4", tx3.property("state.objects.count"), mode.name());

            ModulePathProcess.Result tx4 = reconstruct(database, mode, "tx=4");
            assertEquals("int:9", tx4.property("state.object.5.counterValue"), mode.name());
            assertEquals("1", tx4.property("state.schema.104.currentVersion"), mode.name());

            ModulePathProcess.Result tx5 = reconstruct(database, mode, "tx=5");
            assertEquals("int:9", tx5.property("state.object.5.counterValue"),
                    "Raw reconstruction keeps the stored version-1 object in " + mode + ":\n" + tx5.output());
            assertEquals("2", tx5.property("state.schema.104.currentVersion"), mode.name());
            assertEquals("6", tx5.property("state.oidHighWater"), mode.name());

            ModulePathProcess.Result tx7 = reconstruct(database, mode, "tx=7");
            assertMetadata(tx7, commits.get(6), mode);
            assertEquals("8", tx7.property("state.objects.count"), mode.name());
            assertEquals("B0", tx7.property("state.object.2.name"),
                    "The holder still references B; only the standalone person was deleted in " + mode);
            assertTrue(tx7.property("state.object.9.classId") == null, mode.name());
            assertEquals("10", tx7.property("state.oidHighWater"),
                    "Deleted objects keep their allocation in the high-water mark in " + mode);
        }
    }

    @Test
    void timestampTargetsResolveByGreatestTimestampThenTransaction() throws Exception {
        Path database = databases.get(IntegrityMode.HASH_CHAIN);
        List<CommitMeta> commits = parseCommits(database);
        Instant first = commits.get(0).timestamp();
        Instant second = commits.get(1).timestamp();
        Instant head = commits.get(6).timestamp();

        assertEquals("0", reconstructAt(database, first.minusNanos(1)).property("target.resolvedTx"),
                "Before the first commit resolves to genesis");
        assertEquals("1", reconstructAt(database, first).property("target.resolvedTx"),
                "The exact commit instant is inclusive");
        // The midpoint must be derived from the observed instants as a whole:
        // averaging epoch seconds and nanoseconds separately breaks when the
        // second commit crosses a second boundary (the averaged instant can
        // land before the first commit and resolve to genesis).
        assertTrue(second.isAfter(first.plusNanos(1)),
                "Fixture commits 1 and 2 must be more than a nanosecond apart: first=" + first
                        + " second=" + second);
        Instant between = first.plus(java.time.Duration.between(first, second).dividedBy(2));
        assertTrue(between.isAfter(first) && between.isBefore(second),
                "Derived between instant must lie strictly between the commits: first=" + first
                        + " between=" + between + " second=" + second);
        assertEquals("1", reconstructAt(database, between).property("target.resolvedTx"),
                "Between commits resolves to the earlier commit: first=" + first + " between=" + between
                        + " second=" + second);
        assertEquals("2", reconstructAt(database, second).property("target.resolvedTx"));
        assertEquals("7", reconstructAt(database, head.plusSeconds(86400)).property("target.resolvedTx"),
                "After the head resolves to the head");
        assertEquals("7", reconstructAt(database, head).property("target.resolvedTx"));
    }

    @Test
    void abortedUnknownAndBeyondHeadTransactionTargetsFail() throws Exception {
        Path database = databases.get(IntegrityMode.HASH_CHAIN);
        for (String tx : List.of("8", "99")) {
            ModulePathProcess.Result result = reconstruct(database, IntegrityMode.HASH_CHAIN, "tx=" + tx);
            assertEquals("failed", result.property("outcome"), "tx=" + tx + ":\n" + result.output());
            assertEquals("TARGET_NOT_FOUND", result.property("exception.code"), "tx=" + tx);
            assertEquals("reconstruct", result.property("exception.operation"), "tx=" + tx);
            assertEquals("null", result.property("exception.context.resolvedTx"), "tx=" + tx);
        }
    }

    @Test
    void nonMonotonicCommitTimestampsResolveByPairComparison() throws Exception {
        Path database = copyOf("non-monotonic", databases.get(IntegrityMode.NONE));
        List<CommitMeta> commits = parseCommits(database);
        Instant first = commits.get(0).timestamp();
        Path segmentPath = database.resolve(SEGMENT);
        byte[] segment = Files.readAllBytes(segmentPath);
        SegmentView view = SegmentView.parse(segment);
        // Backdate the second commit ten seconds before the first and set the
        // third commit's timestamp exactly equal to the first commit's. NONE
        // mode carries no integrity extension over these fields, so only the
        // frame CRCs need rewriting.
        rewriteCommitTimestamp(segment, view.transactions().get(1).terminal(), first.minusSeconds(10));
        rewriteCommitTimestamp(segment, view.transactions().get(2).terminal(), first);
        Files.write(segmentPath, segment);

        assertEquals("2", reconstructAt(database, first.minusSeconds(5)).property("target.resolvedTx"),
                "Only the backdated second commit is at or before first-minus-5s, log order aside");
        assertEquals("3", reconstructAt(database, first).property("target.resolvedTx"),
                "Equal timestamps break ties by the greatest transaction ID");
        assertEquals("0", reconstructAt(database, first.minusSeconds(20)).property("target.resolvedTx"),
                "Before every tampered timestamp resolves to genesis");
    }

    @Test
    void defectiveEligibleUnpublishedCheckpointFailsInsteadOfFallingBack() throws Exception {
        Path counts = copyOf("seq3-counts", databases.get(IntegrityMode.HASH_CHAIN));
        tamperCheckpointCount(counts.resolve(CHECKPOINT_3));
        ModulePathProcess.Result tx2 = reconstruct(counts, IntegrityMode.HASH_CHAIN, "tx=2");
        assertEquals("failed", tx2.property("outcome"), tx2.output());
        assertEquals("ELIGIBLE_CHECKPOINT_INVALID", tx2.property("exception.code"), tx2.output());
        ModulePathProcess.Result tx1 = reconstruct(counts, IntegrityMode.HASH_CHAIN, "tx=1");
        assertEquals("reconstructed", tx1.property("outcome"), tx1.output());
        ModulePathProcess.Result tx7 = reconstruct(counts, IntegrityMode.HASH_CHAIN, "tx=7");
        assertEquals("reconstructed", tx7.property("outcome"), tx7.output());

        Path content = copyOf("seq3-content", databases.get(IntegrityMode.HASH_CHAIN));
        flipObjectNameByte(content.resolve(CHECKPOINT_3));
        ModulePathProcess.Result contentTx2 = reconstruct(content, IntegrityMode.HASH_CHAIN, "tx=2");
        assertEquals("ELIGIBLE_CHECKPOINT_INVALID", contentTx2.property("exception.code"), contentTx2.output());
        ModulePathProcess.Result contentTx1 = reconstruct(content, IntegrityMode.HASH_CHAIN, "tx=1");
        assertEquals("reconstructed", contentTx1.property("outcome"), contentTx1.output());
    }

    @Test
    void newestUnpublishedGenerationBeyondTheManifestIsEligible() throws Exception {
        Path valid = copyOf("seq6-valid", databases.get(IntegrityMode.HASH_CHAIN));
        copyCheckpointAsSequence(valid, CHECKPOINT_5, 6);
        ModulePathProcess.Result ok = reconstruct(valid, IntegrityMode.HASH_CHAIN, "tx=7");
        assertEquals("reconstructed", ok.property("outcome"), ok.output());
        assertEquals("8", ok.property("state.objects.count"), ok.output());

        Path defective = copyOf("seq6-defective", databases.get(IntegrityMode.HASH_CHAIN));
        Path seq6 = copyCheckpointAsSequence(defective, CHECKPOINT_5, 6);
        tamperCheckpointCount(seq6);
        ModulePathProcess.Result failed = reconstruct(defective, IntegrityMode.HASH_CHAIN, "tx=7");
        assertEquals("ELIGIBLE_CHECKPOINT_INVALID", failed.property("exception.code"), failed.output());
    }

    @Test
    void ineligibleCheckpointArtifactsAreIgnored() throws Exception {
        Path database = copyOf("junk-checkpoints", databases.get(IntegrityMode.HASH_CHAIN));
        Files.write(database.resolve("checkpoints/checkpoint-0000000000000099.bin"), new byte[] {9, 9, 9, 9});
        Files.write(
                database.resolve("checkpoints/.checkpoint-0000000000000003.bin.tmp-01234567-89ab-cdef-0123-456789abcdef"),
                new byte[] {1, 2, 3});
        ModulePathProcess.Result result = reconstruct(database, IntegrityMode.HASH_CHAIN, "tx=7");
        assertEquals("reconstructed", result.property("outcome"), result.output());
        assertEquals("8", result.property("state.objects.count"), result.output());
    }

    @Test
    void manifestCheckpointContentDivergenceFailsEligibility() throws Exception {
        Path database = copyOf("manifest-content", databases.get(IntegrityMode.HASH_CHAIN));
        Path checkpointPath = database.resolve(CHECKPOINT_5);
        flipObjectNameByte(checkpointPath);
        byte[] checkpoint = Files.readAllBytes(checkpointPath);
        byte[] digest = LogBytes.slice(
                checkpoint, (int) CheckpointView.parse(checkpoint).contentLength() + 112, 32);
        Path manifestPath = database.resolve("MANIFEST");
        byte[] manifest = Files.readAllBytes(manifestPath);
        System.arraycopy(digest, 0, manifest, 84, 32);
        rewriteCrc(manifest, 148, 148);
        Files.write(manifestPath, manifest);

        ModulePathProcess.Result tx7 = reconstruct(database, IntegrityMode.HASH_CHAIN, "tx=7");
        assertEquals("ELIGIBLE_CHECKPOINT_INVALID", tx7.property("exception.code"), tx7.output());
        ModulePathProcess.Result tx2 = reconstruct(database, IntegrityMode.HASH_CHAIN, "tx=2");
        assertEquals("reconstructed", tx2.property("outcome"), tx2.output());
    }

    @Test
    void sourceBusyWhileLiveAndWhileOfflineHeld() throws Exception {
        Path database = copyOf("busy", databases.get(IntegrityMode.HASH_CHAIN));
        ModulePathProcess.Result result = runOffline(
                workspace, database, "scenario=busy", "mode=" + IntegrityMode.HASH_CHAIN.name());
        assertEquals("SOURCE_BUSY", result.property("busy.whileLive"), result.output());
        assertEquals("opened", result.property("busy.afterLiveClose"), result.output());
        assertEquals("SOURCE_BUSY", result.property("busy.whileOffline"), result.output());
        assertEquals("opened", result.property("busy.liveAgain"), result.output());
    }

    @Test
    void aLeaseFailureOtherThanContentionFailsClosedInsteadOfVerifyingLeaseless() throws Exception {
        Path database = copyOf("lease-failure", databases.get(IntegrityMode.HASH_CHAIN));
        ModulePathProcess.Result result = runOffline(
                workspace, database, "scenario=leaseFailure", "mode=" + IntegrityMode.HASH_CHAIN.name());
        assertEquals("DurabilityException:IO_ERROR", result.property("lease.unwritable"), result.output());
        assertEquals("SecurityException", result.property("lease.security"), result.output());
        assertEquals("opened", result.property("lease.recovered"), result.output());
    }

    @Test
    void crashTailReconstructsCommittedPrefixAndAppendsNothing() throws Exception {
        Path database = copyOf("crash-tail", databases.get(IntegrityMode.HASH_CHAIN));
        Path segmentPath = database.resolve(SEGMENT);
        Files.write(segmentPath, new byte[] {1, 2, 3}, java.nio.file.StandardOpenOption.APPEND);
        Map<String, String> before = snapshot(database);
        ModulePathProcess.Result result = reconstruct(database, IntegrityMode.HASH_CHAIN, "tx=7");
        assertEquals("reconstructed", result.property("outcome"), result.output());
        assertEquals("8", result.property("state.objects.count"), result.output());
        assertEquals(before, snapshot(database),
                "Offline reconstruction appends no recovery ABORT and modifies nothing");
    }

    @Test
    void reconstructionNeverModifiesTheSource() throws Exception {
        Path database = copyOf("read-only", databases.get(IntegrityMode.SIGNED_HASH_CHAIN));
        Map<String, String> before = snapshot(database);
        assertEquals(
                "reconstructed",
                reconstruct(database, IntegrityMode.SIGNED_HASH_CHAIN, "tx=7").property("outcome"));
        assertEquals(
                "failed",
                reconstruct(database, IntegrityMode.SIGNED_HASH_CHAIN, "tx=99").property("outcome"));
        assertEquals(before, snapshot(database));
    }

    @Test
    void windowsReadOnlyReconstructionSucceedsWithoutTouchingTheSource() throws Exception {
        // Ticket 26: the Windows read-only exception, proven under a faked
        // os.name in a child JVM on this Linux host. This exercises the
        // preflight code path; it is not real Windows execution evidence.
        Path database = copyOf("windows-reconstruct", databases.get(IntegrityMode.HASH_CHAIN));
        Map<String, String> before = snapshot(database);
        ModulePathProcess.Result result = ClassPathFixture.run(
                workspace,
                "offline-history",
                OfflineHistoryFixtureSources.mainClass(),
                OfflineHistoryFixtureSources::sources,
                database,
                List.of("-Dos.name=Windows 11"),
                "scenario=reconstruct",
                "mode=" + IntegrityMode.HASH_CHAIN.name(),
                "tx=2");
        assertEquals("reconstructed", result.property("outcome"), result.output());
        assertEquals("2", result.property("target.resolvedTx"), result.output());
        assertEquals(before, snapshot(database),
                "Windows read-only reconstruction modifies nothing and claims no durability");
    }

    // ---- helpers ----

    private record CommitMeta(long transactionId, Instant timestamp, long mutationCount, byte[] digest,
            byte[] chainHead) {
    }

    private static List<CommitMeta> parseCommits(Path database) throws Exception {
        SegmentView view = SegmentView.parse(Files.readAllBytes(database.resolve(SEGMENT)));
        List<CommitMeta> commits = new ArrayList<>();
        for (SegmentView.Transaction transaction : view.transactions()) {
            if (!transaction.terminal().isCommit()) {
                continue;
            }
            byte[] payload = transaction.terminal().payload();
            long epoch = LogBytes.u64(payload, 4);
            if (payload.length > 0 && (payload[4] & 0x80) != 0) {
                epoch = epoch - (1L << 64);
            }
            long nano = LogBytes.u32(payload, 12);
            long count = LogBytes.u32(payload, 16);
            byte[] digest = LogBytes.slice(payload, 20, 32);
            int integrityLength = (int) LogBytes.u32(payload, 52);
            byte[] head = integrityLength >= 70
                    ? LogBytes.slice(LogBytes.slice(payload, 56, integrityLength), 38, 32)
                    : null;
            commits.add(new CommitMeta(
                    transaction.transactionId(),
                    Instant.ofEpochSecond(epoch, nano),
                    count,
                    digest,
                    head));
        }
        return commits;
    }

    private static void assertMetadata(
            ModulePathProcess.Result result, CommitMeta expected, IntegrityMode mode) {
        String prefix = mode + " tx" + expected.transactionId() + ": ";
        assertEquals(Long.toString(expected.transactionId()), result.property("target.resolvedTx"), prefix);
        assertEquals(expected.timestamp().toString(), result.property("target.ts"), prefix);
        assertEquals(Long.toString(expected.mutationCount()), result.property("target.mutationCount"), prefix);
        assertEquals(LogBytes.hex(expected.digest()), result.property("target.digest"), prefix);
        assertEquals(
                expected.chainHead() == null ? "null" : LogBytes.hex(expected.chainHead()),
                result.property("target.chainHead"),
                prefix);
        assertEquals(
                mode == IntegrityMode.SIGNED_HASH_CHAIN ? "fixture-key" : "null",
                result.property("target.signingKeyId"),
                prefix);
    }

    private static String joinAfter(String joined, String first) {
        assertTrue(joined.startsWith(first + ","), joined);
        return joined.substring(first.length() + 1);
    }

    private static ModulePathProcess.Result reconstruct(Path database, IntegrityMode mode, String... options)
            throws Exception {
        List<String> arguments = new ArrayList<>(List.of(options));
        arguments.add("scenario=reconstruct");
        arguments.add("mode=" + mode.name());
        return runOffline(workspace, database, arguments.toArray(new String[0]));
    }

    private static ModulePathProcess.Result reconstructAt(Path database, Instant instant) throws Exception {
        return reconstruct(
                database,
                IntegrityMode.HASH_CHAIN,
                "atSec=" + instant.getEpochSecond(),
                "atNano=" + instant.getNano());
    }

    private static ModulePathProcess.Result runOffline(Path space, Path directory, String... options) {
        return ClassPathFixture.run(
                space,
                "offline-history",
                OfflineHistoryFixtureSources.mainClass(),
                OfflineHistoryFixtureSources::sources,
                directory,
                options);
    }

    private static Path copyOf(String name, Path source) throws IOException {
        Path target = workspace.resolve("cases").resolve(name).resolve("database");
        Files.createDirectories(target.getParent());
        try (var stream = Files.walk(source)) {
            for (Path file : stream.toList()) {
                Path destination = target.resolve(source.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(destination);
                } else {
                    Files.copy(file, destination);
                }
            }
        }
        return target;
    }

    private static Map<String, String> snapshot(Path database) throws IOException {
        Map<String, String> files = new java.util.TreeMap<>();
        try (var stream = Files.walk(database)) {
            for (Path file : stream.filter(Files::isRegularFile).toList()) {
                files.put(
                        database.relativize(file).toString().replace('\\', '/'),
                        LogBytes.hex(LogBytes.sha256(Files.readAllBytes(file))));
            }
        }
        return files;
    }

    /** Raises the header object count by one and recomputes header CRC and trailer SHA-256. */
    private static void tamperCheckpointCount(Path checkpointPath) throws IOException {
        byte[] checkpoint = Files.readAllBytes(checkpointPath);
        ByteBuffer buffer = ByteBuffer.wrap(checkpoint);
        buffer.putInt(72, buffer.getInt(72) + 1);
        rewriteCrc(checkpoint, 108, 108);
        rewriteTrailerSha(checkpoint);
        Files.write(checkpointPath, checkpoint);
    }

    /** Flips one byte of a stored person name inside the object block, repairing block CRC and trailer SHA. */
    private static void flipObjectNameByte(Path checkpointPath) throws IOException {
        byte[] checkpoint = Files.readAllBytes(checkpointPath);
        CheckpointView view = CheckpointView.parse(checkpoint);
        int blockOffset = 112;
        int found = -1;
        for (CheckpointView.Block block : view.blocks()) {
            if (block.type() == 3) {
                for (int index = 0; index + 1 < block.payload().length; index++) {
                    if (block.payload()[index] == 'A' && block.payload()[index + 1] == '0') {
                        found = blockOffset + 8 + index + 1;
                        break;
                    }
                }
                int blockCrcOffset = blockOffset + block.length() - 4;
                rewriteCrc(checkpoint, blockCrcOffset, block.length() - 4, blockOffset);
                break;
            }
            blockOffset += block.length();
        }
        assertTrue(found > 0, "the object block carries a stored A0 name");
        checkpoint[found] = '9';
        // The flip above invalidated the block CRC computed before it; rewrite again.
        int offset = 112;
        for (CheckpointView.Block block : CheckpointView.parse(Files.readAllBytes(checkpointPath)).blocks()) {
            if (block.type() == 3) {
                rewriteCrc(checkpoint, offset + block.length() - 4, block.length() - 4, offset);
                break;
            }
            offset += block.length();
        }
        rewriteTrailerSha(checkpoint);
        Files.write(checkpointPath, checkpoint);
    }

    private static Path copyCheckpointAsSequence(Path database, String sourceRelative, long sequence)
            throws IOException {
        Path source = database.resolve(sourceRelative);
        byte[] bytes = Files.readAllBytes(source);
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        buffer.putLong(32, sequence);
        rewriteCrc(bytes, 108, 108);
        rewriteTrailerSha(bytes);
        String name = String.format("checkpoints/checkpoint-%016d.bin", sequence);
        Path target = database.resolve(name);
        Files.write(target, bytes);
        return target;
    }

    private static void rewriteCommitTimestamp(byte[] segment, SegmentView.Frame commit, Instant instant) {
        ByteBuffer buffer = ByteBuffer.wrap(segment);
        int payload = commit.offset() + 16;
        buffer.putLong(payload + 4, instant.getEpochSecond());
        buffer.putInt(payload + 12, instant.getNano());
        rewriteFrameCrc(segment, commit);
    }

    private static void rewriteCrc(byte[] bytes, int crcOffset, int coveredLength) {
        rewriteCrc(bytes, crcOffset, coveredLength, 0);
    }

    private static void rewriteCrc(byte[] bytes, int crcOffset, int coveredLength, int start) {
        CRC32C crc = new CRC32C();
        crc.update(bytes, start, coveredLength);
        long value = crc.getValue();
        bytes[crcOffset] = (byte) (value >>> 24);
        bytes[crcOffset + 1] = (byte) (value >>> 16);
        bytes[crcOffset + 2] = (byte) (value >>> 8);
        bytes[crcOffset + 3] = (byte) value;
    }

    private static void rewriteTrailerSha(byte[] checkpoint) {
        long contentLength = ByteBuffer.wrap(checkpoint).getLong(100);
        int digestOffset = (int) (112 + contentLength);
        byte[] digest = LogBytes.sha256(LogBytes.slice(checkpoint, 0, digestOffset));
        System.arraycopy(digest, 0, checkpoint, digestOffset, 32);
    }

    private static void rewriteFrameCrc(byte[] segment, SegmentView.Frame frame) {
        CRC32C crc = new CRC32C();
        crc.update(segment, frame.offset(), frame.length() - 4);
        long value = crc.getValue();
        int crcOffset = frame.offset() + frame.length() - 4;
        segment[crcOffset] = (byte) (value >>> 24);
        segment[crcOffset + 1] = (byte) (value >>> 16);
        segment[crcOffset + 2] = (byte) (value >>> 8);
        segment[crcOffset + 3] = (byte) value;
    }
}
