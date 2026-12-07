package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the strictly read-only scan: derived high-water marks, tail
 * classification, and fail-closed corruption detection.
 *
 * <p>The scan never repairs anything; it only classifies. Repairing a tail and
 * reconciling an ambiguous outcome belong to the recovery milestone.</p>
 */
class LogScanAcceptanceTest {

    @TempDir
    static Path directory;

    private static ModulePathProcess.Result scan;
    private static ModulePathProcess.Result tail;
    private static ModulePathProcess.Result corruptions;

    @BeforeAll
    static void runFixtures() throws Exception {
        scan = LogFixtureModule.run("scan", directory.resolve("scan"));
        tail = LogFixtureModule.run("scan-tail", directory.resolve("tail"));
        corruptions = LogFixtureModule.run("scan-corruptions", directory.resolve("corruptions"));
    }

    @Test
    void aCleanLogDerivesEveryHighWaterMarkAndLeavesTheSourceUntouched() {
        assertEquals("CLEAN", scan.property("scan.tail"));
        assertEquals("2", scan.property("scan.commits"), "Two commits are fully validated");
        assertEquals("2", scan.property("scan.mutations"), "Two mutation records are validated");
        assertEquals("2", scan.property("scan.highWater"), "Both committed identities are reserved identities");
        assertEquals("2", scan.property("scan.committed"), "The latest commit is transaction 2");
        assertEquals("2", scan.property("scan.oidHighWater"), "The greatest committed OID is 2");
        assertEquals("0", scan.property("scan.indexHighWater"), "No index was ever defined");
        assertEquals("1", scan.property("scan.segment"));
        assertEquals("6", scan.property("scan.records"), "Two reservations, two mutations, and two commits");
        assertEquals("true", scan.property("scan.unchanged"), "A scan never modifies the source bytes");
    }

    @Test
    void anUnresolvedReservationAndAnIncompleteFinalFrameAreBothRecoverableTails() {
        assertEquals("UNTERMINATED_TRANSACTION", tail.property("case.unterminated"),
                "Complete mutations without a terminal leave the reservation unresolved");
        assertEquals("PARTIAL_FINAL_FRAME", tail.property("case.shortCommit"),
                "A short incomplete final commit is a partial record, not a corrupt one");
        assertEquals("PARTIAL_FINAL_FRAME", tail.property("case.partialBegin"),
                "A partial reservation at the final EOF is a crash tail");
    }

    @Test
    void aCompleteFrameWithABadCrcIsFatalEvenAtTheFinalEof() {
        assertEquals("CRC_MISMATCH", corruptions.property("case.flippedPayload"),
                "A corrupted payload changes the frame CRC");
        assertEquals("CRC_MISMATCH", corruptions.property("case.flippedCrc"),
                "A full-length record with a bad CRC is fatal and is never treated as a crash tail");
    }

    @Test
    void impossibleFrameLengthsFailClosedBeforeAnyRepair() {
        assertEquals("INVALID_FRAME", corruptions.property("case.hugeLength"),
                "A length beyond the configured maximum is fatal");
        assertEquals("INVALID_FRAME", corruptions.property("case.tinyLength"),
                "A length below the minimum frame length is fatal");
    }

    @Test
    void unknownRecordTypesFollowTheSkippableFlagOnly() {
        assertEquals("UNKNOWN_CORE_RECORD", corruptions.property("case.unknownCore"),
                "An unknown record without the skippable flag is fatal");
        assertEquals("CLEAN", corruptions.property("case.unknownSkippable"),
                "An unknown record with the skippable flag is tolerated under the same major version");
        assertEquals("TRANSACTION_BOUNDARY_ERROR", corruptions.property("case.skippableInside"),
                "A skippable record inside a reservation would make the commit binding ambiguous");
    }

    @Test
    void aVersionOneCoreRecordCarriesZeroFlags() {
        assertEquals("INVALID_FRAME", corruptions.property("case.recordFlags"),
                "Version-1 flags are zero except the skippable-optional bit");
    }

    @Test
    void theTransactionBoundaryStateMachineIsFailClosed() {
        assertEquals("TRANSACTION_BOUNDARY_ERROR", corruptions.property("case.duplicateBegin"),
                "A nested reservation is fatal");
        assertEquals("TRANSACTION_BOUNDARY_ERROR", corruptions.property("case.commitWithoutBegin"),
                "A mutation without a reservation is fatal");
        assertEquals("TRANSACTION_BOUNDARY_ERROR", corruptions.property("case.nonMonotonic"),
                "Transaction identities must increase monotonically, not merely be unique");
    }

    @Test
    void aCommitThatDoesNotBindItsMutationsIsFatal() {
        assertEquals("CORRUPTION", corruptions.property("case.wrongCount"),
                "A commit mutation count must equal the number of its mutation frames");
        assertEquals("CORRUPTION", corruptions.property("case.zeroCount"),
                "An empty transaction is aborted, never committed");
    }

    @Test
    void aCorruptionFindingIdentifiesItsArtifactAndAbsoluteByteOffset() {
        assertEquals("mutations/segment-0000000000000001.log", corruptions.property("reserved.artifact"),
                "A finding names the database-relative artifact");
        assertEquals("33", corruptions.property("reserved.offset"),
                "The reserved block starts at absolute byte 33 of the segment header");
        assertEquals("0", corruptions.property("reserved.expected"));
        assertEquals("1", corruptions.property("reserved.actual"));
        assertEquals("44", corruptions.property("link.offset"),
                "The previous-segment link starts at absolute byte 44 of the segment header");
    }

    @Test
    void segmentStructureLinksIdentityAndModeAreValidated() {
        assertEquals("CORRUPTION", corruptions.property("case.reserved"),
                "A non-zero reserved header byte is fatal");
        assertEquals("CORRUPTION", corruptions.property("case.interior"),
                "A short frame in an interior segment is corruption, not a tail");
        assertEquals("CORRUPTION", corruptions.property("case.gap"),
                "A gap in the segment sequence is fatal");
        assertEquals("CORRUPTION", corruptions.property("case.link"),
                "A previous-segment link that is not the immediately lower sequence is fatal");
        assertEquals("CORRUPTION", corruptions.property("case.uuid"),
                "A Database UUID mismatch across artifacts is fatal");
        assertEquals("CORRUPTION", corruptions.property("case.mode"),
                "An Integrity Mode mismatch across artifacts is fatal");
    }
}
