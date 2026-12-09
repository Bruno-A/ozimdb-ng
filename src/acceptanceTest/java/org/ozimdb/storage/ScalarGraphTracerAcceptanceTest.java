package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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

        ModulePathProcess.Result result = TracerFixture.run(workspace, database, "scenario=lifecycle");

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
    }

    @Test
    void rollbackAndCloseWithoutCommitLeaveNoVisibleState() {
        Path database = parent("rollback").resolve("database");

        ModulePathProcess.Result result = TracerFixture.run(workspace, database, "scenario=rollback");

        assertEquals("0", result.property("rollback.catalog.size"),
                "A rolled-back schema registration is not visible");
        assertEquals("true", result.property("rollback.classId.reused"),
                "An aborted Class ID allocation is not durable and may be reused");
        assertEquals("ENTITY_NOT_FOUND", result.property("rollback.visible"));
        assertEquals("0", result.property("rollback.reopen.catalog.size"),
                "Reopen sees no catalog mutation from a rollback");
        assertEquals("0", result.property("close.catalog.size"),
                "Closing a write transaction without commit aborts its reservation");
    }

    @Test
    void persistingAnAttachedRootDoesNotImplicitlyUpdateIt() {
        Path database = parent("attached").resolve("database");

        ModulePathProcess.Result result = TracerFixture.run(workspace, database, "scenario=attached");

        assertEquals("true", result.property("attached.same"),
                "Persisting the same attached root returns its existing OID");
        assertEquals("Ada|41|null", result.property("attached.person"),
                "The second persist did not capture the later Java mutation");
    }

    @Test
    void deterministicFailuresSurfaceThroughThePublicTaxonomy() {
        Path database = parent("errors").resolve("database");

        ModulePathProcess.Result result = TracerFixture.run(workspace, database, "scenario=errors");

        assertEquals("CLASS_NOT_REGISTERED", result.property("errors.unregistered"));
        assertEquals("EMPTY_TRANSACTION", result.property("errors.empty"));
        assertEquals("TRANSACTION_CLOSED", result.property("errors.commitAfterTerminal"));
        assertEquals("ENTITY_NOT_FOUND", result.property("errors.missing"));
        assertEquals("TYPE_MISMATCH", result.property("errors.typeMismatch"));
        assertEquals("TRANSACTION_CLOSED", result.property("errors.getAfterCommit"));
        assertEquals("ACTIVE_TRANSACTIONS", result.property("errors.sessionActive"));
        assertEquals("ACTIVE_TRANSACTIONS", result.property("errors.databaseActive"));
        assertEquals("SCHEMA_VERSION_CONFLICT", result.property("errors.drift"),
                "A changed declaration under a retained Class ID fails closed");
    }

    @Test
    void multipleClassesAndObjectsKeepDeterministicStateAcrossReopen() {
        Path database = parent("multi").resolve("database");

        ModulePathProcess.Result result = TracerFixture.run(workspace, database, "scenario=multi");

        assertEquals("2", result.property("multi.classes"));
        assertEquals(result.property("multi.person.classId"), result.property("multi.reopen.person.classId"));
        assertEquals(result.property("multi.address.classId"), result.property("multi.reopen.address.classId"));
        assertEquals("Alpha|1|null", result.property("multi.alpha"));
        assertEquals("Beta|2|3", result.property("multi.beta"));
        assertEquals("Lyon", result.property("multi.place"));
    }

    @Test
    void committedOidAndClassIdHighWaterMarksSurviveReopen() {
        Path database = parent("highwater").resolve("database");

        ModulePathProcess.Result result = TracerFixture.run(workspace, database, "scenario=highwater");

        assertEquals("1", result.property("highwater.first"));
        assertEquals("2", result.property("highwater.second"));
        assertEquals("2", result.property("highwater.address.classId"),
                "A new class after reopen takes the next Class ID");
        assertEquals("3", result.property("highwater.third"),
                "A committed OID is never recycled after reopen");
        assertEquals("Third", result.property("highwater.third.name"));
        assertEquals("Second", result.property("highwater.second.name"));
    }

    @Test
    void chainedAndSignedCommitsAdvanceAndSurviveReopen() {
        String hash = runChained("hash", "HASH_CHAIN");
        assertEquals("Chain2|11|5", hash);
        String signed = runChained("signed", "SIGNED_HASH_CHAIN");
        assertEquals("Chain2|11|5", signed);
    }

    private static String runChained(String name, String mode) {
        Path database = parent("chained-" + name).resolve("database");
        ModulePathProcess.Result result =
                TracerFixture.run(workspace, database, "scenario=chained", "mode=" + mode);
        assertEquals("Chain|10|null", result.property("chained.first"));
        return result.property("chained.second");
    }

    private static Path parent(String name) {
        try {
            return java.nio.file.Files.createDirectories(workspace.resolve(name));
        } catch (java.io.IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
    }
}
