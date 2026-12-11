package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the exclusive Directory Lease a real open holds.
 *
 * <p>A second owner in the same JVM is normalized to the public busy outcome,
 * the lease is released on close, and the diagnostic {@code LOCK} file is
 * retained and never rewritten on a reopen. The fixture takes the Integrity
 * Mode under test, so every case proves the same outcome in all three modes.</p>
 */
class DirectoryLeaseAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void aCompetingOwnerInTheSameJvmFailsWithDatabaseBusy() {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            ModulePathProcess.Result result = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("busy"), mode,
                    (space, directory, options) -> CreationFixture.run(
                            space, directory.resolve("database"), options),
                    "leaseMillis=100", "secondOpen=true", "reopen=true");

            assertEquals("opened", result.property("outcome"), mode.name());
            assertEquals("DATABASE_BUSY", result.property("second.outcome"),
                    "A live lease excludes a second owner");
            assertEquals("opened", result.property("reopen.outcome"),
                    "The lease is free after the first handle closes");
        }
    }

    @Test
    void aZeroLeaseTimeoutFailsImmediatelyWhenTheLeaseIsHeld() {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            ModulePathProcess.Result result = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("zero"), mode,
                    (space, directory, options) -> CreationFixture.run(
                            space, directory.resolve("database"), options),
                    "leaseMillis=0", "secondOpen=true");

            assertEquals("opened", result.property("outcome"), mode.name());
            assertEquals("DATABASE_BUSY", result.property("second.outcome"));
        }
    }

    @Test
    void lockIsRetainedAndUnchangedAcrossCloseAndReopen() {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            ModulePathProcess.Result created = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("lock"), mode,
                    (space, directory, options) -> CreationFixture.run(
                            space, directory.resolve("database"), options));
            assertEquals("opened", created.property("outcome"), mode.name());
            assertEquals("true", created.property("lock.exists"));

            ModulePathProcess.Result reopened = ApplicationFixtureModes.run(
                    workspace, workspace.resolve("lock"), mode,
                    (space, directory, options) -> CreationFixture.run(
                            space, directory.resolve("database"), options),
                    "reopen=true");

            assertEquals("opened", reopened.property("outcome"));
            assertEquals(created.property("lock.hex"), reopened.property("lock.hex"),
                    "The diagnostic LOCK metadata is retained and never rewritten");
        }
    }
}
