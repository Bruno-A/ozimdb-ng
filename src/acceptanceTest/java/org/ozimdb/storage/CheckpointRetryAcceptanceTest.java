package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves bounded immutable retry and identical-final adoption. */
class CheckpointRetryAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void aKnownPreManifestFailureRetriesTheSameFrozenGenerationOnce() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace,
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=retry",
                "watch=true"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());
            assertEquals("2", result.property("checkpoint.count"),
                    "Retry never allocates or publishes another generation");
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("manifest.hex")));
            assertEquals(2, manifest.checkpointSequence());
            assertEquals(1, manifest.transactionId());
            assertEquals("1", result.property("manifest.temporary.count"),
                    "The failed temporary is retained rather than deleted");
            assertArrayEquals(
                    LogBytes.unhex(result.property("manifest.temporary.0.hex")),
                    LogBytes.unhex(result.property("manifest.hex")),
                    "The retry publishes exactly the frozen Manifest bytes");

            int operations = Integer.parseInt(result.property("op.count"));
            int manifestMoves = 0;
            int adoptedForce = 0;
            int adoptedSync = 0;
            boolean generationMoved = false;
            for (int index = 0; index < operations; index++) {
                String kind = result.property("op." + index + ".kind");
                String artifact = result.property("op." + index + ".artifact");
                if (kind.equals("ATOMIC_MOVE") && artifact.equals("MANIFEST")) {
                    manifestMoves++;
                }
                if (kind.equals("ATOMIC_MOVE") && artifact.equals("checkpoints/checkpoint-0000000000000002.bin")) {
                    generationMoved = true;
                }
                if (kind.equals("FORCE") && artifact.equals("checkpoints/checkpoint-0000000000000002.bin")) {
                    adoptedForce++;
                }
                if (generationMoved && kind.equals("SYNC_DIRECTORY") && artifact.equals("checkpoints")) {
                    adoptedSync++;
                }
            }
            assertEquals(3, manifestMoves,
                    "Genesis, the failed pre-effect replacement, and the one immediate retry");
            assertEquals(1, adoptedForce, "The byte-identical final is re-forced on adoption");
            assertEquals(2, adoptedSync,
                    "The generation directory is synchronized after initial publication and adoption");
            assertEquals("A1|1", result.property("retry.fresh"),
                    "A known pre-Manifest failure leaves the handle NORMAL");
        });

    }

    @Test
    void aConflictingFinalNameIsFatalAndNeverClobbered() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("conflict-database"),
                (space, directory, options) -> CheckpointFixture.run(
                        space, directory, options),
                "scenario=conflict"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("scenario.ok"), result.output());
            assertEquals("CORRUPTION_DETECTED", result.property("conflict.code"));
            assertEquals("01020304", result.property("conflict.bytes"),
                    "The conflicting immutable final is retained byte for byte");
            ManifestView manifest = ManifestView.parse(LogBytes.unhex(result.property("conflict.manifest")));
            assertEquals(1, manifest.checkpointSequence(), "The old Manifest remains authoritative");
            assertEquals(0, manifest.transactionId());
            assertEquals("TRANSACTION_POISONED", result.property("conflict.session"),
                    "Immutable-name corruption is fatal to the current handle");
        });

    }
}
