package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the transaction reservation and termination sequence.
 *
 * <p>A transaction identity is consumed and forced before it is exposed, and
 * exactly one forced terminal resolves every reservation. The fixture records
 * the durable-operation order through the production seam, so the ordering is
 * observed rather than inferred.</p>
 */
class TransactionReservationAcceptanceTest {

    private static final String EMPTY_DIGEST =
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    @TempDir
    static Path directory;

    private static SegmentView segment;
    private static ModulePathProcess.Result result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModule.run("sequence", directory);
        segment = SegmentView.parse(LogBytes.unhex(result.property("segment.0.hex")));
    }

    @Test
    void theSegmentIsCreatedForcedAndDirectorySyncedBeforeTheReservationIsExposed() {
        assertEquals(
                "WRITE,FORCE,SYNC_DIRECTORY,WRITE,FORCE",
                result.property("reserve.kinds"),
                "The header is written, forced, and directory-synced before the reservation is written and forced");
        assertEquals(
                "segment-0000000000000001.log",
                result.property("reserve.lastWrite"),
                "The reservation is appended to the new segment");
    }

    @Test
    void exactlyOneTerminalFollowsEveryReservation() {
        List<SegmentView.Transaction> transactions = segment.transactions();

        assertEquals(6, transactions.size(), "The scenario reserves six transactions");
        assertEquals(
                segment.framesOfType(8).size(),
                segment.framesOfType(7).size() + segment.framesOfType(6).size(),
                "Every TRANSACTION_BEGIN has exactly one COMMIT or ABORT");
        assertEquals(2, segment.framesOfType(7).size(), "Two transactions committed");
        assertEquals(4, segment.framesOfType(6).size(), "Four reservations were aborted");
        for (SegmentView.Transaction transaction : transactions) {
            assertEquals(1, segment.framesOfType(7).stream()
                    .filter(frame -> frame.transactionId() == transaction.transactionId())
                    .count() + segment.framesOfType(6).stream()
                    .filter(frame -> frame.transactionId() == transaction.transactionId())
                    .count(), "Each reservation has exactly one terminal");
        }
    }

    @Test
    void everyAbortBindsTheRetainedMutationFramesAndNeverAdvancesAnything() {
        for (SegmentView.Transaction transaction : segment.transactions()) {
            SegmentView.Frame terminal = transaction.terminal();
            if (!terminal.isAbort()) {
                continue;
            }
            byte[] payload = terminal.payload();
            assertEquals(62, terminal.length(), "An ABORT frame is 20 bytes of envelope and 42 of payload");
            assertEquals(1, LogBytes.u8(payload, 4), "Explicit rollback is abort reason 1");
            assertEquals(0, LogBytes.u8(payload, 5), "The abort reserved byte is zero");
            assertEquals(
                    transaction.mutations().size(),
                    LogBytes.u32(payload, 6),
                    "The abort counts only its complete valid mutation frames");
            assertArrayEquals(
                    SegmentView.mutationDigest(transaction.mutations()),
                    LogBytes.slice(payload, 10, 32),
                    "The abort digest covers the same frames as a commit would");
        }
    }

    @Test
    void anAbortWithoutMutationsCarriesTheEmptyDigest() {
        SegmentView.Transaction empty = segment.transactions().stream()
                .filter(transaction -> transaction.mutations().isEmpty())
                .findFirst()
                .orElseThrow(() -> new AssertionError("The scenario reserves an empty transaction"));

        assertEquals(0, LogBytes.u32(empty.terminal().payload(), 6), "An empty abort counts zero mutations");
        assertArrayEquals(
                LogBytes.unhex(EMPTY_DIGEST),
                LogBytes.slice(empty.terminal().payload(), 10, 32),
                "Zero mutations use the SHA-256 digest of the empty input");
    }

    @Test
    void aTerminatedTransactionHandleIsUnusable() {
        assertEquals(
                "rejected:IllegalStateException",
                result.property("late.outcome"),
                "A terminated reservation accepts no further mutation");
    }
}
