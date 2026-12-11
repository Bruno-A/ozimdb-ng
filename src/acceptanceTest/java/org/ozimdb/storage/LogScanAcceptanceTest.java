package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the strictly read-only scan: derived high-water marks, tail
 * classification, and fail-closed corruption detection.
 *
 * <p>The scan never repairs anything; it only classifies. Repairing a tail and
 * reconciling an ambiguous outcome belong to the recovery milestone. The
 * fixture takes the Integrity Mode under test, so every scenario proves the
 * same outcome in all three modes.</p>
 */
class LogScanAcceptanceTest {

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> scan;
    private static Map<IntegrityMode, ModulePathProcess.Result> tail;
    private static Map<IntegrityMode, ModulePathProcess.Result> corruptions;

    @BeforeAll
    static void runFixtures() throws Exception {
        scan = LogFixtureModes.run("scan", directory.resolve("scan"));
        tail = LogFixtureModes.run("scan-tail", directory.resolve("tail"));
        corruptions = LogFixtureModes.run("scan-corruptions", directory.resolve("corruptions"));
    }

    @Test
    void aCleanLogDerivesEveryHighWaterMarkAndLeavesTheSourceUntouched() {
        LogFixtureModes.each(scan, (mode, result) -> {
            assertEquals("CLEAN", result.property("scan.tail"), "in " + mode);
            assertEquals("2", result.property("scan.commits"), "Two commits are fully validated in " + mode);
            assertEquals("2", result.property("scan.mutations"), "Two mutation records are validated in " + mode);
            assertEquals("2", result.property("scan.highWater"),
                    "Both committed identities are reserved identities in " + mode);
            assertEquals("2", result.property("scan.committed"), "The latest commit is transaction 2 in " + mode);
            assertEquals("2", result.property("scan.oidHighWater"),
                    "The greatest committed OID is 2 in " + mode);
            assertEquals("0", result.property("scan.indexHighWater"),
                    "No index was ever defined in " + mode);
            assertEquals("1", result.property("scan.segment"), "The log holds one segment in " + mode);
            assertEquals("6", result.property("scan.records"),
                    "Two reservations, two mutations, and two commits in " + mode);
            assertEquals("true", result.property("scan.unchanged"),
                    "A scan never modifies the source bytes in " + mode);
        });
    }

    @Test
    void anUnresolvedReservationAndAnIncompleteFinalFrameAreBothRecoverableTails() {
        LogFixtureModes.each(tail, (mode, result) -> {
            assertEquals("UNTERMINATED_TRANSACTION", result.property("case.unterminated"),
                    "Complete mutations without a terminal leave the reservation unresolved in " + mode);
            assertEquals("PARTIAL_FINAL_FRAME", result.property("case.shortCommit"),
                    "A short incomplete final commit is a partial record, not a corrupt one, in " + mode);
            assertEquals("PARTIAL_FINAL_FRAME", result.property("case.partialBegin"),
                    "A partial reservation at the final EOF is a crash tail in " + mode);
        });
    }

    @Test
    void aCompleteFrameWithABadCrcIsFatalEvenAtTheFinalEof() {
        LogFixtureModes.each(corruptions, (mode, result) -> {
            assertEquals("CRC_MISMATCH", result.property("case.flippedPayload"),
                    "A corrupted payload changes the frame CRC in " + mode);
            assertEquals("CRC_MISMATCH", result.property("case.flippedCrc"),
                    "A full-length record with a bad CRC is fatal and is never treated as a crash tail in " + mode);
        });
    }

    @Test
    void impossibleFrameLengthsFailClosedBeforeAnyRepair() {
        LogFixtureModes.each(corruptions, (mode, result) -> {
            assertEquals("INVALID_FRAME", result.property("case.hugeLength"),
                    "A length beyond the configured maximum is fatal in " + mode);
            assertEquals("INVALID_FRAME", result.property("case.tinyLength"),
                    "A length below the minimum frame length is fatal in " + mode);
        });
    }

    @Test
    void unknownRecordTypesFollowTheSkippableFlagOnly() {
        LogFixtureModes.each(corruptions, (mode, result) -> {
            assertEquals("UNKNOWN_CORE_RECORD", result.property("case.unknownCore"),
                    "An unknown record without the skippable flag is fatal in " + mode);
            assertEquals("CLEAN", result.property("case.unknownSkippable"),
                    "An unknown record with the skippable flag is tolerated under the same major version in " + mode);
            assertEquals("TRANSACTION_BOUNDARY_ERROR", result.property("case.skippableInside"),
                    "A skippable record inside a reservation would make the commit binding ambiguous in " + mode);
        });
    }

    @Test
    void aVersionOneCoreRecordCarriesZeroFlags() {
        LogFixtureModes.each(corruptions, (mode, result) ->
                assertEquals("INVALID_FRAME", result.property("case.recordFlags"),
                        "Version-1 flags are zero except the skippable-optional bit in " + mode));
    }

    @Test
    void theTransactionBoundaryStateMachineIsFailClosed() {
        LogFixtureModes.each(corruptions, (mode, result) -> {
            assertEquals("TRANSACTION_BOUNDARY_ERROR", result.property("case.duplicateBegin"),
                    "A nested reservation is fatal in " + mode);
            assertEquals("TRANSACTION_BOUNDARY_ERROR", result.property("case.commitWithoutBegin"),
                    "A mutation without a reservation is fatal in " + mode);
            assertEquals("TRANSACTION_BOUNDARY_ERROR", result.property("case.nonMonotonic"),
                    "Transaction identities must increase monotonically, not merely be unique in " + mode);
        });
    }

    @Test
    void aCommitThatDoesNotBindItsMutationsIsFatal() {
        LogFixtureModes.each(corruptions, (mode, result) -> {
            assertEquals("CORRUPTION", result.property("case.wrongCount"),
                    "A commit mutation count must equal the number of its mutation frames in " + mode);
            assertEquals("CORRUPTION", result.property("case.zeroCount"),
                    "An empty transaction is aborted, never committed, in " + mode);
        });
    }

    @Test
    void aCorruptionFindingIdentifiesItsArtifactAndAbsoluteByteOffset() {
        LogFixtureModes.each(corruptions, (mode, result) -> {
            assertEquals("mutations/segment-0000000000000001.log", result.property("reserved.artifact"),
                    "A finding names the database-relative artifact in " + mode);
            assertEquals("33", result.property("reserved.offset"),
                    "The reserved block starts at absolute byte 33 of the segment header in " + mode);
            assertEquals("0", result.property("reserved.expected"), "in " + mode);
            assertEquals("1", result.property("reserved.actual"), "in " + mode);
            assertEquals("44", result.property("link.offset"),
                    "The previous-segment link starts at absolute byte 44 of the segment header in " + mode);
        });
    }

    @Test
    void segmentStructureLinksIdentityAndModeAreValidated() {
        LogFixtureModes.each(corruptions, (mode, result) -> {
            assertEquals("CORRUPTION", result.property("case.reserved"),
                    "A non-zero reserved header byte is fatal in " + mode);
            assertEquals("CORRUPTION", result.property("case.interior"),
                    "A short frame in an interior segment is corruption, not a tail, in " + mode);
            assertEquals("CORRUPTION", result.property("case.gap"),
                    "A gap in the segment sequence is fatal in " + mode);
            assertEquals("CORRUPTION", result.property("case.link"),
                    "A previous-segment link that is not the immediately lower sequence is fatal in " + mode);
            assertEquals("CORRUPTION", result.property("case.uuid"),
                    "A Database UUID mismatch across artifacts is fatal in " + mode);
            assertEquals("CORRUPTION", result.property("case.mode"),
                    "An Integrity Mode mismatch across artifacts is fatal in " + mode);
        });
    }
}
