package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the basic close lifecycle.
 *
 * <p>Close is idempotent, shared by concurrent callers, retains {@code LOCK},
 * reports {@code DATABASE_CLOSED} afterwards, and reports {@code CLOSE_FAILED}
 * only when the release cannot be proved. The fixture takes the Integrity Mode
 * under test, so every case proves the same outcome in all three modes.</p>
 */
class DatabaseCloseAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void closeIsIdempotentAndRetainsTheLock() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("normal"),
                (space, directory, options) -> CreationFixture.run(
                        space, directory.resolve("database"), options));

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("opened", result.property("outcome"));
            assertEquals("closed", result.property("close.outcome"));
            assertEquals("closed", result.property("close.second"), "A repeated close is a no-op");
            assertEquals("DATABASE_CLOSED", result.property("session.afterClose"));
            assertEquals("true", result.property("lock.exists"), "LOCK is never deleted by close");
            assertEquals("true", result.property("manifest.exists"));
        });
    }

    @Test
    void concurrentCloseCallersShareOneCleaner() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("concurrent"),
                (space, directory, options) -> CreationFixture.run(
                        space, directory.resolve("database"), options),
                "close=concurrent", "closeCallers=4");

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("opened", result.property("outcome"));
            assertEquals("4", result.property("close.concurrent.count"));
            assertEquals("closed,closed,closed,closed", result.property("close.concurrent.outcomes"));
            assertEquals("true", result.property("lock.exists"));
        });
    }

    @Test
    void aReleaseThatDidNotTakeEffectIsCloseFailedAndCanBeRetried() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("before-release"),
                (space, directory, options) -> CreationFixture.run(
                        space, directory.resolve("database"), options),
                "fault=BEFORE_LOCK_RELEASE:BEFORE", "close=retry");

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("opened", result.property("outcome"));
            assertEquals("CLOSE_FAILED", result.property("close.first"),
                    "An unproven release is not a successful close");
            assertEquals("CLOSE_FAILED", result.property("close.retry"),
                    "A retry while the fault persists still reports CLOSE_FAILED rather than a false success");
            assertEquals("true", result.property("lock.exists"));
        });
    }

    @Test
    void aReleaseThatTookEffectBeforeTheExceptionCountsAsCleanup() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("after-release"),
                (space, directory, options) -> CreationFixture.run(
                        space, directory.resolve("database"), options),
                "fault=AFTER_LOCK_RELEASE:AFTER");

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("opened", result.property("outcome"));
            assertEquals("closed", result.property("close.outcome"),
                    "A post-effect exception with observed cleanup is a successful close");
            assertEquals("true", result.property("lock.exists"));
        });
    }
}
