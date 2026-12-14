package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves composite leading-prefix probing (ticket 21) through the real engine:
 * definitions require 2..32 distinct ordered-eligible fields, probes cover a
 * contiguous equality/null prefix plus at most one following range, gaps and
 * fields after the range stay residual, unsupported shapes and {@code ne}
 * fall back to a recorded scan, and indexed results match the independent
 * literal rows for every null position and sort direction.
 */
class CompositeIndexAcceptanceTest {

    @TempDir
    Path workspace;

    @Test
    void compositeLeadingPrefixProbesWithResidualAndScanFallbackEquivalence() {
        ModulePathProcess.Result result = run("composite");
        // Baseline scan before any index exists.
        assertEquals("r2,r3", result.property("base.prefix"), result.output());
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("base.prefixPlan"), result.output());
        assertEquals("r2,r3,r4,r5", result.property("base.nonLeading"), result.output());
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("base.nonLeadingPlan"), result.output());
        // Definition shape failures publish nothing.
        assertEquals("1", result.property("defs.compId"), result.output());
        assertEquals("IllegalArgumentException", result.property("defs.oneField"), result.output());
        assertEquals("INVALID_INDEX_DEFINITION", result.property("defs.dupField"), result.output());
        assertEquals("INVALID_INDEX_DEFINITION", result.property("defs.ineligible"), result.output());
        // A query constructed before the staged define keeps its pinned (empty) catalog.
        assertEquals("r2,r3,r10", result.property("staged.before"), result.output());
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("staged.beforePlan"), result.output());
        assertEquals("r3,r10", result.property("staged.after"), result.output());
        assertEquals("op=composite-probe;used=1;fallback=;residual=true", result.property("staged.afterPlan"), result.output());
        // Leading equality prefixes, with and without the following range.
        assertEquals("r2,r3,r10", result.property("q.prefix2"), result.output());
        assertEquals("op=composite-probe;used=1;fallback=;residual=true", result.property("q.prefix2Plan"), result.output());
        assertEquals("r3,r10", result.property("q.prefix3"), result.output());
        assertEquals("op=composite-probe;used=1;fallback=;residual=true", result.property("q.prefix3Plan"), result.output());
        assertEquals("r2,r3,r10", result.property("q.prefixRange"), result.output());
        assertEquals("op=composite-probe;used=1;fallback=;residual=true", result.property("q.prefixRangePlan"), result.output());
        assertEquals("r1,r7", result.property("q.rangeMerge"), result.output());
        assertEquals("op=composite-probe;used=1;fallback=;residual=true", result.property("q.rangeMergePlan"), result.output());
        // Gaps, non-leading fields and fields after a range stay residual / scan.
        assertEquals("r1,r3,r6,r10", result.property("q.gap"), result.output());
        assertEquals("op=index-intersection;used=1;fallback=unsupported-composite;residual=true", result.property("q.gapPlan"), result.output());
        assertEquals("r2,r3,r4,r5,r10", result.property("q.nonLeadingEq"), result.output());
        assertEquals("op=scan;used=;fallback=unsupported-composite;residual=true", result.property("q.nonLeadingEqPlan"), result.output());
        assertEquals("r2,r3,r4,r5,r10", result.property("q.nonLeadingRange"), result.output());
        assertEquals("op=scan;used=;fallback=unsupported-composite;residual=true", result.property("q.nonLeadingRangePlan"), result.output());
        assertEquals("r3,r10", result.property("q.afterRange"), result.output());
        assertEquals("op=index-intersection;used=1;fallback=unsupported-composite;residual=true", result.property("q.afterRangePlan"), result.output());
        assertEquals("r3", result.property("q.residualRank"), result.output());
        assertEquals("op=index-intersection;used=1;fallback=no-index;residual=true", result.property("q.residualRankPlan"), result.output());
        // Null in every composite position, plus a presence prefix.
        assertEquals("r5", result.property("q.nullEq"), result.output());
        assertEquals("op=composite-probe;used=1;fallback=;residual=true", result.property("q.nullEqPlan"), result.output());
        assertEquals("r6", result.property("q.eqNull"), result.output());
        assertEquals("op=composite-probe;used=1;fallback=;residual=true", result.property("q.eqNullPlan"), result.output());
        assertEquals("r7", result.property("q.eqEqNull"), result.output());
        assertEquals("op=composite-probe;used=1;fallback=;residual=true", result.property("q.eqEqNullPlan"), result.output());
        assertEquals("r5,r9", result.property("q.nullAlone"), result.output());
        assertEquals("op=composite-probe;used=1;fallback=;residual=true", result.property("q.nullAlonePlan"), result.output());
        assertEquals("r2,r3,r4,r10", result.property("q.presentEq"), result.output());
        assertEquals("op=composite-probe;used=1;fallback=;residual=true", result.property("q.presentEqPlan"), result.output());
        // ne never forms a prefix; sorting and pagination still run after residual filtering.
        assertEquals("r4,r8", result.property("q.ne"), result.output());
        assertEquals("op=scan;used=;fallback=unsupported-predicate;residual=true", result.property("q.nePlan"), result.output());
        assertEquals("r1,r7", result.property("q.prefixNe"), result.output());
        assertEquals("op=index-intersection;used=1;fallback=unsupported-predicate;residual=true", result.property("q.prefixNePlan"), result.output());
        assertEquals("r10,r1", result.property("q.sortPage"), result.output());
        assertEquals("op=index-intersection;used=1;fallback=unsupported-composite;residual=true", result.property("q.sortPagePlan"), result.output());
        // A second (two-field) composite and an exact duplicate all participate.
        assertEquals("2", result.property("defs.twoFieldId"), result.output());
        assertEquals("r2,r3,r10", result.property("q.multiComposite"), result.output());
        assertEquals("op=composite-probe;used=1,2;fallback=;residual=true", result.property("q.multiCompositePlan"), result.output());
        assertEquals("3", result.property("defs.dupId"), result.output());
        assertEquals("r3,r10", result.property("q.dupComposite"), result.output());
        assertEquals("op=composite-probe;used=1,2,3;fallback=;residual=true", result.property("q.dupCompositePlan"), result.output());
        assertEquals("1,2,3", result.property("catalog.ids"), result.output());
    }

    @Test
    void compositeArityBoundariesAreTwoThroughThirtyTwo() {
        ModulePathProcess.Result result = run("arity");
        assertEquals("IllegalArgumentException", result.property("arity.one"), result.output());
        assertEquals("IllegalArgumentException", result.property("arity.thirtyThree"), result.output());
        assertEquals("1", result.property("arity.thirtyTwoId"), result.output());
        assertEquals("1", result.property("arity.catalogSize"), result.output());
        assertEquals("32", result.property("arity.catalogFields"), result.output());
    }

    private ModulePathProcess.Result run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        try {
            java.nio.file.Files.createDirectories(database.getParent());
        } catch (java.io.IOException failure) {
            throw new AssertionError("Cannot create the fixture parent directory", failure);
        }
        return CompositeIndexFixture.run(workspace, database, "scenario=" + scenario);
    }
}
