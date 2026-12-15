package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves ticket 27 at the public API seam, in every Integrity Mode.
 *
 * <p>A failure mid-transaction publishes nothing: a schema batch rejected for
 * one invalid declaration registers no class at all, an adapter that refuses
 * one value rolls back the whole write overlay (including the valid object
 * staged before it, whose OID the next transaction may reuse), and an aborted
 * index definition leaves the committed catalog and query results untouched.
 * Hostile query bounds are answered without allocation blow-up, and a
 * million-scale payload round-trips through close and reopen byte-for-byte.</p>
 */
class IntegratedHardeningAcceptanceTest {

    @TempDir
    static Path workspace;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() {
        result = ApplicationFixtureModes.runAll(
                workspace, workspace.resolve("integrated"),
                (space, directory, options) -> HardeningFixture.run(
                        space, directory.resolve("database"), options),
                "scenario=integrated");
    }

    @Test
    void aRejectedSchemaBatchRegistersNoClassAtAll() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("FINAL_POJO_FIELD_UNSUPPORTED", output.property("schemaBatch.code"),
                    output.output());
            assertEquals("CLASS_NOT_REGISTERED", output.property("schemaBatch.queryUnregistered"));
        });
    }

    @Test
    void anAdapterFailureRollsBackTheWholeWriteOverlayAndReusesTheProvisionalOid() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("ADAPTER_ROUNDTRIP_MISMATCH", output.property("adapter.code"));
            assertEquals("0", output.property("adapter.visibleAfterRollback"),
                    "Neither the refused value nor the valid object staged before it is visible");
            assertEquals("true", output.property("adapter.oidReused"),
                    "The aborted provisional OID is allocated again by the next transaction");
            assertEquals("1", output.property("adapter.visibleAfterGood"));
            assertEquals("ok", output.property("adapter.text"));
        });
    }

    @Test
    void anAbortedIndexChangeLeavesCatalogAndResultsUntouched() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("INVALID_INDEX_DEFINITION", output.property("index.badCode"));
            assertEquals("0", output.property("index.catalogAfterRollback"));
            assertEquals("1", output.property("index.scanResult"));
            assertEquals("1", output.property("index.catalogAfterCommit"));
            assertEquals("1", output.property("index.indexedResult"));
            assertEquals("1", output.property("index.catalogAfterAbort"),
                    "A rolled-back second definition never reaches the catalog");
        });
    }

    @Test
    void hostileQueryBoundsAreAnsweredWithoutAllocatingTheBound() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("0", output.property("limit.offsetMax"));
            assertEquals("3", output.property("limit.limitMax"));
            assertEquals("0", output.property("limit.limitZero"));
            assertEquals("IllegalArgumentException", output.property("limit.offsetNegative"));
            assertEquals("IllegalArgumentException", output.property("limit.limitNegative"));
        });
    }

    @Test
    void aMillionScalePayloadRoundTripsThroughCloseAndReopen() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("1", output.property("large.rows"));
            assertEquals("1000000", output.property("large.textLength"));
            assertEquals("1000000", output.property("large.dataLength"));
            assertEquals("10000", output.property("large.tagsSize"));
            assertEquals("true", output.property("large.roundtrip"));
        });
    }

    @Test
    void committedStateSurvivesReopenAfterTheHostileWorkload() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("3", output.property("reopen.persons"));
            assertEquals("1", output.property("reopen.notes"));
            assertEquals("1", output.property("reopen.indexes"));
            assertEquals("1", output.property("reopen.blobRows"));
        });
    }
}
