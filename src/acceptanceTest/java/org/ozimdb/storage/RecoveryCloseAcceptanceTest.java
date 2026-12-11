package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves close-time ABORT failure, no-write failed close, and failed-open cleanup proof.
 *
 * <p>The fixture takes the Integrity Mode under test, so every case proves the
 * same outcome in all three modes.</p>
 */
class RecoveryCloseAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void aDefinitiveCloseAbortFailureLogicallyClosesTheTransactionAndFailsTheHandle() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("definitive"),
                (space, directory, options) -> RecoveryFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=definitive-close-abort");

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("ROLLBACK_FAILED", result.property("abort.code"));
            assertEquals("ROLLBACK_FAILED", result.property("afterAbort.session"),
                    "A failed handle re-reports its definitive cause, never DATABASE_CLOSED");
            assertOnlyLeaseRelease(result, "failedClose");
            assertEquals("1", result.property("reopen.aborts"), "Reopen resolves the reservation once");
            assertEquals("3", result.property("reopen.nextTransaction"),
                    "The failed ABORT did not release its ID");
            assertEquals("A|1", result.property("reopen.state"));
        });
    }

    @Test
    void anAmbiguousAbortForcePoisonsBecauseTheTerminalMayOrMayNotBeDurable() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("ambiguous-force"),
                (space, directory, options) -> RecoveryFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=ambiguous-close-abort-force");

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("UNKNOWN_PUBLICATION_OUTCOME", result.property("abort.code"),
                    "A written but unforced abort has an unknown durable outcome");
            assertEquals("TRANSACTION_POISONED", result.property("afterAbort.session"));
            assertOnlyLeaseRelease(result, "poisonClose");
            assertEquals("1", result.property("reopen.aborts"), "The terminal is resolved exactly once");
            assertEquals("3", result.property("reopen.nextTransaction"));
            assertEquals("A|1", result.property("reopen.state"));
        });
    }

    @Test
    void anAmbiguousCloseAbortPoisonsWithoutARetryOrDuplicateTerminal() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("ambiguous"),
                (space, directory, options) -> RecoveryFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=ambiguous-close-abort");

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("UNKNOWN_PUBLICATION_OUTCOME", result.property("abort.code"));
            assertOnlyLeaseRelease(result, "poisonClose");
            assertEquals("1", result.property("reopen.aborts"), "The complete ABORT is not duplicated");
            assertEquals("3", result.property("reopen.nextTransaction"));
            assertEquals("A|1", result.property("reopen.state"));
        });
    }

    @Test
    void failedOpenCleanupReportsCloseFailedAndALaterProcessCanAcquireTheDirectory() {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            ModulePathProcess.Result failed = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("cleanup"), mode,
                    (space, directory, options) -> RecoveryFixture.run(
                            space, directory.resolve("database"), options),
                    "scenario=failed-open-cleanup");

            assertEquals("CLOSE_FAILED", failed.property("cleanup.code"), mode.name());
            assertEquals("true", failed.property("cleanup.cause"),
                    "CLOSE_FAILED retains the original open failure as its cause");
            assertTrue(Integer.parseInt(failed.property("cleanup.faults")) >= 2);

            ModulePathProcess.Result reopened = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("cleanup"), mode,
                    (space, directory, options) -> RecoveryFixture.run(
                            space, directory.resolve("database"), options),
                    "scenario=reopen-after-failed-open");
            assertEquals("A|1", reopened.property("reopen.state"), mode.name());
        }
    }

    private static void assertOnlyLeaseRelease(ModulePathProcess.Result result, String prefix) {
        assertEquals("1", result.property(prefix + ".op.count"));
        assertEquals("RELEASE_LOCK", result.property(prefix + ".op.0.kind"));
    }
}
