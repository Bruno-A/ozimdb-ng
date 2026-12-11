package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/** Proves poison fences new and state-changing work while reads and no-write close remain safe. */
class PoisonedHandleAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void aCommitThatProvablyWroteNothingReportsADefinitiveFailureAndNoPoison() throws IOException {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database("definitive-commit"),
                (space, directory, options) -> RecoveryFixture.run(
                        space, directory, options),
                "scenario=definitive-commit"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("COMMIT_FAILED", result.property("commit.code"),
                    "A commit whose record provably had no effect is a definitive failure");
            assertEquals("COMMIT_FAILED", result.property("newSession.code"),
                    "A definitively failed handle re-reports its cause instead of poisoning");
            assertEquals("1", result.property("reopen.aborts"), "Reopen resolves the reservation once");
            assertEquals("3", result.property("reopen.nextTransaction"), "The consumed identity is never reused");
            assertEquals("A|1", result.property("reopen.state"), "The uncommitted change never becomes visible");
        });
    }

    @Test
    void aDurableCommitWithFailedPublicationKeepsPinnedReadsUsableAndReopenAppliesTheTerminal() throws IOException {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database("commit"),
                (space, directory, options) -> RecoveryFixture.run(
                        space, directory, options),
                "scenario=ambiguous-commit"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("UNKNOWN_PUBLICATION_OUTCOME", result.property("commit.code"));
            assertEquals("TRANSACTION_POISONED", result.property("newSession.code"));
            assertEquals("UNKNOWN_PUBLICATION_OUTCOME", result.property("newSession.cause"));
            assertEquals("TRANSACTION_POISONED", result.property("existingRead.code"));
            assertEquals("TRANSACTION_POISONED", result.property("existingWrite.code"));
            assertEquals("A|1", result.property("pinned.state"));
            assertEquals("0", result.property("transaction.closeWrites"));
            assertOnlyLeaseRelease(result, "poisonClose");
            assertEquals("DATABASE_CLOSED", result.property("afterClose.session"));
            assertEquals("B|2", result.property("reopen.state"), "A complete valid COMMIT wins reconciliation");
            assertEquals("3", result.property("reopen.nextTransaction"), "The ambiguous transaction ID is never reused");
        });
    }

    @Test
    void poisonDuringCheckpointIoAllowsOverlayInspectionButNoMutationOrTerminal() throws IOException {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database("checkpoint"),
                (space, directory, options) -> RecoveryFixture.run(
                        space, directory, options),
                "scenario=poison-checkpoint"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("UNKNOWN_PUBLICATION_OUTCOME", result.property("publication.code"));
            assertEquals("B|2", result.property("overlay.state"));
            assertEquals("TRANSACTION_POISONED", result.property("overlay.updateCode"));
            assertEquals("TRANSACTION_POISONED", result.property("overlay.commitCode"));
            assertEquals("TRANSACTION_POISONED", result.property("overlay.rollbackCode"));
            assertEquals("TRANSACTION_POISONED", result.property("newSession.code"));
            assertEquals("UNKNOWN_PUBLICATION_OUTCOME", result.property("newSession.cause"));
            assertEquals("ACTIVE_TRANSACTIONS", result.property("activeClose.code"));
            assertEquals("0", result.property("transaction.closeWrites"));
            assertEquals("A|1", result.property("pinned.state"));
            assertOnlyLeaseRelease(result, "poisonClose");
            assertEquals("A|1", result.property("reopen.state"), "The uncommitted overlay never becomes visible");
            assertEquals("1", result.property("reopen.aborts"), "Reopen appends one recovery ABORT for the reserved ID");
            assertEquals("3", result.property("reopen.nextTransaction"));
        });
    }

    private static void assertOnlyLeaseRelease(ModulePathProcess.Result result, String prefix) {
        assertEquals("1", result.property(prefix + ".op.count"));
        assertEquals("RELEASE_LOCK", result.property(prefix + ".op.0.kind"));
    }

    private static Path database(String name) throws IOException {
        return Files.createDirectories(workspace.resolve(name)).resolve("database");
    }
}
