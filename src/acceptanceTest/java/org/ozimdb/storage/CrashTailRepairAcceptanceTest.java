package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves eligible crash-tail repair and fail-closed non-repairable corruption. */
class CrashTailRepairAcceptanceTest {

    @TempDir
    static Path directory;

    private static ModulePathProcess.Result repair;
    private static ModulePathProcess.Result fatal;
    private static ModulePathProcess.Result highWater;

    @BeforeAll
    static void runFixtures() throws Exception {
        repair = LogFixtureModule.run("repair", directory.resolve("repair"));
        fatal = LogFixtureModule.run("repair-fatal", directory.resolve("fatal"));
        highWater = LogFixtureModule.run("repair-highwater", directory.resolve("highwater"));
    }

    @Test
    void aPartialCommitIsTruncatedForcedAndResolvedByOneRecoveryAbort() {
        assertEquals("PARTIAL_FINAL_FRAME", repair.property("short-commit.before"));
        assertEquals("CLEAN", repair.property("short-commit.after"));
        assertEquals("true", repair.property("short-commit.prefixUnchanged"));
        assertEquals("4", repair.property("short-commit.op.count"));
        assertEquals("TRUNCATE,FORCE,WRITE,FORCE", kinds("short-commit", 4));
        assertEquals("3", repair.property("short-commit.nextTransaction"));

        List<SegmentView.Frame> frames = frames("short-commit");
        SegmentView.Transaction repaired = transactions(frames).get(1);
        assertEquals(2, repaired.transactionId());
        assertTrue(repaired.terminal().isAbort());
        assertRecoveryAbort(repaired.terminal(), repaired.mutations());
    }

    @Test
    void aPartialBeginIsOnlyTruncatedAndItsCandidateIdRemainsAvailable() {
        assertEquals("PARTIAL_FINAL_FRAME", repair.property("partial-begin.before"));
        assertEquals("CLEAN", repair.property("partial-begin.after"));
        assertEquals("true", repair.property("partial-begin.prefixUnchanged"));
        assertEquals("TRUNCATE,FORCE", kinds("partial-begin", 2));
        assertEquals("0", repair.property("partial-begin.secondOperations"));
        assertEquals("3", repair.property("partial-begin.nextTransaction"));
        assertEquals(2, transactions(frames("partial-begin")).size());
        assertTrue(frames("partial-begin").stream().noneMatch(SegmentView.Frame::isAbort));
    }

    @Test
    void completeAndSpanningUnresolvedReservationsReceiveExactlyOneRecoveryAbort() {
        for (String name : List.of("unterminated", "spanning")) {
            assertEquals("UNTERMINATED_TRANSACTION", repair.property(name + ".before"), name);
            assertEquals("CLEAN", repair.property(name + ".after"), name);
            assertEquals("true", repair.property(name + ".prefixUnchanged"), name);
            assertEquals("0", repair.property(name + ".secondOperations"), name);
            List<SegmentView.Frame> frames = frames(name);
            assertEquals(1, frames.stream().filter(SegmentView.Frame::isBegin).count(), name);
            assertEquals(1, frames.stream().filter(SegmentView.Frame::isAbort).count(), name);
            assertEquals(0, frames.stream().filter(SegmentView.Frame::isCommit).count(), name);
            SegmentView.Frame abort = frames.stream().filter(SegmentView.Frame::isAbort).findFirst().orElseThrow();
            List<SegmentView.Frame> mutations = frames.stream()
                    .filter(frame -> !frame.isBegin() && !frame.isTerminal())
                    .toList();
            assertRecoveryAbort(abort, mutations);
        }
        assertEquals("2", repair.property("unterminated.nextTransaction"));
        assertEquals("2", repair.property("spanning.nextTransaction"));
    }

    @Test
    void aRepairThatRotatesMakesTheNewSegmentNameDurableBeforeTheAbort() {
        List<String> kinds = new ArrayList<>();
        int count = Integer.parseInt(repair.property("spanning.op.count"));
        for (int index = 0; index < count; index++) {
            kinds.add(repair.property("spanning.op." + index + ".kind"));
        }
        int rotation = kinds.indexOf("SYNC_DIRECTORY");
        assertTrue(rotation >= 0, "A repair that outgrows its segment rotates: " + kinds);
        assertEquals("WRITE", kinds.get(rotation - 2), "The new segment header is written first");
        assertEquals("FORCE", kinds.get(rotation - 1), "The new segment header is forced before its name is synced");
        assertEquals("WRITE", kinds.get(rotation + 1), "The recovery abort follows the durable segment name");
        assertEquals("FORCE", kinds.get(rotation + 2), "The recovery abort is forced last");
    }

    @Test
    void aPartialAbortIsTruncatedAndReconstructedForTheSameReservedId() {
        assertEquals("PARTIAL_FINAL_FRAME", repair.property("partial-abort.before"));
        assertEquals("CLEAN", repair.property("partial-abort.after"));
        assertEquals("true", repair.property("partial-abort.prefixUnchanged"));
        assertEquals("TRUNCATE,FORCE,WRITE,FORCE", kinds("partial-abort", 4));
        assertEquals("2", repair.property("partial-abort.nextTransaction"));
        List<SegmentView.Transaction> transactions = transactions(frames("partial-abort"));
        assertEquals(1, transactions.size());
        assertTrue(transactions.get(0).terminal().isAbort());
        assertRecoveryAbort(transactions.get(0).terminal(), transactions.get(0).mutations());
    }

    @Test
    void everyDefinitiveCorruptionClassFailsWithoutChangingSourceBytes() {
        for (String name : List.of(
                "bad-crc", "interior", "interior-unterminated", "gap", "duplicate", "duplicate-terminal", "link")) {
            assertEquals(fatal.property(name + ".expected"), fatal.property(name + ".outcome"), name);
            assertEquals("true", fatal.property(name + ".unchanged"), name);
        }
    }

    @Test
    void recoveredAllocatorsCombineCheckpointAnchorsWithScannedCommittedAndReservedIds() {
        assertEquals("3", highWater.property("scanned.transactionHighWater"));
        assertEquals("1", highWater.property("scanned.committed"));
        assertEquals("1", highWater.property("scanned.oidHighWater"));
        assertEquals("1", highWater.property("scanned.indexHighWater"));
        assertEquals("4", highWater.property("scanned.nextTransaction"));
        assertEquals("2", highWater.property("scanned.nextOid"));
        assertEquals("2", highWater.property("scanned.nextIndex"));

        assertEquals("10", highWater.property("anchored.transactionHighWater"));
        assertEquals("1", highWater.property("anchored.committed"));
        assertEquals("5", highWater.property("anchored.oidHighWater"));
        assertEquals("4", highWater.property("anchored.indexHighWater"));
        assertEquals("11", highWater.property("anchored.nextTransaction"));
        assertEquals("6", highWater.property("anchored.nextOid"));
        assertEquals("5", highWater.property("anchored.nextIndex"));
    }

    private static String kinds(String prefix, int count) {
        List<String> kinds = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            kinds.add(repair.property(prefix + ".op." + index + ".kind"));
        }
        return String.join(",", kinds);
    }

    private static List<SegmentView.Frame> frames(String prefix) {
        int count = Integer.parseInt(repair.property(prefix + ".count"));
        List<SegmentView.Frame> frames = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            frames.addAll(SegmentView.parse(LogBytes.unhex(repair.property(prefix + "." + index + ".hex"))).frames());
        }
        return frames;
    }

    private static List<SegmentView.Transaction> transactions(List<SegmentView.Frame> frames) {
        List<SegmentView.Transaction> transactions = new ArrayList<>();
        long current = -1;
        List<SegmentView.Frame> mutations = new ArrayList<>();
        for (SegmentView.Frame frame : frames) {
            if (frame.isBegin()) {
                current = frame.transactionId();
                mutations = new ArrayList<>();
            } else if (frame.isTerminal()) {
                assertEquals(current, frame.transactionId());
                transactions.add(new SegmentView.Transaction(current, List.copyOf(mutations), frame));
            } else {
                mutations.add(frame);
            }
        }
        return transactions;
    }

    private static void assertRecoveryAbort(SegmentView.Frame abort, List<SegmentView.Frame> mutations) {
        byte[] payload = abort.payload();
        assertEquals(2, LogBytes.u8(payload, 4), "Recovery writes abort reason 2");
        assertEquals(mutations.size(), LogBytes.u32(payload, 6));
        assertArrayEquals(
                SegmentView.mutationDigest(mutations), LogBytes.slice(payload, 10, 32),
                "The recovery abort binds every retained complete mutation frame");
    }
}
