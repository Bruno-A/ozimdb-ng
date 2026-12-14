package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the deterministic planner algebra (ticket 21) through the real engine:
 * AND intersection, complete-OR union with deduplication, safe double-negation
 * and null-test normalization owned by the planner (the original predicate
 * still governs residual evaluation), proven contradictions as the empty
 * candidate set, and recorded scan fallbacks for incomplete OR, general NOT,
 * and {@code ne} — with every indexed result pinned to an independent literal
 * row set that the pre-index baseline scan already produced.
 */
class QueryPlannerAcceptanceTest {

    @TempDir
    Path workspace;

    @Test
    void plannerAlgebraIntersectsUnionsNormalizesAndFallsBackDeterministically() {
        ModulePathProcess.Result result = run();
        String out = result.output();
        // Baseline scans before any index exists pin the literal truth.
        assertEquals("p2", result.property("base.andSingles"), out);
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("base.andSinglesPlan"), out);
        assertEquals("p1,p2", result.property("base.orComplete"), out);
        assertEquals("op=scan;used=;fallback=no-index,incomplete-or;residual=true", result.property("base.orCompletePlan"), out);
        assertEquals("p5", result.property("base.composite"), out);
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("base.compositePlan"), out);
        assertEquals("p1,p2,p6", result.property("base.ft"), out);
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("base.ftPlan"), out);
        assertEquals("p1,p2,p4,p5,p7", result.property("base.notNull"), out);
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("base.notNullPlan"), out);
        // Index ids and the staged/pinned catalog boundary.
        assertEquals("1", result.property("idx.ageId"), out);
        assertEquals("2", result.property("idx.cityId"), out);
        assertEquals("3", result.property("idx.nameId"), out);
        assertEquals("4", result.property("idx.compositeId"), out);
        assertEquals("5", result.property("idx.ftId"), out);
        assertEquals("p2", result.property("staged.pinnedBefore"), out);
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("staged.pinnedBeforePlan"), out);
        assertEquals("p2", result.property("staged.afterDefine"), out);
        assertEquals("op=index-intersection;used=1,3;fallback=;residual=true", result.property("staged.afterDefinePlan"), out);
        // AND intersection across single-field, composite, and full-text probes.
        assertEquals("p2", result.property("and.singles"), out);
        assertEquals("op=index-intersection;used=1,3;fallback=;residual=true", result.property("and.singlesPlan"), out);
        assertEquals("p5", result.property("and.composite"), out);
        assertEquals("op=composite-probe;used=4;fallback=;residual=true", result.property("and.compositePlan"), out);
        assertEquals("p1", result.property("and.compositeEq"), out);
        assertEquals("op=composite-probe;used=4;fallback=;residual=true", result.property("and.compositeEqPlan"), out);
        assertEquals("p2", result.property("and.ft"), out);
        assertEquals("op=index-intersection;used=1,5;fallback=;residual=true", result.property("and.ftPlan"), out);
        assertEquals("", result.property("and.residual"), out);
        assertEquals("op=index-intersection;used=1;fallback=no-index;residual=true", result.property("and.residualPlan"), out);
        // Complete OR unions, including composite/full-text branches and deduplication.
        assertEquals("p1,p2", result.property("or.singles"), out);
        assertEquals("op=index-union;used=1,2;fallback=;residual=true", result.property("or.singlesPlan"), out);
        assertEquals("p1,p2,p6", result.property("or.ft"), out);
        assertEquals("op=index-union;used=1,5;fallback=;residual=true", result.property("or.ftPlan"), out);
        assertEquals("p1,p4", result.property("or.compositeBranch"), out);
        assertEquals("op=index-union;used=3,4;fallback=;residual=true", result.property("or.compositeBranchPlan"), out);
        assertEquals("p1,p2,p3,p5", result.property("or.overlap"), out);
        assertEquals("op=index-union;used=1,2;fallback=;residual=true", result.property("or.overlapPlan"), out);
        assertEquals("p1,p7", result.property("or.nested"), out);
        assertEquals("op=index-union;used=1,2;fallback=;residual=true", result.property("or.nestedPlan"), out);
        // Incomplete OR scans at its own level; an enclosing AND still narrows.
        assertEquals("p1,p3", result.property("or.incompleteUnindexed"), out);
        assertEquals("op=scan;used=;fallback=no-index,incomplete-or;residual=true", result.property("or.incompleteUnindexedPlan"), out);
        assertEquals("p1,p2,p4,p5,p7", result.property("or.incompleteNe"), out);
        assertEquals("op=scan;used=;fallback=unsupported-predicate,incomplete-or;residual=true", result.property("or.incompleteNePlan"), out);
        assertEquals("p1", result.property("or.incompleteInsideAnd"), out);
        assertEquals("op=index-intersection;used=3;fallback=no-index,incomplete-or;residual=true", result.property("or.incompleteInsideAndPlan"), out);
        assertEquals("p1", result.property("or.completeInsideAnd"), out);
        assertEquals("op=index-intersection;used=1,4;fallback=;residual=true", result.property("or.completeInsideAndPlan"), out);
        // Safe normalization probes; general NOT and ne scan. P OR NOT P is not TRUE.
        assertEquals("p2,p5", result.property("not.double"), out);
        assertEquals("op=index-probe;used=1;fallback=;residual=true", result.property("not.doublePlan"), out);
        assertEquals("p1,p2,p4,p5,p7", result.property("not.isNull"), out);
        assertEquals("op=index-probe;used=1;fallback=;residual=true", result.property("not.isNullPlan"), out);
        assertEquals("p3,p6", result.property("not.isNotNull"), out);
        assertEquals("op=index-probe;used=1;fallback=;residual=true", result.property("not.isNotNullPlan"), out);
        assertEquals("p1", result.property("not.doubleAnd"), out);
        assertEquals("op=composite-probe;used=4;fallback=;residual=true", result.property("not.doubleAndPlan"), out);
        assertEquals("p1,p4,p7", result.property("not.generalEq"), out);
        assertEquals("op=scan;used=;fallback=unsupported-predicate;residual=true", result.property("not.generalEqPlan"), out);
        assertEquals("p1,p2,p5,p7", result.property("not.generalRange"), out);
        assertEquals("op=scan;used=;fallback=unsupported-predicate;residual=true", result.property("not.generalRangePlan"), out);
        assertEquals("p2,p4,p5", result.property("not.generalOr"), out);
        assertEquals("op=scan;used=;fallback=unsupported-predicate;residual=true", result.property("not.generalOrPlan"), out);
        assertEquals("p1,p2,p4,p5,p7", result.property("not.selfOr"), out);
        assertEquals("op=scan;used=;fallback=unsupported-predicate,incomplete-or;residual=true", result.property("not.selfOrPlan"), out);
        assertEquals("p1,p4,p7", result.property("ne.scan"), out);
        assertEquals("op=scan;used=;fallback=unsupported-predicate;residual=true", result.property("ne.scanPlan"), out);
        // Proven contradictions are the empty candidate set, complete even inside OR.
        for (String key : new String[] {
                "c.rangeEmpty", "c.eqOutside", "c.twoEq", "c.nullBoth", "c.nullAndEq",
                "c.pAndNotP", "c.equalExclusive", "c.eqAndNe"}) {
            assertEquals("", result.property(key), key + ": " + out);
            assertEquals("op=empty;used=;fallback=contradiction;residual=true", result.property(key + "Plan"), key + ": " + out);
        }
        assertEquals("p2", result.property("c.insideOr"), out);
        assertEquals("op=index-union;used=2;fallback=contradiction;residual=true", result.property("c.insideOrPlan"), out);
        assertEquals("", result.property("c.withFt"), out);
        assertEquals("op=empty;used=;fallback=contradiction;residual=true", result.property("c.withFtPlan"), out);
        // Residual filtering precedes sorting and pagination in every plan shape.
        assertEquals("p2,p5,p1", result.property("sort.indexed"), out);
        assertEquals("op=index-probe;used=1;fallback=;residual=true", result.property("sort.indexedPlan"), out);
        assertEquals("p5,p1", result.property("sort.compositeDesc"), out);
        assertEquals("op=composite-probe;used=4;fallback=;residual=true", result.property("sort.compositeDescPlan"), out);
        assertEquals("p2,p5", result.property("sort.unionPage"), out);
        assertEquals("op=index-union;used=1;fallback=;residual=true", result.property("sort.unionPagePlan"), out);
        // An aborted definition is pending/aborted state: it never probes.
        assertEquals("6", result.property("idx.abortedId"), out);
        assertEquals("5", result.property("abort.catalogSize"), out);
        assertEquals("p1", result.property("abort.bioEq"), out);
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("abort.bioEqPlan"), out);
    }

    private ModulePathProcess.Result run() {
        Path database = workspace.resolve("planner").resolve("database");
        try {
            java.nio.file.Files.createDirectories(database.getParent());
        } catch (java.io.IOException failure) {
            throw new AssertionError("Cannot create the fixture parent directory", failure);
        }
        return QueryPlannerFixture.run(workspace, database, "scenario=planner");
    }
}
