package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the exclusive Directory Lease a real open holds.
 *
 * <p>A second owner in the same JVM is normalized to the public busy outcome,
 * the lease is released on close, and the diagnostic {@code LOCK} file is
 * retained and never rewritten on a reopen.</p>
 */
class DirectoryLeaseAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void aCompetingOwnerInTheSameJvmFailsWithDatabaseBusy() throws Exception {
        Path database = parent("busy").resolve("database");

        ModulePathProcess.Result result = CreationFixture.run(
                workspace, database, "leaseMillis=100", "secondOpen=true", "reopen=true");

        assertEquals("opened", result.property("outcome"));
        assertEquals("DATABASE_BUSY", result.property("second.outcome"),
                "A live lease excludes a second owner");
        assertEquals("opened", result.property("reopen.outcome"),
                "The lease is free after the first handle closes");
    }

    @Test
    void aZeroLeaseTimeoutFailsImmediatelyWhenTheLeaseIsHeld() throws Exception {
        Path database = parent("zero").resolve("database");

        ModulePathProcess.Result result = CreationFixture.run(
                workspace, database, "leaseMillis=0", "secondOpen=true");

        assertEquals("opened", result.property("outcome"));
        assertEquals("DATABASE_BUSY", result.property("second.outcome"));
    }

    @Test
    void lockIsRetainedAndUnchangedAcrossCloseAndReopen() throws Exception {
        Path database = parent("lock").resolve("database");
        ModulePathProcess.Result created = CreationFixture.run(workspace, database);
        assertEquals("opened", created.property("outcome"));
        assertEquals("true", created.property("lock.exists"));

        ModulePathProcess.Result reopened = CreationFixture.run(workspace, database, "reopen=true");

        assertEquals("opened", reopened.property("outcome"));
        assertEquals(created.property("lock.hex"), reopened.property("lock.hex"),
                "The diagnostic LOCK metadata is retained and never rewritten");
    }

    private static Path parent(String name) throws java.io.IOException {
        return java.nio.file.Files.createDirectories(workspace.resolve(name));
    }
}
