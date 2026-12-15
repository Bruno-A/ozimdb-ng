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
        IntegrityModes.each(scan, (mode, result) -> {
            assertEquals("CLEAN", result.property("scan.tail"));
            assertEquals("2", result.property("scan.commits"), "Two commits are fully validated");
            assertEquals("2", result.property("scan.mutations"), "Two mutation records are validated");
            assertEquals("2", result.property("scan.highWater"),
                    "Both committed identities are reserved identities");
            assertEquals("2", result.property("scan.committed"), "The latest commit is transaction 2");
            assertEquals("2", result.property("scan.oidHighWater"),
                    "The greatest committed OID is 2");
            assertEquals("0", result.property("scan.indexHighWater"),
                    "No index was ever defined");
            assertEquals("1", result.property("scan.segment"), "The log holds one segment");
            assertEquals("6", result.property("scan.records"),
                    "Two reservations, two mutations, and two commits");
            assertEquals("true", result.property("scan.unchanged"),
                    "A scan never modifies the source bytes");
        });
    }

    @Test
    void anUnresolvedReservationAndAnIncompleteFinalFrameAreBothRecoverableTails() {
        IntegrityModes.each(tail, (mode, result) -> {
            assertEquals("UNTERMINATED_TRANSACTION", result.property("case.unterminated"),
                    "Complete mutations without a terminal leave the reservation unresolved");
            assertEquals("PARTIAL_FINAL_FRAME", result.property("case.shortCommit"),
                    "A short incomplete final commit is a partial record, not a corrupt one,");
            assertEquals("PARTIAL_FINAL_FRAME", result.property("case.partialBegin"),
                    "A partial reservation at the final EOF is a crash tail");
        });
    }

    @Test
    void aCompleteFrameWithABadCrcIsFatalEvenAtTheFinalEof() {
        IntegrityModes.each(corruptions, (mode, result) -> {
            assertEquals("CRC_MISMATCH", result.property("case.flippedPayload"),
                    "A corrupted payload changes the frame CRC");
            assertEquals("CRC_MISMATCH", result.property("case.flippedCrc"),
                    "A full-length record with a bad CRC is fatal and is never treated as a crash tail");
        });
    }

    @Test
    void impossibleFrameLengthsFailClosedBeforeAnyRepair() {
        IntegrityModes.each(corruptions, (mode, result) -> {
            assertEquals("INVALID_FRAME", result.property("case.hugeLength"),
                    "A length beyond the configured maximum is fatal");
            assertEquals("INVALID_FRAME", result.property("case.tinyLength"),
                    "A length below the minimum frame length is fatal");
        });
    }

    @Test
    void aTrailingZeroRegionIsAnInvalidRecordNeverACrashTail() {
        IntegrityModes.each(corruptions, (mode, result) -> {
            assertEquals("INVALID_FRAME", result.property("case.trailingZeros"),
                    "A preallocated zero region after the last frame is an invalid record");
            assertEquals("INVALID_FRAME", result.property("case.trailingZeroBytes"),
                    "Even three trailing zero bytes are never a recoverable crash tail");
        });
    }

    @Test
    void aMultiDefineTransactionOutsideTheFirstTransactionIsCorruption() {
        IntegrityModes.each(corruptions, (mode, result) ->
                assertEquals("ORDERING_VIOLATION", result.property("case.multiDefine"),
                        "Two SCHEMA_DEFINE records for one Class ID are the State Restore import shape "
                                + "and belong only to the first transaction of a log"));
    }

    @Test
    void aReadFailureDuringVerificationIsEnvironmentalNeverCorruptionOrSuccess() {
        IntegrityModes.each(corruptions, (mode, result) ->
                assertEquals("IO_ERROR", result.property("case.readFailure"),
                        "A read failure during verification reports IO_ERROR, not a corruption"
                                + " finding, a valid scan, or a silent skip"));
    }

    @Test
    void aProviderFailureDuringVerificationIsEnvironmentalNeverCorruptionOrSuccess() {
        IntegrityModes.each(corruptions, (mode, result) ->
                assertEquals("IO_ERROR", result.property("case.providerFailure"),
                        "A digest provider failure during verification reports IO_ERROR, not a"
                                + " corruption finding, a valid scan, or a silent skip"));
    }

    @Test
    void unknownRecordTypesFollowTheSkippableFlagOnly() {
        IntegrityModes.each(corruptions, (mode, result) -> {
            assertEquals("UNKNOWN_CORE_RECORD", result.property("case.unknownCore"),
                    "An unknown record without the skippable flag is fatal");
            assertEquals("CLEAN", result.property("case.unknownSkippable"),
                    "An unknown record with the skippable flag is tolerated under the same major version");
            assertEquals("TRANSACTION_BOUNDARY_ERROR", result.property("case.skippableInside"),
                    "A skippable record inside a reservation would make the commit binding ambiguous");
        });
    }

    @Test
    void aVersionOneCoreRecordCarriesZeroFlags() {
        IntegrityModes.each(corruptions, (mode, result) ->
                assertEquals("INVALID_FRAME", result.property("case.recordFlags"),
                        "Version-1 flags are zero except the skippable-optional bit"));
    }

    @Test
    void theTransactionBoundaryStateMachineIsFailClosed() {
        IntegrityModes.each(corruptions, (mode, result) -> {
            assertEquals("TRANSACTION_BOUNDARY_ERROR", result.property("case.duplicateBegin"),
                    "A nested reservation is fatal");
            assertEquals("TRANSACTION_BOUNDARY_ERROR", result.property("case.commitWithoutBegin"),
                    "A mutation without a reservation is fatal");
            assertEquals("TRANSACTION_BOUNDARY_ERROR", result.property("case.nonMonotonic"),
                    "Transaction identities must increase monotonically, not merely be unique");
        });
    }

    @Test
    void aCommitThatDoesNotBindItsMutationsIsFatal() {
        IntegrityModes.each(corruptions, (mode, result) -> {
            assertEquals("CORRUPTION", result.property("case.wrongCount"),
                    "A commit mutation count must equal the number of its mutation frames");
            assertEquals("CORRUPTION", result.property("case.zeroCount"),
                    "An empty transaction is aborted, never committed,");
        });
    }

    @Test
    void aCorruptionFindingIdentifiesItsArtifactAndAbsoluteByteOffset() {
        IntegrityModes.each(corruptions, (mode, result) -> {
            assertEquals("mutations/segment-0000000000000001.log", result.property("reserved.artifact"),
                    "A finding names the database-relative artifact");
            assertEquals("33", result.property("reserved.offset"),
                    "The reserved block starts at absolute byte 33 of the segment header");
            assertEquals("0", result.property("reserved.expected"));
            assertEquals("1", result.property("reserved.actual"));
            assertEquals("44", result.property("link.offset"),
                    "The previous-segment link starts at absolute byte 44 of the segment header");
        });
    }

    @Test
    void segmentStructureLinksIdentityAndModeAreValidated() {
        IntegrityModes.each(corruptions, (mode, result) -> {
            assertEquals("CORRUPTION", result.property("case.reserved"),
                    "A non-zero reserved header byte is fatal");
            assertEquals("CORRUPTION", result.property("case.interior"),
                    "A short frame in an interior segment is corruption, not a tail,");
            assertEquals("CORRUPTION", result.property("case.gap"),
                    "A gap in the segment sequence is fatal");
            assertEquals("CORRUPTION", result.property("case.link"),
                    "A previous-segment link that is not the immediately lower sequence is fatal");
            assertEquals("CORRUPTION", result.property("case.uuid"),
                    "A Database UUID mismatch across artifacts is fatal");
            assertEquals("CORRUPTION", result.property("case.mode"),
                    "An Integrity Mode mismatch across artifacts is fatal");
        });
    }
}
