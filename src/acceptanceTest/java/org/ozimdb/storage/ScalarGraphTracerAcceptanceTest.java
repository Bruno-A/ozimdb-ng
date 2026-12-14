package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import java.util.Map;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the Durable Core scalar graph tracer end to end.
 *
 * <p>Every case runs the real engine in a child JVM on a real module path. The
 * fixture is a plain class-path consumer of the public API: it registers a scalar
 * POJO, persists, reads, updates, deletes, commits, closes, reopens, and observes
 * the same durable state.</p>
 */
class ScalarGraphTracerAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void scalarLifecycleSurvivesCommitCloseReopenAndDelete() {
        Path database = parent("lifecycle").resolve("database");

        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> TracerFixture.run(
                        space, directory, options),
                "scenario=lifecycle"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("1", result.property("write.person.oid"));
            assertEquals("2", result.property("write.address.oid"));
            assertEquals("1", result.property("write.person.classId"));
            assertEquals("2", result.property("write.address.classId"));
            assertEquals("Ada|41|null", result.property("read.person"));
            assertEquals("Paris", result.property("read.address"));
            assertEquals("2", result.property("read.classes"));
            assertEquals("1", result.property("read.person.version"));
            assertEquals("1", result.property("read.person.descriptor"));
            assertEquals(result.property("write.tx"), result.property("read.snapshot"),
                    "A read transaction reports the last committed transaction identity");
            assertEquals(result.property("write.person.classId"), result.property("reopen.person.classId"),
                    "Re-registration after reopen preserves the durable Class ID");
            assertEquals(result.property("write.address.classId"), result.property("reopen.address.classId"));
            assertEquals("Ada|41|null", result.property("reopen.person"),
                    "Reopen reconstructs the committed scalar values from the log");
            assertEquals("Paris", result.property("reopen.address"));
            assertEquals("Ada Lovelace|42|100", result.property("updated.person"));
            assertEquals(result.property("write.person.classId"), result.property("final.classId"));
            assertEquals("Ada Lovelace|42|100", result.property("final.person"));
            assertEquals("ENTITY_NOT_FOUND", result.property("final.address"),
                    "A committed deletion is not visible after reopen");
            assertEquals("TYPE_MISMATCH", result.property("final.mismatch"),
                    "Loading an OID through another registered type fails deterministically");
        });

    }

    @Test
    void rollbackAndCloseWithoutCommitLeaveNoVisibleState() {
        Path database = parent("rollback").resolve("database");

        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> TracerFixture.run(
                        space, directory, options),
                "scenario=rollback"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("0", result.property("rollback.catalog.size"),
                    "A rolled-back schema registration is not visible");
            assertEquals("true", result.property("rollback.classId.reused"),
                    "An aborted Class ID allocation is not durable and may be reused");
            assertEquals("ENTITY_NOT_FOUND", result.property("rollback.visible"));
            assertEquals("0", result.property("rollback.reopen.catalog.size"),
                    "Reopen sees no catalog mutation from a rollback");
            assertEquals("0", result.property("close.catalog.size"),
                    "Closing a write transaction without commit aborts its reservation");
        });

    }

    @Test
    void persistingAnAttachedRootDoesNotImplicitlyUpdateIt() {
        Path database = parent("attached").resolve("database");

        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> TracerFixture.run(
                        space, directory, options),
                "scenario=attached"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("attached.same"),
                    "Persisting the same attached root returns its existing OID");
            assertEquals("Ada|41|null", result.property("attached.person"),
                    "The second persist did not capture the later Java mutation");
        });

    }

    @Test
    void deterministicFailuresSurfaceThroughThePublicTaxonomy() {
        Path database = parent("errors").resolve("database");

        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> TracerFixture.run(
                        space, directory, options),
                "scenario=errors"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("CLASS_NOT_REGISTERED", result.property("errors.unregistered"));
            assertEquals("EMPTY_TRANSACTION", result.property("errors.empty"));
            assertEquals("TRANSACTION_CLOSED", result.property("errors.commitAfterTerminal"));
            assertEquals("ENTITY_NOT_FOUND", result.property("errors.missing"));
            assertEquals("TYPE_MISMATCH", result.property("errors.typeMismatch"));
            assertEquals("TRANSACTION_CLOSED", result.property("errors.getAfterCommit"));
            assertEquals("ACTIVE_TRANSACTIONS", result.property("errors.sessionActive"));
            assertEquals("ACTIVE_TRANSACTIONS", result.property("errors.databaseActive"));
            assertEquals("MIGRATION_REQUIRED", result.property("errors.drift"),
                    "Swapping Field IDs under a retained Class ID is a migration-required "
                            + "identity change and fails closed (compatible changes now evolve)");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.transientKeyword"),
                    "A Java transient field cannot be persisted");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.transientAnnotation"),
                    "An @Transient field cannot be persisted");
            assertEquals("FIELD_ACCESS_FAILED", result.property("errors.capture"),
                    "A throwing accessor is a graph-capture failure");
            assertEquals("TRANSACTION_POISONED", result.property("errors.rollbackOnlyPersist"),
                    "A graph-capture failure makes the write transaction rollback-only");
            assertEquals("TRANSACTION_POISONED", result.property("errors.rollbackOnlyCommit"),
                    "A rollback-only transaction cannot commit");
        });

    }

    @Test
    void multipleClassesAndObjectsKeepDeterministicStateAcrossReopen() {
        Path database = parent("multi").resolve("database");

        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> TracerFixture.run(
                        space, directory, options),
                "scenario=multi"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("2", result.property("multi.classes"));
            assertEquals(result.property("multi.person.classId"), result.property("multi.reopen.person.classId"));
            assertEquals(result.property("multi.address.classId"), result.property("multi.reopen.address.classId"));
            assertEquals("Alpha|1|null", result.property("multi.alpha"));
            assertEquals("Beta|2|3", result.property("multi.beta"));
            assertEquals("Lyon", result.property("multi.place"));
        });

    }

    @Test
    void committedOidAndClassIdHighWaterMarksSurviveReopen() {
        Path database = parent("highwater").resolve("database");

        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> TracerFixture.run(
                        space, directory, options),
                "scenario=highwater"
        );

        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("1", result.property("highwater.first"));
            assertEquals("2", result.property("highwater.second"));
            assertEquals("2", result.property("highwater.address.classId"),
                    "A new class after reopen takes the next Class ID");
            assertEquals("3", result.property("highwater.third"),
                    "A committed OID is never recycled after reopen");
            assertEquals("Third", result.property("highwater.third.name"));
            assertEquals("Second", result.property("highwater.second.name"));
        });

    }

    @Test
    void chainedAndSignedCommitsAdvanceAndSurviveReopen() {
        ModulePathProcess.Result hash = ApplicationFixtureModes.run(
                workspace, parent("chained-hash"), IntegrityMode.HASH_CHAIN,
                (space, directory, options) -> TracerFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=chained");

        assertEquals("Chain|10|null", hash.property("chained.first"));
        assertEquals("Chain2|11|5", hash.property("chained.second"));
        assertChainHeads(hash);

        ModulePathProcess.Result signed = ApplicationFixtureModes.run(
                workspace, parent("chained-signed"), IntegrityMode.SIGNED_HASH_CHAIN,
                (space, directory, options) -> TracerFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=chained");
        assertEquals("Chain|10|null", signed.property("chained.first"));
        assertEquals("Chain2|11|5", signed.property("chained.second"));
        assertChainHeads(signed);
    }

    private static void assertChainHeads(ModulePathProcess.Result result) {
        int segments = Integer.parseInt(result.property("mutations.count"));
        assertTrue(segments >= 1, "A chained commit wrote at least one segment");
        List<byte[]> heads = new ArrayList<>();
        for (int index = 0; index < segments; index++) {
            byte[] content = LogBytes.unhex(result.property("mutations." + index + ".hex"));
            SegmentView view = SegmentView.parse(content);
            for (SegmentView.Transaction transaction : view.transactions()) {
                if (!transaction.terminal().isCommit()) {
                    continue;
                }
                byte[] payload = transaction.terminal().payload();
                long integrityLength = LogBytes.u32(payload, 52);
                assertTrue(integrityLength >= 70, "A chained commit carries the 70-byte chain block");
                heads.add(LogBytes.slice(payload, 56 + 6, 32));
                heads.add(LogBytes.slice(payload, 56 + 38, 32));
            }
        }
        assertEquals(4, heads.size(), "Two committed transactions carry two chain heads");
        assertArrayEquals(heads.get(1), heads.get(2), "The second commit chains from the first");
        assertFalse(Arrays.equals(heads.get(0), heads.get(1)), "A commit advances the chain");
        assertFalse(Arrays.equals(new byte[32], heads.get(1)), "A chained head is non-zero");
    }

    private static Path parent(String name) {
        try {
            return java.nio.file.Files.createDirectories(workspace.resolve(name));
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }
}
