package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the Durable Core SWMR contract end to end.
 *
 * <p>Every case runs the real engine in a child JVM on a real module path. The
 * fixture is a plain class-path consumer of the public API, so snapshot pinning,
 * writer serialization, the private write overlay, and thread confinement are
 * asserted through the accepted surface only. The fixture takes the Integrity
 * Mode under test, so every case proves the same outcome in all three modes.</p>
 */
class SwmrAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void pinnedReadersKeepOneSnapshotWhileFreshReadersSeeWholeCommits() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("snapshot"),
                (space, directory, options) -> SwmrFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=snapshot");

        IntegrityModes.each(results, (mode, result) -> {
            String pinned = result.property("snapshot.pinned");
            assertNotNull(pinned, result.output());
            assertEquals("A0|0", result.property("snapshot.a.before"));
            assertEquals("B0|0", result.property("snapshot.b.before"));
            for (int generation = 1; generation <= 3; generation++) {
                assertEquals(pinned, result.property("snapshot.mid" + generation + ".pinned"),
                        "A pinned read snapshot never advances to a later commit");
                assertEquals("A0|0", result.property("snapshot.mid" + generation + ".a"),
                        "A pinned reader never observes a partial or mixed commit");
                assertEquals("B0|0", result.property("snapshot.mid" + generation + ".b"));
                assertEquals("1", result.property("snapshot.mid" + generation + ".catalog"),
                        "Schema changes after the snapshot are invisible to it");
            }
            assertEquals("A0|0", result.property("snapshot.after.a"));
            assertEquals("B0|0", result.property("snapshot.after.b"));
            assertEquals("A3|3", result.property("snapshot.fresh.a"),
                    "A reader opened after the commits sees the complete new state");
            assertEquals("B3|3", result.property("snapshot.fresh.b"));
            assertNotEquals(pinned, result.property("snapshot.fresh.tx"),
                    "A fresh read transaction reports the latest committed transaction");
            assertEquals("A3|3", result.property("snapshot.closed.before"));
            assertEquals("TRANSACTION_CLOSED", result.property("snapshot.closed.get"),
                    "A closed read transaction releases its snapshot and accepts no further read");
        });
    }

    @Test
    void aWriteOverlayIsPrivateAndRollbackDiscardsTheCompleteOverlay() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("overlay"),
                (space, directory, options) -> SwmrFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=overlay");

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("A-staged|10", result.property("overlay.writer.a"),
                    "A writer reads its own staged update");
            assertEquals("B|0", result.property("overlay.writer.b"),
                    "A writer reads committed values it has not staged over");
            assertEquals("C-staged|30", result.property("overlay.writer.c"),
                    "A writer reads an object persisted in its own overlay");
            assertEquals("ENTITY_NOT_FOUND", result.property("overlay.writer.b.deleted"),
                    "A staged delete is visible inside the writer");
            assertEquals("Staged", result.property("overlay.writer.address"),
                    "A class registered in the overlay is usable inside the writer");
            assertEquals("A|0", result.property("overlay.reader.a"),
                    "Another session never sees a staged update");
            assertEquals("B|0", result.property("overlay.reader.b"),
                    "Another session never sees a staged delete");
            assertEquals("1", result.property("overlay.reader.classes"),
                    "Another session never sees a staged schema registration");
            assertEquals("ENTITY_NOT_FOUND", result.property("overlay.reader.c"),
                    "Another session never sees a staged object");
            assertEquals("A|0", result.property("overlay.after.a"),
                    "Rollback discards the complete overlay");
            assertEquals("B|0", result.property("overlay.after.b"),
                    "Rollback restores a staged delete");
            assertEquals("1", result.property("overlay.after.classes"),
                    "Rollback discards a staged schema registration");
        });
    }

    @Test
    void concurrentReadersNeverObserveAMixedCommit() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("readers"),
                (space, directory, options) -> SwmrFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=readers");

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("30", result.property("readers.committed"), result.output());
            assertEquals("none", result.property("readers.mixed"),
                    "Concurrent readers never mix generations of two objects committed together");
            assertTrue(Integer.parseInt(result.property("readers.reads")) > 0,
                    "At least one reader completed while the writer committed");
            assertEquals("A0|0", result.property("readers.pinned.a"),
                    "A reader pinned across the whole writer run keeps its original state");
            assertEquals("A30|30", result.property("readers.fresh.a"));
            assertNotEquals(result.property("readers.pinned.tx"), result.property("readers.fresh.tx"),
                    "Pinned and fresh snapshots report different committed transactions");
        });
    }

    @Test
    void writersSerializeFairlyHonorTheTimeoutAndRejectSameThreadReentry() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("writers"),
                (space, directory, options) -> SwmrFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=writers");

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("WRITER_TIMEOUT", result.property("writers.timeout.code"),
                    "Bounded contention fails with the accepted writer timeout code");
            long elapsed = Long.parseLong(result.property("writers.timeout.elapsedMs"));
            assertTrue(elapsed >= 200,
                    "The writer waited for its configured timeout before failing: " + elapsed);
            assertTrue(elapsed < 5_000, "The writer timeout stayed bounded: " + elapsed);
            assertNotNull(result.property("writers.timeout.recovered"),
                    "A released writer position accepts the next writer");
            assertEquals("1", result.property("writers.fair.first"),
                    "The first queued writer acquires the serialized position first");
            assertEquals("2", result.property("writers.fair.second"),
                    "A later queued writer never overtakes an earlier one");
            assertEquals("1", result.property("writers.fair.catalog"));
            assertEquals("IllegalStateException", result.property("writers.reentrant.code"),
                    "A second write transaction on the writer thread is a programming error, not contention ");
            assertTrue(Long.parseLong(result.property("writers.reentrant.elapsedMs")) < 1_000,
                    "Same-thread reentry fails immediately rather than waiting for the full timeout");
            assertEquals("1", result.property("writers.reentrant.catalog"),
                    "The rejected reentry leaves the catalog untouched");
            assertEquals("Reentrant", result.property("writers.reentrant.name"),
                    "The original transaction still commits exactly once");
        });
    }

    @Test
    void everyConfinedOperationRejectsForeignThreadsWithoutLeakingState() {
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("confinement"),
                (space, directory, options) -> SwmrFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=confinement");

        IntegrityModes.each(results, (mode, result) -> {
            for (String operation : List.of(
                    "write.id", "write.get", "write.query", "write.persist", "write.update",
                    "write.delete", "write.schemas", "write.schemaRegistry", "write.indexes",
                    "write.indexRegistry", "write.commit", "write.rollback", "write.close",
                    "session.read", "session.write", "session.close",
                    "read.snapshot", "read.get", "read.query", "read.schemas", "read.indexes", "read.close")) {
                assertEquals("THREAD_CONFINEMENT_VIOLATION", result.property("confinement." + operation),
                        "A foreign thread must be rejected by " + operation + "");
            }
            assertEquals("Owner|1", result.property("confinement.session.stillOpen"),
                    "A rejected session close does not invalidate the session");
            assertEquals("Owner|1", result.property("confinement.read.owner"),
                    "A rejected read close releases no pinned snapshot state");
            assertEquals("Owner", result.property("confinement.final.name"),
                    "Rejected foreign mutations never reach durable state");
        });
    }
}
