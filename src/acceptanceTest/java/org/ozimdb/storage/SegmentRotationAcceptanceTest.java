package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves exact-fit rotation, one-byte-over rotation, oversized records,
 * spanning transactions, and sealed-segment immutability.
 */
class SegmentRotationAcceptanceTest {

    @TempDir
    static Path directory;

    private static ModulePathProcess.Result result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModule.run("rotation", directory);
    }

    @Test
    void aRecordThatExactlyFillsTheActiveSegmentDoesNotRotate() {
        assertEquals("2", result.property("exact.count"),
                "The reservation and one mutation fill the segment exactly; only the commit rotates");
        assertEquals("124", result.property("exact.first"),
                "The sealed segment holds its header, the 24-byte reservation, and the 44-byte mutation");
    }

    @Test
    void aRecordOneByteOverTheRemainingSpaceRotatesFirst() {
        assertEquals("3", result.property("over.count"),
                "The mutation no longer fits, so it rotates and the commit rotates again");
        assertEquals("80", result.property("over.first"),
                "The first segment keeps only its header and the reservation");
    }

    @Test
    void aSingleOversizedRecordOccupiesAnOtherwiseEmptyOversizedSegment() {
        assertEquals("3", result.property("oversized.count"),
                "The oversized record gets its own segment, and the commit rotates away from it");
        assertEquals("304", result.property("oversized.second"),
                "The oversized segment holds its header and the complete 248-byte record, unsplit");
    }

    @Test
    void aSpanningTransactionForcesEveryMutationSegmentBeforeTheCommitRecord() {
        assertEquals("4", result.property("spanning.count"), "The transaction spans three sealed segments");
        assertEquals(
                "FORCE,FORCE,WRITE,FORCE,SYNC_DIRECTORY,WRITE,FORCE,PUBLISH_COMMIT",
                result.property("spanning.kinds"),
                "Every mutation-bearing segment is forced before the commit is written");
        assertEquals(
                "segment-0000000000000002.log,segment-0000000000000003.log,"
                        + "segment-0000000000000004.log,segment-0000000000000004.log",
                result.property("spanning.forced"),
                "Both sealed mutation segments and the commit segment are forced, the commit last");
    }

    @Test
    void aLowerSegmentIsImmutableOnceAHigherContiguousSegmentExists() {
        assertTrue(Integer.parseInt(result.property("sealed.count")) > 1, "The log rotated at least once");
        assertEquals("true", result.property("sealed.unchanged"),
                "A sealed segment is never rewritten, renamed, or deleted");
    }
}
