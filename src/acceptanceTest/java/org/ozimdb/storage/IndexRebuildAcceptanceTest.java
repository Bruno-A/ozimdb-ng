package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves recovery rebuild and pending derived state (ticket 22): reopening
 * rebuilds indexes whose executable semantics are available from authoritative
 * state, while custom-tokenizer and migration-dependent definitions stay
 * internally pending (never substituted) and scan only where exact semantics
 * remain evaluable.
 */
class IndexRebuildAcceptanceTest {

    @TempDir
    Path workspace;

    @Test
    void customTokenizerIndexStaysPendingUntilTheTokenizerIsRegistered() {
        ModulePathProcess.Result result = run("pendingcustom");
        assertEquals("1", result.property("pc.indexId"), result.output());
        assertEquals("1", result.property("pc.catalogWithoutTokenizer"), result.output());
        assertEquals("Alpha beta,alpha GAMMA", result.property("pc.builtinScan"), result.output());
        assertEquals("op=scan;used=;fallback=pending-index;residual=true",
                result.property("pc.builtinScanPlan"), result.output());
        assertEquals("Alpha beta", result.property("pc.customProbe"), result.output());
        assertEquals("op=fulltext-probe;used=1;fallback=;residual=true",
                result.property("pc.customProbePlan"), result.output());
    }

    @Test
    void migrationDependentIndexStaysPendingUntilExecutablesAreBound() {
        ModulePathProcess.Result result = run("pendingmigration");
        assertEquals("1", result.property("pm.indexId"), result.output());
        assertEquals("1", result.property("pm.catalogPending"), result.output());
        assertEquals("UPCASTER_MISSING", result.property("pm.pendingEq5Code"),
                "A predicate over a row whose migration executor is unbound fails the query "
                        + "(decision 05) instead of evaluating the stored value: " + result.output());
        assertEquals("UPCASTER_MISSING", result.property("pm.pendingGetOld"), result.output());
        assertEquals("1", result.property("pm.catalogBound"), result.output());
        assertEquals("9", result.property("pm.boundEq9"), result.output());
        assertEquals("op=scan;used=;fallback=migration;residual=true",
                result.property("pm.boundEq9Plan"),
                "With the executor bound, evaluation is post-upcast and stored-value probing "
                        + "is not a safe superset, so the plan scans: " + result.output());
        assertEquals("9", result.property("pm.boundGetOld"), result.output());
    }

    private ModulePathProcess.Result run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        try {
            Files.createDirectories(database.getParent());
        } catch (IOException failure) {
            throw new AssertionError("Cannot create the fixture parent directory", failure);
        }
        return IndexEvolutionFixture.run(workspace, database, "scenario=" + scenario);
    }
}
