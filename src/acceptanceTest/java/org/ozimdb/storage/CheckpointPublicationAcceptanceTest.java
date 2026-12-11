package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves the exact non-genesis checkpoint and Manifest publication order. */
class CheckpointPublicationAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void publicationUsesTheRequiredDurableSequenceWithoutFallback() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace,
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=order",
                "watch=true"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());

            int count = Integer.parseInt(result.property("op.count"));
            int start = -1;
            for (int index = 0; index < count; index++) {
                if (result.property("op." + index + ".kind").equals("WRITE")
                        && result.property("op." + index + ".artifact")
                                .startsWith("checkpoints/.checkpoint-0000000000000002.bin.tmp-")) {
                    start = index;
                    break;
                }
            }
            assertTrue(start >= 0, "The non-genesis temporary checkpoint is written");
            assertOperation(result, start, "WRITE", "checkpoints/.checkpoint-0000000000000002.bin.tmp-");
            assertOperation(result, start + 1, "FORCE", "checkpoints/.checkpoint-0000000000000002.bin.tmp-");
            assertOperation(result, start + 2, "ATOMIC_MOVE", "checkpoints/checkpoint-0000000000000002.bin");
            assertOperation(result, start + 3, "SYNC_DIRECTORY", "checkpoints");
            assertOperation(result, start + 4, "WRITE", ".MANIFEST.tmp-");
            assertOperation(result, start + 5, "FORCE", ".MANIFEST.tmp-");
            assertOperation(result, start + 6, "ATOMIC_MOVE", "MANIFEST");
            assertOperation(result, start + 7, "SYNC_DIRECTORY", ".");

            for (int index = 0; index < count; index++) {
                assertTrue(List.of("WRITE", "TRUNCATE", "FORCE", "ATOMIC_MOVE", "SYNC_DIRECTORY",
                                "PUBLISH_COMMIT", "RELEASE_LOCK")
                        .contains(result.property("op." + index + ".kind")));
                if (result.property("op." + index + ".kind").equals("TRUNCATE")) {
                    assertEquals("LOCK", result.property("op." + index + ".artifact"),
                            "No checkpoint or Manifest fallback truncates an authoritative artifact");
                }
            }
        });

    }

    private static void assertOperation(
            ModulePathProcess.Result result, int index, String kind, String artifactFragment) {
        assertEquals(kind, result.property("op." + index + ".kind"), "operation " + index);
        assertTrue(result.property("op." + index + ".artifact").contains(artifactFragment),
                "operation " + index + " addresses " + artifactFragment);
    }
}
