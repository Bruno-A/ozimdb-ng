package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves that a failed creation fails closed and leaves only retryable residue.
 *
 * <p>The fault driver is installed through the test-support façade on the seam
 * the real engine builds. The probe is the first durable operation, so a fault
 * at a seam event exercises the first creation boundary; every case asserts the
 * public failure and that a later explicit open with only recognized residue can
 * start a fresh creation. Every case runs in all three Integrity Modes.</p>
 */
class CreationFaultAcceptanceTest {

    private static final List<IntegrityMode> MODES = List.of(
            IntegrityMode.NONE, IntegrityMode.HASH_CHAIN, IntegrityMode.SIGNED_HASH_CHAIN);

    @TempDir
    static Path workspace;

    @Test
    void aFaultBeforeTheFirstWriteFailsClosedAndRetries() throws Exception {
        assertProbeFailure("before-write", "IO_ERROR", "BEFORE_WRITE:BEFORE");
    }

    @Test
    void anAmbiguousWriteFailsClosedAndRetries() throws Exception {
        assertProbeFailure("after-write", "IO_ERROR", "AFTER_FULL_WRITE:AFTER");
    }

    @Test
    void anAmbiguousForceFailsClosedAndRetries() throws Exception {
        assertProbeFailure("after-force", "IO_ERROR", "AFTER_FORCE:AFTER");
    }

    @Test
    void aFailedAtomicMoveFailsClosedAndRetries() throws Exception {
        assertProbeFailure("before-move", "IO_ERROR", "BEFORE_ATOMIC_MOVE:BEFORE");
    }

    @Test
    void aPartialWriteFailsTheProbeAndRetries() throws Exception {
        assertProbeFailure("partial-write", "IO_ERROR", "AFTER_PARTIAL_WRITE:PARTIAL:3");
    }

    @Test
    void anUnprovableFailedOpenCleanupReportsCloseFailed() throws Exception {
        for (IntegrityMode mode : MODES) {
            Path database = parent("close-failed-" + mode).resolve("database");

            ModulePathProcess.Result result = CreationFixture.run(
                    workspace, database, "mode=" + mode.name(), "fault=BEFORE_WRITE:BEFORE,BEFORE_LOCK_RELEASE:BEFORE");

            assertEquals("failed", result.property("outcome"), mode.name());
            assertEquals("CLOSE_FAILED", result.property("exception.code"),
                    "A failed open whose lease release cannot be proved reports CLOSE_FAILED");
            assertEquals("true", result.property("lock.exists"));
            assertEquals("false", result.property("manifest.exists"));
        }
    }

    private void assertProbeFailure(String name, String expectedCode, String fault) throws Exception {
        for (IntegrityMode mode : MODES) {
            Path database = parent(name + "-" + mode).resolve("database");

            ModulePathProcess.Result failed = CreationFixture.run(
                    workspace, database, "mode=" + mode.name(), "fault=" + fault);
            assertEquals("failed", failed.property("outcome"), name + " in " + mode);
            assertEquals(expectedCode, failed.property("exception.code"), name + " in " + mode);
            assertEquals("open", failed.property("exception.operation"), name + " in " + mode);
            assertEquals("true", failed.property("lock.exists"), "The lease artifact is retained");
            assertEquals("false", failed.property("manifest.exists"), "No authoritative manifest exists");
            assertEquals("", failed.property("checkpoints.entries"), "No checkpoint generation was published");

            ModulePathProcess.Result retried = CreationFixture.run(
                    workspace, database, "mode=" + mode.name());
            assertEquals("opened", retried.property("outcome"),
                    "Recognized residue is retryable: " + name + " in " + mode);
            String entries = retried.property("directory.entries");
            for (String authoritative : List.of("LOCK", "MANIFEST", "checkpoints", "mutations")) {
                assertTrue(entries.contains(authoritative), "Retry publishes " + authoritative + ": " + entries);
            }
            assertTrue(retried.property("checkpoints.entries").startsWith("checkpoint-"));
            assertFalse(retried.property("manifest.hex").isEmpty());
        }
    }

    private static Path parent(String name) throws java.io.IOException {
        return java.nio.file.Files.createDirectories(workspace.resolve(name));
    }
}
