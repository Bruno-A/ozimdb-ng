package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves non-genesis capture, Manifest binding, and checkpoint-aware replay. */
class CheckpointCaptureAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void captureFreezesTheCutAndReopenReplaysOnlyLaterCommits() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace,
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=capture"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());
            CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(result.property("checkpoint.2.hex")));
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));

            assertEquals(2, checkpoint.sequence(), "The first non-genesis generation follows genesis");
            assertEquals(1, checkpoint.transactionId(), "The cut is the first committed state");
            assertEquals(2, checkpoint.transactionHighWater(),
                    "The later ABORT reservation is included without fabricating committed state");
            assertEquals(1, checkpoint.schemaCount());
            assertEquals(0, checkpoint.indexCount());
            assertEquals(2, checkpoint.objectCount());
            assertEquals(2, checkpoint.oidHighWater());
            assertEquals(0, checkpoint.indexHighWater());
            assertEquals(2, manifest.checkpointSequence());
            assertEquals(1, manifest.transactionId());
            assertEquals(checkpoint.capturedAt(), manifest.checkpointCapturedAt(),
                    "The capture timestamp is copied exactly into the Manifest");
            assertEquals(checkpoint.encodedLength(), manifest.checkpointLength());
            assertArrayEquals(checkpoint.digest(), manifest.checkpointSha256());

            assertEquals("A0|0", result.property("pinned.before"));
            assertEquals("A0|0", result.property("pinned.after"),
                    "Publication and later commits never invalidate a pinned reader");
            assertEquals("1", result.property("pinned.snapshot"));
            assertEquals("A1|1", result.property("fresh.after"));
            assertEquals("3", result.property("fresh.snapshot"));
            assertEquals("3", result.property("reopen.snapshot"));
            assertEquals("A1|1", result.property("reopen.person"),
                    "The post-capture commit is replayed after the checkpoint");
            assertEquals("B0|0", result.property("reopen.other"),
                    "Captured objects are not overwritten by replaying pre-capture history");
        });

    }

    @Test
    void checkpointContentMatchesTheIndependentCanonicalVector() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("content-database"),
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory, options),
                "scenario=capture"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());
            CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(result.property("checkpoint.2.hex")));
            List<CheckpointView.Block> blocks = checkpoint.blocks();

            assertEquals(3, blocks.size());
            assertEquals(1, blocks.get(0).type());
            assertEquals(2, blocks.get(1).type());
            assertEquals(3, blocks.get(2).type());
            byte[] person = text("org.ozimdb.test.checkpoint.Person");
            byte[] expectedSchema = LogBytes.concat(
                    LogBytes.unhex("01000000"), LogBytes.be32(2),
                    LogBytes.unhex("01"), u64(1), LogBytes.be32(1),
                    LogBytes.unhex("00"), LogBytes.unhex("01"), person,
                    LogBytes.be32(2),
                    u64(1), text("name"), LogBytes.unhex("2100"), LogBytes.be32(0),
                    u64(2), text("age"), LogBytes.unhex("0400"), LogBytes.be32(0),
                    LogBytes.unhex("02"), u64(1), LogBytes.be32(1), LogBytes.unhex("01"), person);
            assertArrayEquals(expectedSchema, blocks.get(0).payload(),
                    "Descriptors precede the current binding and retain the exact scalar grammar");
            assertEquals(12, blocks.get(1).length());
            assertEquals(0, blocks.get(1).payload().length,
                    "The empty index type is the 12-byte empty block, not a PV1 payload");

            byte[] expectedObjects = LogBytes.concat(
                    LogBytes.unhex("01000000"), LogBytes.be32(2),
                    u64(1), u64(1), LogBytes.be32(1), LogBytes.be32(2),
                    u64(1), LogBytes.unhex("05"), text("A0"),
                    u64(2), LogBytes.unhex("0204"), LogBytes.be32(0),
                    u64(2), u64(1), LogBytes.be32(1), LogBytes.be32(2),
                    u64(1), LogBytes.unhex("05"), text("B0"),
                    u64(2), LogBytes.unhex("0204"), LogBytes.be32(0));
            assertArrayEquals(expectedObjects, blocks.get(2).payload(),
                    "Live objects are complete ObjectBody entries in ascending OID order");
            assertArrayEquals(
                    LogBytes.sha256(LogBytes.slice(
                            checkpoint.bytes(), 0, CheckpointView.HEADER_LENGTH + (int) checkpoint.contentLength())),
                    checkpoint.digest(),
                    "The trailer SHA-256 covers the header and every ordered block");
        });

    }

    private static byte[] text(String value) {
        byte[] utf8 = value.getBytes(StandardCharsets.UTF_8);
        return LogBytes.concat(LogBytes.be32(utf8.length), utf8);
    }

    private static byte[] u64(long value) {
        return ByteBuffer.allocate(8).putLong(value).array();
    }
}
