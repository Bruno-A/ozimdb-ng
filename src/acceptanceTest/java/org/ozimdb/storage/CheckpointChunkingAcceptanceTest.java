package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/** Pins deterministic greedy checkpoint chunking and oversized-entry failure. */
class CheckpointChunkingAcceptanceTest {

    @TempDir
    static Path directory;

    @Test
    void entriesAreGreedilyPackedNeverSplitAndAnOversizedEntryFailsClosed() throws Exception {
        Map<IntegrityMode, ModulePathProcess.Result> results =
                LogFixtureModes.run("checkpoint-chunking", directory);

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("2", result.property("chunk.count"));
            assertArrayEquals(
                    frame(3, LogBytes.concat(
                            LogBytes.unhex("01000000"), LogBytes.be32(3),
                            new byte[] {0x11}, new byte[] {0x22, 0x23}, new byte[] {0x33, 0x34, 0x35})),
                    LogBytes.unhex(result.property("chunk.0.hex")),
                    "The first three entries fit the complete 26-byte block exactly");
            assertArrayEquals(
                    frame(3, LogBytes.concat(
                            LogBytes.unhex("01000000"), LogBytes.be32(1), new byte[] {0x44, 0x45, 0x46, 0x47})),
                    LogBytes.unhex(result.property("chunk.1.hex")),
                    "The next entry starts a new block rather than splitting an entry");
            assertEquals("INVALID_FIELD", result.property("chunk.oversized"));
            assertArrayEquals(frame(2, new byte[0]), LogBytes.unhex(result.property("chunk.empty.hex")),
                    "A zero-entry type emits one 12-byte empty block");
            assertEquals("NONCANONICAL_ORDER", result.property("chunk.zeroCount.schema"));
            assertEquals("NONCANONICAL_ORDER", result.property("chunk.zeroCount.object"),
                    "A non-empty PV1 payload with count zero is not the canonical empty block");
        });
    }

    private static byte[] frame(int type, byte[] payload) {
        byte[] body = LogBytes.concat(
                LogBytes.be16(type), LogBytes.be16(0), LogBytes.be32(12L + payload.length), payload);
        int crc = LogBytes.crc32c(body, 0, body.length);
        return LogBytes.concat(body, LogBytes.be32(Integer.toUnsignedLong(crc)));
    }
}
