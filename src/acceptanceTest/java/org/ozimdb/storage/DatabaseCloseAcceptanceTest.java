package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the basic close lifecycle.
 *
 * <p>Close is idempotent, shared by concurrent callers, retains {@code LOCK},
 * reports {@code DATABASE_CLOSED} afterwards, and reports {@code CLOSE_FAILED}
 * only when the release cannot be proved.</p>
 */
class DatabaseCloseAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void closeIsIdempotentAndRetainsTheLock() throws Exception {
        Path database = parent("normal").resolve("database");

        ModulePathProcess.Result result = CreationFixture.run(workspace, database);

        assertEquals("opened", result.property("outcome"));
        assertEquals("closed", result.property("close.outcome"));
        assertEquals("closed", result.property("close.second"), "A repeated close is a no-op");
        assertEquals("DATABASE_CLOSED", result.property("session.afterClose"));
        assertEquals("true", result.property("lock.exists"), "LOCK is never deleted by close");
        assertEquals("true", result.property("manifest.exists"));
    }

    @Test
    void concurrentCloseCallersShareOneCleaner() throws Exception {
        Path database = parent("concurrent").resolve("database");

        ModulePathProcess.Result result = CreationFixture.run(
                workspace, database, "close=concurrent", "closeCallers=4");

        assertEquals("opened", result.property("outcome"));
        assertEquals("4", result.property("close.concurrent.count"));
        assertEquals("closed,closed,closed,closed", result.property("close.concurrent.outcomes"));
        assertEquals("true", result.property("lock.exists"));
    }

    @Test
    void aReleaseThatDidNotTakeEffectIsCloseFailedAndCanBeRetried() throws Exception {
        Path database = parent("before-release").resolve("database");

        ModulePathProcess.Result result = CreationFixture.run(
                workspace, database, "fault=BEFORE_LOCK_RELEASE:BEFORE", "close=retry");

        assertEquals("opened", result.property("outcome"));
        assertEquals("CLOSE_FAILED", result.property("close.first"),
                "An unproven release is not a successful close");
        assertEquals("CLOSE_FAILED", result.property("close.retry"),
                "A retry while the fault persists still reports CLOSE_FAILED rather than a false success");
        assertEquals("true", result.property("lock.exists"));
    }

    @Test
    void aReleaseThatTookEffectBeforeTheExceptionCountsAsCleanup() throws Exception {
        Path database = parent("after-release").resolve("database");

        ModulePathProcess.Result result = CreationFixture.run(
                workspace, database, "fault=AFTER_LOCK_RELEASE:AFTER");

        assertEquals("opened", result.property("outcome"));
        assertEquals("closed", result.property("close.outcome"),
                "A post-effect exception with observed cleanup is a successful close");
        assertEquals("true", result.property("lock.exists"));
    }

    private static Path parent(String name) throws java.io.IOException {
        return java.nio.file.Files.createDirectories(workspace.resolve(name));
    }
}
