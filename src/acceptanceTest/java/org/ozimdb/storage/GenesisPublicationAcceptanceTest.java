package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the checkpoint and Manifest publication order.
 *
 * <p>The fixture publishes the genesis pair through a recording durable-storage
 * seam, so the acceptance test observes the exact operation sequence the Storage
 * Format Contract fixes: a same-directory temporary, an explicit force, an
 * atomic move or replacement, and a directory synchronization, with no copy or
 * delete fallback. The fixture takes the Integrity Mode under test, so the
 * publication order proves the same outcome in all three modes.</p>
 */
class GenesisPublicationAcceptanceTest {

    private static final Pattern CHECKPOINT_TEMPORARY =
            Pattern.compile("checkpoints/\\.checkpoint-0000000000000001\\.bin\\.tmp-[0-9a-f-]{36}");
    private static final Pattern MANIFEST_TEMPORARY = Pattern.compile("\\.MANIFEST\\.tmp-[0-9a-f-]{36}");

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("genesis-publication", directory);
    }

    @Test
    void theCheckpointIsWrittenForcedMovedAndDirectorySynchronized() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("4", output.property("checkpoint.operations"), "in " + mode);
            assertEquals("WRITE,FORCE,ATOMIC_MOVE,SYNC_DIRECTORY", output.property("checkpoint.kinds"),
                    "in " + mode);
            assertEquals("0", output.property("checkpoint.op.0.offset"),
                    "The temporary is written from offset 0 in " + mode);
            String temporary = output.property("checkpoint.op.0.artifact");
            assertTrue(CHECKPOINT_TEMPORARY.matcher(temporary).matches(),
                    "The temporary is .<target>.tmp-<uuid> in the checkpoint directory: " + temporary);
            String stripped = temporary.substring("checkpoints/.".length()).replaceFirst("\\.tmp-[0-9a-f-]{36}$", "");
            assertEquals("checkpoint-0000000000000001.bin", stripped,
                    "The temporary is the same-directory temporary of the generation name in " + mode);
        });
    }

    @Test
    void theManifestIsWrittenForcedReplacedAndDirectorySynchronized() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("4", output.property("manifest.operations"), "in " + mode);
            assertEquals("WRITE,FORCE,ATOMIC_MOVE,SYNC_DIRECTORY", output.property("manifest.kinds"),
                    "in " + mode);
            assertEquals("0", output.property("manifest.op.0.offset"),
                    "The temporary is written from offset 0 in " + mode);
            assertTrue(MANIFEST_TEMPORARY.matcher(output.property("manifest.op.0.artifact")).matches(),
                    "The temporary is .MANIFEST.tmp-<uuid> in the database directory: "
                            + output.property("manifest.op.0.artifact"));
        });
    }

    @Test
    void theMoveTargetsAreTheImmutableGenerationAndTheAuthoritativeManifest() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("checkpoints/checkpoint-0000000000000001.bin",
                    output.property("checkpoint.op.2.artifact"),
                    "The atomic move targets the immutable generation name in " + mode);
            assertEquals("checkpoints", output.property("checkpoint.op.3.artifact"),
                    "The checkpoint directory is synchronized after the rename in " + mode);
            assertEquals("MANIFEST", output.property("manifest.op.2.artifact"),
                    "The atomic move replaces the authoritative MANIFEST in " + mode);
            assertEquals(".", output.property("manifest.op.3.artifact"),
                    "The database directory is synchronized after the replacement in " + mode);
            assertEquals("checkpoint-0000000000000001.bin", output.property("checkpoint.name"), "in " + mode);
            assertEquals("MANIFEST", output.property("manifest.name"), "in " + mode);
        });
    }

    @Test
    void thePublishedArtifactsBindEachOtherAndLeaveNoResidue() {
        LogFixtureModes.each(result, (mode, output) -> {
            CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(output.property("checkpoint.hex")));
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(output.property("manifest.hex")));

            assertEquals("MANIFEST,checkpoints", output.property("directory.entries"),
                    "Only the authoritative manifest and the checkpoint directory remain in " + mode);
            assertEquals("checkpoint-0000000000000001.bin", output.property("checkpoints.entries"),
                    "The temporary is gone and no residue remains in " + mode);
            assertEquals(checkpoint.encodedLength(), manifest.checkpointLength(), "in " + mode);
            assertEquals(LogBytes.hex(checkpoint.digest()), LogBytes.hex(manifest.checkpointSha256()), "in " + mode);
            assertEquals(checkpoint.sequence(), manifest.checkpointSequence(), "in " + mode);
            assertEquals(checkpoint.capturedAt(), manifest.checkpointCapturedAt(), "in " + mode);
        });
    }

    @Test
    void anIdenticalGenerationIsAdoptedAndConfirmed() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("published", output.property("republish.outcome"),
                    "A byte-identical final generation is adopted without a second move in " + mode);
            assertEquals("FORCE,SYNC_DIRECTORY", output.property("republish.kinds"),
                    "Adoption re-forces the final and confirms its directory entry in " + mode);
        });
    }

    @Test
    void thePublishedPairCarriesTheIntegrityModeUnderTest() {
        LogFixtureModes.each(result, (mode, output) -> {
            CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(output.property("checkpoint.hex")));
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(output.property("manifest.hex")));
            int expected = switch (mode) {
                case NONE -> CheckpointView.MODE_NONE;
                case HASH_CHAIN -> CheckpointView.MODE_HASH_CHAIN;
                case SIGNED_HASH_CHAIN -> CheckpointView.MODE_SIGNED_HASH_CHAIN;
            };

            assertEquals(expected, checkpoint.integrityMode(),
                    "The genesis checkpoint carries the integrity mode under test in " + mode);
            assertEquals(expected, manifest.integrityMode(),
                    "The initial Manifest carries the integrity mode under test in " + mode);
            assertEquals(mode == IntegrityMode.SIGNED_HASH_CHAIN
                            ? LogFixtureModes.ENVELOPE_LENGTH + LogFixtureModes.KEY_ID_LENGTH
                            : 0,
                    checkpoint.signatureLength(),
                    "Only signed mode signs the genesis checkpoint in " + mode);
            assertEquals(mode == IntegrityMode.SIGNED_HASH_CHAIN
                            ? LogFixtureModes.ENVELOPE_LENGTH + LogFixtureModes.KEY_ID_LENGTH
                            : 0,
                    manifest.signatureLength(),
                    "Only signed mode signs the initial Manifest in " + mode);
        });
    }
}
