package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the subprocess Directory Lease layer of the crash matrix.
 *
 * <p>The matrix keeps the deterministic fault injection and the subprocess
 * lease tests apart. A child JVM holds the real OS lease while the parent
 * observes it: a competing owner is excluded, a timeout and an interruption
 * both report the busy outcome, process death releases the lease without
 * deleting the lock artifact, an inconsistent lock artifact never implies
 * ownership, and a later process reacquires the lease.</p>
 */
class LeaseSubprocessAcceptanceTest {

    private static final long READY_TIMEOUT_MILLIS = 60_000L;

    @TempDir
    static Path workspace;

    @Test
    void aCompetingOwnerIsExcludedWhileTheLeaseIsHeld() throws Exception {
        Path database = parent("contention").resolve("database");
        try (ModulePathProcess.Running holder = LeaseFixture.start(workspace, database, "hold", "60000")) {
            assertTrue(holder.awaitLine("held=true", READY_TIMEOUT_MILLIS),
                    "The child JVM must hold the lease:\n" + holder.output());

            ModulePathProcess.Result contender = LeaseFixture.run(workspace, database, "open", "200");

            assertEquals("failed", contender.property("outcome"));
            assertEquals("DATABASE_BUSY", contender.property("code"),
                    "A live lease excludes a second owner");
        }
    }

    @Test
    void anAcquisitionThatTimesOutReportsTheBusyOutcome() throws Exception {
        Path database = parent("timeout").resolve("database");
        try (ModulePathProcess.Running holder = LeaseFixture.start(workspace, database, "hold", "60000")) {
            assertTrue(holder.awaitLine("held=true", READY_TIMEOUT_MILLIS),
                    "The child JVM must hold the lease:\n" + holder.output());

            long start = System.nanoTime();
            ModulePathProcess.Result contender = LeaseFixture.run(workspace, database, "open", "300");
            long elapsedMillis = (System.nanoTime() - start) / 1_000_000L;

            assertEquals("failed", contender.property("outcome"));
            assertEquals("DATABASE_BUSY", contender.property("code"));
            assertTrue(elapsedMillis >= 250L,
                    "The acquisition waits for the lease timeout before it reports the busy outcome: " + elapsedMillis);
        }
    }

    @Test
    void anInterruptedAcquisitionReportsTheBusyOutcome() throws Exception {
        Path database = parent("interruption").resolve("database");
        try (ModulePathProcess.Running holder = LeaseFixture.start(workspace, database, "hold", "60000")) {
            assertTrue(holder.awaitLine("held=true", READY_TIMEOUT_MILLIS),
                    "The child JVM must hold the lease:\n" + holder.output());

            ModulePathProcess.Result contender = LeaseFixture.run(workspace, database, "interrupt", "60000");

            assertEquals("failed", contender.property("outcome"));
            assertEquals("DATABASE_BUSY", contender.property("code"),
                    "An interrupted acquisition reports the busy outcome");
        }
    }

    @Test
    void processDeathReleasesTheLeaseAndRetainsTheLockArtifact() throws Exception {
        Path database = parent("death").resolve("database");
        ModulePathProcess.Running holder = LeaseFixture.start(workspace, database, "hold", "60000");
        try {
            assertTrue(holder.awaitLine("held=true", READY_TIMEOUT_MILLIS),
                    "The child JVM must hold the lease:\n" + holder.output());
        } finally {
            holder.kill();
        }

        assertTrue(Files.exists(database.resolve("LOCK")), "Process death never deletes the LOCK artifact");

        ModulePathProcess.Result successor = LeaseFixture.run(workspace, database, "open", "5000");

        assertEquals("opened", successor.property("outcome"),
                "Process death releases the OS lease, so the next process acquires it");
        assertEquals("retained", successor.property("lock"));
    }

    @Test
    void anInconsistentLockArtifactNeverImpliesOwnership() throws Exception {
        Path database = parent("stale").resolve("database");
        Files.createDirectories(database);
        Files.writeString(database.resolve("LOCK"), "not-a-valid-lease-metadata");

        ModulePathProcess.Result opened = LeaseFixture.run(workspace, database, "open", "1000");

        assertEquals("opened", opened.property("outcome"),
                "The live lease, not the lock artifact, determines ownership");
    }

    @Test
    void aReleasedLeaseIsReacquiredByTheNextProcess() throws Exception {
        Path database = parent("reacquisition").resolve("database");
        ModulePathProcess.Result created = LeaseFixture.run(workspace, database, "open", "1000");
        assertEquals("opened", created.property("outcome"));

        ModulePathProcess.Result reacquired = LeaseFixture.run(workspace, database, "open", "1000");

        assertEquals("opened", reacquired.property("outcome"),
                "A released lease is reacquired by the next process");
        assertEquals("retained", reacquired.property("lock"));
    }

    private static Path parent(String name) throws java.io.IOException {
        return Files.createDirectories(workspace.resolve(name));
    }
}
