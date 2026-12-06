package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the version-1 segment header and the boundary it publishes.
 *
 * <p>The header is the first durable artifact of a database, so its exact byte
 * layout and its CRC coverage are asserted against the accepted Storage Format
 * Contract rather than against the encoder that wrote it.</p>
 */
class SegmentHeaderAcceptanceTest {

    @TempDir
    static Path directory;

    private static ModulePathProcess.Result result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModule.run("header", directory);
    }

    @Test
    void theSegmentFileUsesTheSixteenDigitContiguousName() {
        assertEquals("segment-0000000000000001.log", result.property("segment.0.name"));
        assertEquals("1", result.property("segment.count"));
    }

    @Test
    void theHeaderIsTheFiftySixByteVersion1Layout() {
        SegmentView segment = SegmentView.parse(LogBytes.unhex(result.property("segment.0.hex")));

        assertEquals(56, SegmentView.HEADER_LENGTH,
                "magic[8] major minor flags header_length uuid[16] mode reserved[3] sequence previous crc");
        assertEquals(56, segment.declaredHeaderLength(), "The declared header length is 56");
        assertEquals(1, segment.major(), "The accepted format major version is 1");
        assertEquals(0, segment.minor(), "The accepted format minor version is 0");
        assertEquals(0, segment.flags(), "Version-1 segment header flags are zero");
        assertArrayEquals(
                LogBytes.ascii("OZIMDB\r\n"),
                LogBytes.slice(segment.content(), 0, 8),
                "The magic is OZIMDB followed by CR LF");
        assertEquals(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"), segment.databaseUuid(),
                "The header carries the database UUID in network order");
        assertEquals(0, segment.integrityMode(), "NONE is integrity mode 0");
        assertArrayEquals(new byte[3], segment.reserved(), "Version-1 reserved bytes are zero");
        assertEquals(1, segment.sequence(), "Segment sequences start at one");
        assertEquals(0, segment.previousSequence(), "Genesis links to previous sequence zero");
    }

    @Test
    void theHeaderCrcCoversEveryPrecedingHeaderByte() {
        SegmentView segment = SegmentView.parse(LogBytes.unhex(result.property("segment.0.hex")));

        assertEquals(
                LogBytes.crc32c(segment.content(), 0, 52),
                segment.headerCrc(),
                "The header CRC32C covers the 52 bytes before it");
    }

    @Test
    void theReservationRecordStartsImmediatelyAfterTheHeader() {
        SegmentView segment = SegmentView.parse(LogBytes.unhex(result.property("segment.0.hex")));
        List<SegmentView.Frame> frames = segment.frames();

        assertEquals(2, frames.size(), "The scenario logs one reservation and one abort");
        SegmentView.Frame begin = frames.get(0);
        assertEquals(56, begin.offset(), "The first record starts at the header boundary");
        assertEquals(24, begin.length(), "A TRANSACTION_BEGIN frame is 24 bytes");
        assertEquals(8, begin.typeId(), "TRANSACTION_BEGIN is core record type 8");
        assertEquals(0, begin.flags(), "A reservation carries no record flags");
        assertEquals(1, begin.transactionId(), "The first reserved identity is 1");
        assertArrayEquals(new byte[] {0x01, 0x00, 0x00, 0x00}, begin.payload(),
                "A reservation payload is exactly the payload version prefix");

        SegmentView.Frame abort = frames.get(1);
        assertEquals(80, abort.offset(), "The terminal follows the reservation immediately");
        assertEquals(62, abort.length(), "An ABORT frame is 62 bytes");
        assertEquals(6, abort.typeId(), "ABORT is core record type 6");
    }
}
