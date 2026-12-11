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
 * Proves the version-1 mutation record envelope and payload framing.
 *
 * <p>Frame lengths, type identifiers, transaction identities, CRCs, and the
 * {@code PV1} payload prefix are fixed by the Storage Format Contract, so the
 * expected values here are derived from that contract and not from the writer.
 * The fixture takes the Integrity Mode under test, so the framing proves the
 * same outcome in all three modes: only the commit record carries the
 * mode-specific extension.</p>
 */
class RecordFramingAcceptanceTest {

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;
    private static Map<IntegrityMode, SegmentView> segment;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("frames", directory);
        segment = new EnumMap<>(IntegrityMode.class);
        for (Map.Entry<IntegrityMode, ModulePathProcess.Result> entry : result.entrySet()) {
            segment.put(entry.getKey(),
                    SegmentView.parse(LogBytes.unhex(entry.getValue().property("segment.0.hex"))));
        }
    }

    @Test
    void theEnvelopeIsLengthThenTypeThenFlagsThenTransactionThenPayloadThenCrc() {
        LogFixtureModes.each(result, (mode, output) -> {
            SegmentView view = segment.get(mode);
            List<SegmentView.Frame> frames = view.frames();

            assertEquals(4, frames.size(),
                    "The scenario logs a reservation, two mutations, and a commit in " + mode);
            assertEquals(56, frames.get(0).offset(),
                    "The reservation starts at the header boundary in " + mode);
            assertEquals(80, frames.get(1).offset(),
                    "The first mutation follows the 24-byte reservation in " + mode);
            assertEquals(130, frames.get(2).offset(),
                    "The second mutation follows the 50-byte first mutation in " + mode);
            assertEquals(174, frames.get(3).offset(),
                    "The commit follows the 44-byte second mutation in " + mode);

            assertEquals(8, frames.get(0).typeId(), "TRANSACTION_BEGIN is type 8 in " + mode);
            assertEquals(4, frames.get(1).typeId(), "OBJECT_PUT is type 4 in " + mode);
            assertEquals(5, frames.get(2).typeId(), "OBJECT_DELETE is type 5 in " + mode);
            assertEquals(7, frames.get(3).typeId(), "COMMIT is type 7 in " + mode);
            assertEquals(250 + LogFixtureModes.expectedExtensionLength(mode), view.length(),
                    "The segment ends exactly after the commit frame in " + mode);
            for (SegmentView.Frame frame : frames) {
                assertEquals(0, frame.flags(), "Version-1 records carry zero flags in " + mode);
                assertEquals(1, frame.transactionId(),
                        "Every record of the transaction carries its identity in " + mode);
            }
        });
    }

    @Test
    void theTotalFrameLengthIncludesTheLengthFieldThenHeaderThenPayloadThenCrc() {
        LogFixtureModes.each(result, (mode, output) -> {
            SegmentView view = segment.get(mode);
            for (SegmentView.Frame frame : view.frames()) {
                assertEquals(
                        LogBytes.u32(view.content(), frame.offset()),
                        frame.length(),
                        "total_frame_length includes the length field, header, payload, and CRC in " + mode);
                assertEquals(16 + frame.payload().length + 4, frame.length(),
                        "A frame is the 16-byte header, the payload, and the 4-byte CRC in " + mode);
                assertEquals(
                        LogBytes.crc32c(view.content(), frame.offset(), frame.length() - 4),
                        (int) LogBytes.u32(view.content(), frame.offset() + frame.length() - 4),
                        "The CRC covers the length field through the payload in " + mode);
            }
        });
    }

    @Test
    void everyTypedPayloadBeginsWithTheExactPayloadVersionPrefix() {
        LogFixtureModes.each(result, (mode, output) -> {
            for (SegmentView.Frame frame : segment.get(mode).frames()) {
                SegmentView.assertPayloadPrefix(frame.payload());
            }
        });
    }

    @Test
    void theObjectPutCarriesItsFixedOuterMetadataThenTheOpaqueBody() {
        LogFixtureModes.each(result, (mode, output) -> {
            SegmentView.Frame put = segment.get(mode).frames().get(1);
            byte[] payload = put.payload();

            assertEquals(30, payload.length,
                    "PV1 plus OID, Class ID, version, field count, and a two-byte body in " + mode);
            assertEquals(7, LogBytes.u64(payload, 4), "The OID follows the payload version prefix in " + mode);
            assertEquals(3, LogBytes.u64(payload, 12), "The Class ID follows the OID in " + mode);
            assertEquals(2, LogBytes.u32(payload, 20), "The schema version follows the Class ID in " + mode);
            assertEquals(1, LogBytes.u32(payload, 24), "The field count follows the schema version in " + mode);
            assertArrayEquals(new byte[] {0x01, 0x02}, LogBytes.slice(payload, 28, 2),
                    "The remaining payload is the opaque codec body in " + mode);
        });
    }

    @Test
    void theObjectDeleteCarriesOnlyItsFixedOuterMetadata() {
        LogFixtureModes.each(result, (mode, output) -> {
            SegmentView.Frame delete = segment.get(mode).frames().get(2);
            byte[] payload = delete.payload();

            assertEquals(24, payload.length,
                    "PV1 plus OID, Class ID, and last schema version in " + mode);
            assertEquals(9, LogBytes.u64(payload, 4), "The OID follows the payload version prefix in " + mode);
            assertEquals(3, LogBytes.u64(payload, 12), "The Class ID follows the OID in " + mode);
            assertEquals(2, LogBytes.u32(payload, 20), "The last schema version ends the payload in " + mode);
        });
    }

    @Test
    void theCommitBindsTheExactOrderedMutationFrames() {
        LogFixtureModes.each(result, (mode, output) -> {
            SegmentView view = segment.get(mode);
            SegmentView.Transaction transaction = view.transactions().get(0);
            List<SegmentView.Frame> mutations = transaction.mutations();
            byte[] digest = SegmentView.mutationDigest(mutations);
            byte[] payload = transaction.terminal().payload();
            int extension = LogFixtureModes.expectedExtensionLength(mode);

            assertEquals(2, mutations.size(), "Both mutations precede the commit in " + mode);
            assertEquals(output.property("transaction.digest"), LogBytes.hex(digest),
                    "The mutation digest is SHA-256 over the exact ordered frames in " + mode);
            assertEquals(2, LogBytes.u32(payload, 16),
                    "The commit carries the mutation count in " + mode);
            assertArrayEquals(digest, LogBytes.slice(payload, 20, 32),
                    "The commit carries the mutation digest over its mutation frames in " + mode);
            assertEquals(56 + extension, payload.length,
                    "PV1, timestamp, count, digest, and the mode extension in " + mode);
            assertEquals(extension, LogBytes.u32(payload, 52),
                    "The commit carries the extension length its mode requires in " + mode);
            assertEquals(1_700_000_000L, LogBytes.u64(payload, 4),
                    "The commit carries the engine timestamp seconds in " + mode);
            assertEquals(123_456_789L, LogBytes.u32(payload, 12),
                    "The commit carries the timestamp nanoseconds in " + mode);
        });
    }

    @Test
    void theReservationIsExcludedFromTheMutationDigest() {
        LogFixtureModes.each(result, (mode, output) -> {
            SegmentView view = segment.get(mode);
            SegmentView.Transaction transaction = view.transactions().get(0);
            byte[] withBegin = SegmentView.mutationDigest(List.of(
                    view.frames().get(0), view.frames().get(1), view.frames().get(2)));
            byte[] withoutBegin = SegmentView.mutationDigest(transaction.mutations());

            assertEquals(false, java.util.Arrays.equals(withBegin, withoutBegin),
                    "Including the reservation changes the digest, so it is excluded by contract in " + mode);
            assertArrayEquals(withoutBegin, LogBytes.slice(transaction.terminal().payload(), 20, 32),
                    "The commit binds only the mutation frames in " + mode);
        });
    }
}
