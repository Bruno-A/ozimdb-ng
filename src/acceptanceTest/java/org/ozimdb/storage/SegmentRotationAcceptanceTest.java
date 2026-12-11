package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves exact-fit rotation, one-byte-over rotation, oversized records,
 * spanning transactions, and sealed-segment immutability.
 *
 * <p>The fixture takes the Integrity Mode under test, so the rotation decision
 * proves the same outcome in all three modes: the commit extension changes the
 * size of the commit record, never the rotation rule.</p>
 */
class SegmentRotationAcceptanceTest {

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("rotation", directory);
    }

    @Test
    void aRecordThatExactlyFillsTheActiveSegmentDoesNotRotate() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("2", output.property("exact.count"),
                    "The reservation and one mutation fill the segment exactly; only the commit rotates in " + mode);
            assertEquals("124", output.property("exact.first"),
                    "The sealed segment holds its header, the 24-byte reservation, and the 44-byte mutation in "
                            + mode);
        });
    }

    @Test
    void aRecordOneByteOverTheRemainingSpaceRotatesFirst() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("3", output.property("over.count"),
                    "The mutation no longer fits, so it rotates and the commit rotates again in " + mode);
            assertEquals("80", output.property("over.first"),
                    "The first segment keeps only its header and the reservation in " + mode);
        });
    }

    @Test
    void aSingleOversizedRecordOccupiesAnOtherwiseEmptyOversizedSegment() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("3", output.property("oversized.count"),
                    "The oversized record gets its own segment, and the commit rotates away from it in " + mode);
            assertEquals("304", output.property("oversized.second"),
                    "The oversized segment holds its header and the complete 248-byte record, unsplit, in " + mode);
        });
    }

    @Test
    void aSpanningTransactionForcesEveryMutationSegmentBeforeTheCommitRecord() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("4", output.property("spanning.count"),
                    "The transaction spans three sealed segments in " + mode);
            assertEquals(
                    "FORCE,FORCE,WRITE,FORCE,SYNC_DIRECTORY,WRITE,FORCE,PUBLISH_COMMIT",
                    output.property("spanning.kinds"),
                    "Every mutation-bearing segment is forced before the commit is written in " + mode);
            assertEquals(
                    "segment-0000000000000002.log,segment-0000000000000003.log,"
                            + "segment-0000000000000004.log,segment-0000000000000004.log",
                    output.property("spanning.forced"),
                    "Both sealed mutation segments and the commit segment are forced, the commit last, in " + mode);
        });
    }

    @Test
    void aLowerSegmentIsImmutableOnceAHigherContiguousSegmentExists() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertTrue(Integer.parseInt(output.property("sealed.count")) > 1,
                    "The log rotated at least once in " + mode);
            assertEquals("true", output.property("sealed.unchanged"),
                    "A sealed segment is never rewritten, renamed, or deleted in " + mode);
        });
    }
}
