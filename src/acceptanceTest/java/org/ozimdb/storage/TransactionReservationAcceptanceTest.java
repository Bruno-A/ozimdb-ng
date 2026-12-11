package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the transaction reservation and termination sequence.
 *
 * <p>A transaction identity is consumed and forced before it is exposed, and
 * exactly one forced terminal resolves every reservation. The fixture records
 * the durable-operation order through the production seam, so the ordering is
 * observed rather than inferred. The fixture takes the Integrity Mode under
 * test, so the reservation proves the same outcome in all three modes.</p>
 */
class TransactionReservationAcceptanceTest {

    private static final String EMPTY_DIGEST =
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, SegmentView> segment;
    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("sequence", directory);
        segment = new EnumMap<>(IntegrityMode.class);
        for (Map.Entry<IntegrityMode, ModulePathProcess.Result> entry : result.entrySet()) {
            segment.put(entry.getKey(),
                    SegmentView.parse(LogBytes.unhex(entry.getValue().property("segment.0.hex"))));
        }
    }

    @Test
    void theSegmentIsCreatedForcedAndDirectorySyncedBeforeTheReservationIsExposed() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals(
                    "WRITE,FORCE,SYNC_DIRECTORY,WRITE,FORCE",
                    output.property("reserve.kinds"),
                    "The header is written, forced, and directory-synced before the reservation is written "
                            + "and forced in " + mode);
            assertEquals(
                    "segment-0000000000000001.log",
                    output.property("reserve.lastWrite"),
                    "The reservation is appended to the new segment in " + mode);
        });
    }

    @Test
    void exactlyOneTerminalFollowsEveryReservation() {
        LogFixtureModes.each(result, (mode, output) -> {
            SegmentView view = segment.get(mode);
            List<SegmentView.Transaction> transactions = view.transactions();

            assertEquals(6, transactions.size(), "The scenario reserves six transactions in " + mode);
            assertEquals(
                    view.framesOfType(8).size(),
                    view.framesOfType(7).size() + view.framesOfType(6).size(),
                    "Every TRANSACTION_BEGIN has exactly one COMMIT or ABORT in " + mode);
            assertEquals(2, view.framesOfType(7).size(), "Two transactions committed in " + mode);
            assertEquals(4, view.framesOfType(6).size(), "Four reservations were aborted in " + mode);
            for (SegmentView.Transaction transaction : transactions) {
                assertEquals(1, view.framesOfType(7).stream()
                        .filter(frame -> frame.transactionId() == transaction.transactionId())
                        .count() + view.framesOfType(6).stream()
                        .filter(frame -> frame.transactionId() == transaction.transactionId())
                        .count(), "Each reservation has exactly one terminal in " + mode);
            }
        });
    }

    @Test
    void everyAbortBindsTheRetainedMutationFramesAndNeverAdvancesAnything() {
        LogFixtureModes.each(result, (mode, output) -> {
            for (SegmentView.Transaction transaction : segment.get(mode).transactions()) {
                SegmentView.Frame terminal = transaction.terminal();
                if (!terminal.isAbort()) {
                    continue;
                }
                byte[] payload = terminal.payload();
                assertEquals(62, terminal.length(),
                        "An ABORT frame is 20 bytes of envelope and 42 of payload in " + mode);
                assertEquals(1, LogBytes.u8(payload, 4),
                        "Explicit rollback is abort reason 1 in " + mode);
                assertEquals(0, LogBytes.u8(payload, 5),
                        "The abort reserved byte is zero in " + mode);
                assertEquals(
                        transaction.mutations().size(),
                        LogBytes.u32(payload, 6),
                        "The abort counts only its complete valid mutation frames in " + mode);
                assertArrayEquals(
                        SegmentView.mutationDigest(transaction.mutations()),
                        LogBytes.slice(payload, 10, 32),
                        "The abort digest covers the same frames as a commit would in " + mode);
            }
        });
    }

    @Test
    void anAbortWithoutMutationsCarriesTheEmptyDigest() {
        LogFixtureModes.each(result, (mode, output) -> {
            SegmentView.Transaction empty = segment.get(mode).transactions().stream()
                    .filter(transaction -> transaction.mutations().isEmpty())
                    .findFirst()
                    .orElseThrow(() -> new AssertionError(
                            "The scenario reserves an empty transaction in " + mode));

            assertEquals(0, LogBytes.u32(empty.terminal().payload(), 6),
                    "An empty abort counts zero mutations in " + mode);
            assertArrayEquals(
                    LogBytes.unhex(EMPTY_DIGEST),
                    LogBytes.slice(empty.terminal().payload(), 10, 32),
                    "Zero mutations use the SHA-256 digest of the empty input in " + mode);
        });
    }

    @Test
    void aTerminatedTransactionHandleIsUnusable() {
        LogFixtureModes.each(result, (mode, output) ->
                assertEquals(
                        "rejected:IllegalStateException",
                        output.property("late.outcome"),
                        "A terminated reservation accepts no further mutation in " + mode));
    }
}
