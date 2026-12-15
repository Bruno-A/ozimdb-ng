package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves deterministic sort, pagination, and page-only hydration (ticket 19)
 * through the real engine.
 *
 * <p>Every case runs in a child JVM on a real module path: lexicographic sorts
 * follow the persisted comparators with nulls first ascending and last
 * descending and implicit {@code Oid ASC} as the final tie-breaker, exact
 * residual filtering precedes offset and limit, only the selected page is
 * hydrated so off-page constructor, adapter, and cycle failures cannot fail a
 * query, and a successful page stays valid and unmodifiable after its creating
 * transaction closes and after later commits. Expected orders are literals
 * derived from the Query Planner, Comparator, and Null Predicate decisions.</p>
 */
class SortPaginationAcceptanceTest {

    @TempDir
    Path workspace;

    @Test
    void predicatesAndSortsEvaluatePostUpcasterValues() {
        ModulePathProcess.Result result = run("migrated");
        assertEquals("M:alpha/99", result.property("migrated.whereRewritten"),
                "The predicate sees the label the bound upcaster rewrites surviving field 1 to");
        assertEquals("", result.property("migrated.whereStored"),
                "The stored pre-upcast label no longer matches after migration");
        assertEquals("M:gamma/97,M:beta/98,M:alpha/99", result.property("migrated.sortRank"),
                "Sorting sees the ranks the upcaster rewrites (100 - stored), not the stored order");
        assertEquals("0:0", result.property("migrated.limitZero"),
                "Evaluation migrates at IR level only: limit(0) still constructs nothing");
        assertEquals("UPCASTER_MISSING", result.property("migrated.missingWhereCode"),
                "A predicate over rows needing a migration whose executor is unbound fails the query");
        assertEquals("UPCASTER_MISSING", result.property("migrated.missingSortCode"),
                "A sort over rows needing that migration likewise fails the query");
        assertEquals("2", result.property("migrated.missingUnaffected"),
                "The same transaction still serves unaffected inspection after the failed queries");
    }

    @Test
    void lexicographicSortsPlaceNullsPerDirectionAndBreakTiesByOid() {
        ModulePathProcess.Result result = run("order");
        // Null ages first (their names order them: a before m), then age 10 with
        // its null name first, then age 20.
        assertEquals("r2,r1,r3,r5,r4,r6", result.property("order.ascAgeName"), result.output());
        // Descending reverses non-null values and puts nulls last per key: age 20,
        // then age 10 by descending name with the null name last, then null ages
        // by descending name (m before a).
        assertEquals("r6,r4,r5,r3,r1,r2", result.property("order.descAgeName"), result.output());
        // Appended keys keep each key's own direction: null ages by descending
        // name (m before a), then age 10 by descending name, then age 20.
        assertEquals("r1,r2,r4,r5,r3,r6", result.property("order.mixedDirections"), result.output());
        // One key only: equal ages (both null, and the three 10s) fall through to
        // implicit Oid ASC, which is also the whole order when no sort is given.
        assertEquals("r1,r2,r3,r4,r5,r6", result.property("order.ascAgeOnly"), result.output());
        assertEquals("r1,r2,r3,r4,r5,r6", result.property("order.noSort"), result.output());
        // Name descending: z, m, the three a rows in Oid order, null name last.
        assertEquals("r4,r1,r2,r5,r6,r3", result.property("order.descNameOnly"), result.output());
        // A repeated orderBy appends keys exactly like one multi-key call.
        assertEquals("r2,r1,r3,r5,r4,r6", result.property("order.appendedKeys"), result.output());
        // Residual filtering precedes pagination even when the filter removes a
        // null-age row: TRUE rows by name are r3 (null name first), r5, r6 (a, in
        // Oid order), r4 (z), so the first page of two is r3,r5. Paginating
        // before filtering would instead surface r3,r2 and then drop r2.
        assertEquals("r3,r5", result.property("order.residualNullPage"), result.output());
        // A tie group split across a page boundary neither repeats nor drops
        // rows: age-ascending pages of two are (r1,r2), (r3,r4), (r5,r6).
        assertEquals("r2,r3", result.property("order.tieSplitPage1"), result.output());
        assertEquals("r4,r5", result.property("order.tieSplitPage2"), result.output());
    }

    @Test
    void sortsUsePersistedComparatorsNotJavaOrCodecOrder() {
        ModulePathProcess.Result result = run("ordertypes");
        // BigDecimal equality is numeric and scale-insensitive: 1.00 and 1.0 tie
        // and fall through to Oid, then 2.0, then 10.0 numerically (not "10" < "2").
        assertEquals("a,b,c,d", result.property("otypes.amountAsc"), result.output());
        // The tie falls through to the next explicit key before Oid.
        assertEquals("b,a,c,d", result.property("otypes.amountAscIdDesc"), result.output());
        // UUID order is unsigned: 00..01, 7f.., 80.., ff.. (signed Java order differs).
        assertEquals("a,d,c,b", result.property("otypes.tokenAsc"), result.output());
        assertEquals("b,c,d,a", result.property("otypes.tokenDesc"), result.output());
        // Byte arrays order unsigned lexicographically, shorter prefix first:
        // {1}, {1,0}, {0x7f}, {0x80} held by b, a, d, c.
        assertEquals("b,a,d,c", result.property("otypes.blobAsc"), result.output());
        // Floating total order: -infinity, -0.0, +0.0, NaN; descending reverses it.
        assertEquals("d,a,b,c", result.property("otypes.ratioAsc"), result.output());
        assertEquals("c,b,a,d", result.property("otypes.ratioDesc"), result.output());
        // Enum order is UTF-8 name order (APPLE, MANGO, ZEBRA), never declaration
        // order (ZEBRA, APPLE, MANGO); the two APPLE rows tie-break by Oid.
        assertEquals("b,d,c,a", result.property("otypes.colorAsc"), result.output());
        // String order is code-point order: a (0x61), U+D7FF, U+E000, U+10000
        // (UTF-16 unit order would place the supplementary character second).
        assertEquals("c,d,a,b", result.property("otypes.textAsc"), result.output());
        // OffsetDateTime order is instant order: 23:00Z, 00:00Z (02:00+02:00),
        // 01:00Z, 01:30Z (00:30-01:00); local-time order would differ.
        assertEquals("d,a,b,c", result.property("otypes.atAsc"), result.output());
        // Boolean false before true, ties by Oid; CHAR by scalar value.
        assertEquals("b,d,a,c", result.property("otypes.flagAsc"), result.output());
        assertEquals("c,a,b,d", result.property("otypes.chAsc"), result.output());
    }

    @Test
    void residualFilteringPrecedesOffsetAndLimitAndPagesWalkDeterministically() {
        ModulePathProcess.Result result = run("page");
        // Repeated where combines with AND.
        assertEquals("p2,p4,p5", result.property("page.repeatedWhere"), result.output());
        // Filtered-out rows never consume limit slots (candidate pagination is
        // forbidden): the first two TRUE rows are p3, p4.
        assertEquals("p3,p4", result.property("page.residualBeforeLimit"), result.output());
        assertEquals("p5,p4", result.property("page.residualBeforeOffsetLimitDesc"), result.output());
        // Pages of two over the implicit Oid order walk the full set with no
        // repeats or gaps, and pagination past the end is empty, never an error.
        assertEquals("p1,p2", result.property("page.walk0"), result.output());
        assertEquals("p3,p4", result.property("page.walk2"), result.output());
        assertEquals("p5,p6", result.property("page.walk4"), result.output());
        assertEquals("0", result.property("page.offsetAtEnd"), result.output());
        assertEquals("0", result.property("page.offsetBeyond"), result.output());
        assertEquals("p5,p6", result.property("page.limitBeyondEnd"), result.output());
        assertEquals("0:true", result.property("page.limitZero"), result.output());
        // The query value is immutable: limiting a derivation leaves the base intact.
        assertEquals("p1,p2", result.property("page.baseLimited"), result.output());
        assertEquals("p1,p2,p3,p4,p5,p6", result.property("page.baseUnlimited"), result.output());
        assertEquals("p1,p2", result.property("page.emptyOrderBy"), result.output());
        assertEquals("IllegalArgumentException", result.property("page.negativeOffset"), result.output());
        assertEquals("IllegalArgumentException", result.property("page.negativeLimit"), result.output());
        assertEquals("IllegalArgumentException", result.property("page.negativeLimitMin"), result.output());
    }

    @Test
    void onlyTheSelectedPageIsHydratedForConstructorAndAdapterFailures() {
        ModulePathProcess.Result result = run("pagehydration");
        // limit(1) over name order a-ok, b-boom, c-ok constructs only a-ok; the
        // off-page boom constructor is never attempted.
        assertEquals("a-ok:1:1:0", result.property("hyd.limit1"), result.output());
        // An offset page past the boom row likewise constructs only its own row.
        assertEquals("c-ok:1:1:0", result.property("hyd.offsetPage"), result.output());
        // limit(0) constructs nothing and returns an empty unmodifiable list.
        assertEquals("0:true:0:0", result.property("hyd.limitZero"), result.output());
        // On-page failure returns no partial list (the call throws), the boom
        // constructor is attempted exactly once, and the same transaction still
        // serves unaffected rows afterwards.
        assertEquals("CONSTRUCTOR_REJECTED", result.property("hyd.fullCode"), result.output());
        assertEquals("2:1", result.property("hyd.fullCounts"), result.output());
        assertEquals("a-ok", result.property("hyd.unaffectedAfterFailure"), result.output());
        // Adapter decode runs only for hydrated page rows: one call for the
        // on-page row, zero for limit(0), and the armed bad row fails the query
        // only when it is inside the selected page.
        assertEquals("a-good:good:1", result.property("adapt.limit1"), result.output());
        assertEquals("ADAPTER_ROUNDTRIP_MISMATCH", result.property("adapt.offsetPageCode"), result.output());
        assertEquals("0:true:0", result.property("adapt.limitZero"), result.output());
        assertEquals("ADAPTER_ROUNDTRIP_MISMATCH", result.property("adapt.fullCode"), result.output());
    }

    @Test
    void offPageCycleFailuresDoNotFailTheQueryButOnPageOnesReturnNoPartialList() {
        ModulePathProcess.Result result = run("cycle");
        assertEquals("0:true:0", result.property("cycle.limitZero"), result.output());
        // The offset page holds only the acyclic row; the stored record-only
        // cycle on the skipped row is never constructed (one construction).
        assertEquals("b-good:7:null:1", result.property("cycle.offsetPage"), result.output());
        // With the cyclic row on the page the query fails with no partial list
        // and no constructor runs (cycle validation precedes construction);
        // unaffected rows remain queryable in the same transaction afterwards.
        assertEquals("UNSUPPORTED_GRAPH_CYCLE", result.property("cycle.onPageCode"), result.output());
        assertEquals("0", result.property("cycle.onPageConstructions"), result.output());
        assertEquals("b-good", result.property("cycle.unaffectedAfterFailure"), result.output());
        assertEquals("UNSUPPORTED_GRAPH_CYCLE", result.property("cycle.fullCode"), result.output());
    }

    @Test
    void successfulPagesRemainValidAfterTransactionCloseAndLaterCommits() {
        ModulePathProcess.Result result = run("validity");
        assertEquals("d2,d1", result.property("valid.onPage"), result.output());
        // Every query operation is confined to its transaction's owning thread.
        assertEquals("THREAD_CONFINEMENT_VIOLATION", result.property("valid.foreignList"), result.output());
        assertEquals("THREAD_CONFINEMENT_VIOLATION", result.property("valid.foreignWhere"), result.output());
        assertEquals("THREAD_CONFINEMENT_VIOLATION", result.property("valid.foreignOrderBy"), result.output());
        assertEquals("THREAD_CONFINEMENT_VIOLATION", result.property("valid.foreignOffset"), result.output());
        assertEquals("THREAD_CONFINEMENT_VIOLATION", result.property("valid.foreignLimit"), result.output());
        // The materialized page is unaffected by its transaction closing.
        assertEquals("d2,d1:2:true", result.property("valid.afterClose"), result.output());
        // Every query operation on the closed transaction reports TRANSACTION_CLOSED.
        assertEquals("TRANSACTION_CLOSED", result.property("valid.listAfterClose"), result.output());
        assertEquals("TRANSACTION_CLOSED", result.property("valid.whereAfterClose"), result.output());
        assertEquals("TRANSACTION_CLOSED", result.property("valid.orderByAfterClose"), result.output());
        assertEquals("TRANSACTION_CLOSED", result.property("valid.offsetAfterClose"), result.output());
        assertEquals("TRANSACTION_CLOSED", result.property("valid.limitAfterClose"), result.output());
        // A later commit does not reach back into the returned page, while a
        // fresh transaction sees the new row.
        assertEquals("d2,d1:2:true", result.property("valid.afterLaterCommit"), result.output());
        assertEquals("d3,d2,d1", result.property("valid.freshAfterCommit"), result.output());
    }

    private ModulePathProcess.Result run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        try {
            java.nio.file.Files.createDirectories(database.getParent());
        } catch (java.io.IOException failure) {
            throw new AssertionError("Cannot create the fixture parent directory", failure);
        }
        return SortPaginationFixture.run(workspace, database, "scenario=" + scenario);
    }
}
