package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves close-time ABORT failure, no-write failed close, and failed-open cleanup proof. */
class RecoveryCloseAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void aDefinitiveCloseAbortFailureLogicallyClosesTheTransactionAndFailsTheHandle() throws Exception {
        ModulePathProcess.Result result = RecoveryFixture.run(
                workspace, database("definitive"), "scenario=definitive-close-abort");

        assertEquals("ROLLBACK_FAILED", result.property("abort.code"));
        assertEquals("ROLLBACK_FAILED", result.property("afterAbort.session"),
                "A failed handle re-reports its definitive cause, never DATABASE_CLOSED");
        assertOnlyLeaseRelease(result, "failedClose");
        assertEquals("1", result.property("reopen.aborts"), "Reopen resolves the reservation once");
        assertEquals("3", result.property("reopen.nextTransaction"), "The failed ABORT did not release its ID");
        assertEquals("A|1", result.property("reopen.state"));
    }

    @Test
    void anAmbiguousAbortForcePoisonsBecauseTheTerminalMayOrMayNotBeDurable() throws Exception {
        ModulePathProcess.Result result = RecoveryFixture.run(
                workspace, database("ambiguous-force"), "scenario=ambiguous-close-abort-force");

        assertEquals("UNKNOWN_PUBLICATION_OUTCOME", result.property("abort.code"),
                "A written but unforced abort has an unknown durable outcome");
        assertEquals("TRANSACTION_POISONED", result.property("afterAbort.session"));
        assertOnlyLeaseRelease(result, "poisonClose");
        assertEquals("1", result.property("reopen.aborts"), "The terminal is resolved exactly once");
        assertEquals("3", result.property("reopen.nextTransaction"));
        assertEquals("A|1", result.property("reopen.state"));
    }

    @Test
    void anAmbiguousCloseAbortPoisonsWithoutARetryOrDuplicateTerminal() throws Exception {
        ModulePathProcess.Result result = RecoveryFixture.run(
                workspace, database("ambiguous"), "scenario=ambiguous-close-abort");

        assertEquals("UNKNOWN_PUBLICATION_OUTCOME", result.property("abort.code"));
        assertOnlyLeaseRelease(result, "poisonClose");
        assertEquals("1", result.property("reopen.aborts"), "The complete ABORT is not duplicated");
        assertEquals("3", result.property("reopen.nextTransaction"));
        assertEquals("A|1", result.property("reopen.state"));
    }

    @Test
    void failedOpenCleanupReportsCloseFailedAndALaterProcessCanAcquireTheDirectory() throws Exception {
        Path database = database("cleanup");
        ModulePathProcess.Result failed = RecoveryFixture.run(
                workspace, database, "scenario=failed-open-cleanup");

        assertEquals("CLOSE_FAILED", failed.property("cleanup.code"));
        assertEquals("true", failed.property("cleanup.cause"),
                "CLOSE_FAILED retains the original open failure as its cause");
        assertTrue(Integer.parseInt(failed.property("cleanup.faults")) >= 2);

        ModulePathProcess.Result reopened = RecoveryFixture.run(
                workspace, database, "scenario=reopen-after-failed-open");
        assertEquals("A|1", reopened.property("reopen.state"));
    }

    private static void assertOnlyLeaseRelease(ModulePathProcess.Result result, String prefix) {
        assertEquals("1", result.property(prefix + ".op.count"));
        assertEquals("RELEASE_LOCK", result.property(prefix + ".op.0.kind"));
    }

    private static Path database(String name) throws IOException {
        return Files.createDirectories(workspace.resolve(name)).resolve("database");
    }
}
