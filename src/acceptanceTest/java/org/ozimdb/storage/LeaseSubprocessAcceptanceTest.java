package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the subprocess Directory Lease layer of the crash matrix.
 *
 * <p>The matrix keeps the deterministic fault injection and the subprocess
 * lease tests apart. A child JVM holds the real OS lease while the parent
 * observes it: a competing owner is excluded, a timeout and an interruption
 * both report the busy outcome, process death releases the lease without
 * deleting the lock artifact, an inconsistent lock artifact never implies
 * ownership, and a later process reacquires the lease. The fixture takes the
 * Integrity Mode under test, so every case proves the same outcome in all
 * three modes, each mode in its own database directory.</p>
 */
class LeaseSubprocessAcceptanceTest {

    private static final long READY_TIMEOUT_MILLIS = 60_000L;

    @TempDir
    static Path workspace;

    @Test
    void aCompetingOwnerIsExcludedWhileTheLeaseIsHeld() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = database("contention", mode);
            try (ModulePathProcess.Running holder =
                    LeaseFixture.start(workspace, database, mode, "hold", "60000")) {
                assertTrue(holder.awaitLine("held=true", READY_TIMEOUT_MILLIS),
                        "The child JVM must hold the lease in " + mode + ":\n" + holder.output());

                ModulePathProcess.Result contender =
                        LeaseFixture.run(workspace, database, mode, "open", "200");

                assertEquals(mode.name(), contender.property("mode"),
                        "The contender opens the database in the mode under test");
                assertEquals("failed", contender.property("outcome"));
                assertEquals("DATABASE_BUSY", contender.property("code"),
                        "A live lease excludes a second owner");
            }
        }
    }

    @Test
    void anAcquisitionThatTimesOutReportsTheBusyOutcome() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = database("timeout", mode);
            try (ModulePathProcess.Running holder =
                    LeaseFixture.start(workspace, database, mode, "hold", "60000")) {
                assertTrue(holder.awaitLine("held=true", READY_TIMEOUT_MILLIS),
                        "The child JVM must hold the lease in " + mode + ":\n" + holder.output());

                long start = System.nanoTime();
                ModulePathProcess.Result contender =
                        LeaseFixture.run(workspace, database, mode, "open", "300");
                long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;

                assertEquals(mode.name(), contender.property("mode"));
                assertEquals("failed", contender.property("outcome"));
                assertEquals("DATABASE_BUSY", contender.property("code"));
                assertTrue(elapsedMillis >= 250L,
                        "The acquisition waits for the lease timeout before it reports the busy outcome in "
                                + mode + ": " + elapsedMillis);
            }
        }
    }

    @Test
    void anInterruptedAcquisitionReportsTheBusyOutcome() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = database("interruption", mode);
            try (ModulePathProcess.Running holder =
                    LeaseFixture.start(workspace, database, mode, "hold", "60000")) {
                assertTrue(holder.awaitLine("held=true", READY_TIMEOUT_MILLIS),
                        "The child JVM must hold the lease in " + mode + ":\n" + holder.output());

                ModulePathProcess.Result contender =
                        LeaseFixture.run(workspace, database, mode, "interrupt", "60000");

                assertEquals(mode.name(), contender.property("mode"));
                assertEquals("failed", contender.property("outcome"));
                assertEquals("DATABASE_BUSY", contender.property("code"),
                        "An interrupted acquisition reports the busy outcome");
            }
        }
    }

    @Test
    void processDeathReleasesTheLeaseAndRetainsTheLockArtifact() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = database("death", mode);
            ModulePathProcess.Running holder =
                    LeaseFixture.start(workspace, database, mode, "hold", "60000");
            try {
                assertTrue(holder.awaitLine("held=true", READY_TIMEOUT_MILLIS),
                        "The child JVM must hold the lease in " + mode + ":\n" + holder.output());
            } finally {
                holder.kill();
            }

            assertTrue(Files.exists(database.resolve("LOCK")),
                    "Process death never deletes the LOCK artifact in " + mode);

            ModulePathProcess.Result successor =
                    LeaseFixture.run(workspace, database, mode, "open", "5000");

            assertEquals(mode.name(), successor.property("mode"),
                    "The successor opens the database in the mode under test");
            assertEquals("opened", successor.property("outcome"),
                    "Process death releases the OS lease, so the next process acquires it");
            assertEquals("retained", successor.property("lock"));
        }
    }

    @Test
    void anInconsistentLockArtifactNeverImpliesOwnership() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = database("stale", mode);
            Files.createDirectories(database);
            Files.writeString(database.resolve("LOCK"), "not-a-valid-lease-metadata");

            ModulePathProcess.Result opened =
                    LeaseFixture.run(workspace, database, mode, "open", "1000");

            assertEquals(mode.name(), opened.property("mode"));
            assertEquals("opened", opened.property("outcome"),
                    "The live lease, not the lock artifact, determines ownership");
        }
    }

    @Test
    void aReleasedLeaseIsReacquiredByTheNextProcess() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = database("reacquisition", mode);
            ModulePathProcess.Result created =
                    LeaseFixture.run(workspace, database, mode, "open", "1000");
            assertEquals(mode.name(), created.property("mode"));
            assertEquals("opened", created.property("outcome"));

            ModulePathProcess.Result reacquired =
                    LeaseFixture.run(workspace, database, mode, "open", "1000");
            assertEquals("opened", reacquired.property("outcome"),
                    "A released lease is reacquired by the next process");
            assertEquals("retained", reacquired.property("lock"));
        }
    }

    /**
     * Returns this mode's database directory, creating its parent first: an
     * open creates the database directory itself but requires its parent to
     * exist.
     */
    private static Path database(String caseName, IntegrityMode mode) throws java.io.IOException {
        Path database = workspace.resolve(caseName).resolve(mode.name()).resolve("database");
        Files.createDirectories(database.getParent());
        return database;
    }
}
