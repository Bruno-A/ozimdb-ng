package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the checkpoint and Manifest publication order.
 *
 * <p>The fixture publishes the genesis pair through a recording durable-storage
 * seam, so the acceptance test observes the exact operation sequence the Storage
 * Format Contract fixes: a same-directory temporary, an explicit force, an
 * atomic move or replacement, and a directory synchronization, with no copy or
 * delete fallback.</p>
 */
class GenesisPublicationAcceptanceTest {

    private static final Pattern CHECKPOINT_TEMPORARY =
            Pattern.compile("checkpoints/\\.checkpoint-0000000000000001\\.bin\\.tmp-[0-9a-f-]{36}");
    private static final Pattern MANIFEST_TEMPORARY = Pattern.compile("\\.MANIFEST\\.tmp-[0-9a-f-]{36}");

    @TempDir
    static Path directory;

    private static ModulePathProcess.Result result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModule.run("genesis-publication", directory);
    }

    @Test
    void theCheckpointIsWrittenForcedMovedAndDirectorySynchronized() {
        assertEquals("4", result.property("checkpoint.operations"));
        assertEquals("WRITE,FORCE,ATOMIC_MOVE,SYNC_DIRECTORY", result.property("checkpoint.kinds"));
        assertEquals("0", result.property("checkpoint.op.0.offset"), "The temporary is written from offset 0");
        String temporary = result.property("checkpoint.op.0.artifact");
        assertTrue(CHECKPOINT_TEMPORARY.matcher(temporary).matches(),
                "The temporary is .<target>.tmp-<uuid> in the checkpoint directory: " + temporary);
        String stripped = temporary.substring("checkpoints/.".length()).replaceFirst("\\.tmp-[0-9a-f-]{36}$", "");
        assertEquals("checkpoint-0000000000000001.bin", stripped,
                "The temporary is the same-directory temporary of the generation name");
    }

    @Test
    void theManifestIsWrittenForcedReplacedAndDirectorySynchronized() {
        assertEquals("4", result.property("manifest.operations"));
        assertEquals("WRITE,FORCE,ATOMIC_MOVE,SYNC_DIRECTORY", result.property("manifest.kinds"));
        assertEquals("0", result.property("manifest.op.0.offset"), "The temporary is written from offset 0");
        assertTrue(MANIFEST_TEMPORARY.matcher(result.property("manifest.op.0.artifact")).matches(),
                "The temporary is .MANIFEST.tmp-<uuid> in the database directory: "
                        + result.property("manifest.op.0.artifact"));
    }

    @Test
    void theMoveTargetsAreTheImmutableGenerationAndTheAuthoritativeManifest() {
        assertEquals("checkpoints/checkpoint-0000000000000001.bin", result.property("checkpoint.op.2.artifact"),
                "The atomic move targets the immutable generation name");
        assertEquals("checkpoints", result.property("checkpoint.op.3.artifact"),
                "The checkpoint directory is synchronized after the rename");
        assertEquals("MANIFEST", result.property("manifest.op.2.artifact"),
                "The atomic move replaces the authoritative MANIFEST");
        assertEquals(".", result.property("manifest.op.3.artifact"),
                "The database directory is synchronized after the replacement");
        assertEquals("checkpoint-0000000000000001.bin", result.property("checkpoint.name"));
        assertEquals("MANIFEST", result.property("manifest.name"));
    }

    @Test
    void thePublishedArtifactsBindEachOtherAndLeaveNoResidue() {
        CheckpointView checkpoint = CheckpointView.parse(LogBytes.unhex(result.property("checkpoint.hex")));
        ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));

        assertEquals("MANIFEST,checkpoints", result.property("directory.entries"),
                "Only the authoritative manifest and the checkpoint directory remain");
        assertEquals("checkpoint-0000000000000001.bin", result.property("checkpoints.entries"),
                "The temporary is gone and no residue remains");
        assertEquals(checkpoint.encodedLength(), manifest.checkpointLength());
        assertEquals(LogBytes.hex(checkpoint.digest()), LogBytes.hex(manifest.checkpointSha256()));
        assertEquals(checkpoint.sequence(), manifest.checkpointSequence());
        assertEquals(checkpoint.capturedAt(), manifest.checkpointCapturedAt());
    }

    @Test
    void anIdenticalGenerationIsAdoptedAndConfirmed() {
        assertEquals("published", result.property("republish.outcome"),
                "A byte-identical final generation is adopted without a second move");
        assertEquals("FORCE,SYNC_DIRECTORY", result.property("republish.kinds"),
                "Adoption re-forces the final and confirms its directory entry");
    }
}
