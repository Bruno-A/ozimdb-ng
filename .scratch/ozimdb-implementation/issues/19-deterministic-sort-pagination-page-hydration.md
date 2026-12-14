# 19: Deterministic sort, pagination, and page-only hydration

**What to build:** Applications can retrieve stable, materialized pages with deterministic null ordering and without constructing off-page objects.

**Blocked by:** 18 — FieldRef binding and snapshot-bound 3VL scan queries.

**Governed by:** [Query Planner Contract](../../ozimdb-mvp/issues/08-query-planner-contract.md), [Index Key Type and Comparator Contract](../../ozimdb-mvp/issues/31-index-key-type-and-comparator-contract.md), [Null Predicate Semantics](../../ozimdb-mvp/issues/20-null-predicate-semantics.md).

**Status:** ready-for-agent

**Milestone:** Query/Index

- [x] Explicit lexicographic sorts use persisted comparators, nulls first ascending/last descending, and implicit `Oid ASC` as the final tie-breaker.
- [x] Repeated `where` combines with AND; repeated `orderBy` appends keys; negative offset/limit fail and `limit(0)` returns an empty immutable list.
- [x] Exact residual filtering occurs before sorting, offset, and limit; candidate pagination is forbidden.
- [x] Only the selected page is hydrated; off-page constructor/cycle/adapter failures do not fail the query.
- [x] Hydration failure returns no partial list; successful unmodifiable results remain valid after later commits and transaction close.

## Comments

- 2026-12-14: Landed the deterministic sort, pagination, and page-only hydration conformance depth over the ticket-18 scan substrate (`EngineQuery` filtering/sorting/pagination and `PersistedComparators` already implemented the pipeline; no production behaviour, public member, module descriptor, or durable byte changed). New `SortPaginationAcceptanceTest` (6 tests, with `SortPaginationFixture`/`SortPaginationFixtureSources` on the real module path) proves: lexicographic multi-key sorts with per-key direction, nulls first ascending/last descending, both-null keys falling through to the next key, and implicit `Oid ASC` including the no-sort order and tie groups split across page boundaries; persisted-comparator orders where they differ from Java/codec order (scale-insensitive `BigDecimal` equality falling through to the next key then OID, unsigned UUID and byte-array order, floating total order with distinct signed zeros and `NaN`, UTF-8 enum names over declaration order, code-point string order, `OffsetDateTime` instant order, boolean and `CHAR` order); repeated `where` as AND and repeated `orderBy` as appended keys at execution; residual filtering before offset/limit in both directions so filtered rows never consume page slots; deep page walks, end/beyond offsets, negative offset/limit rejection, and `limit(0)` constructing nothing; page-only hydration by construction/decode counts for an armed rejecting record constructor and an armed failing adapter decode (off-page by limit and by offset never attempted, on-page attempted exactly once with no partial list and the transaction still serving unaffected rows), plus a migration-created record-only cycle that succeeds off-page (`limit(0)`, offset page) and fails on-page with `UNSUPPORTED_GRAPH_CYCLE` before any construction; and successful unmodifiable pages remaining valid after transaction close and later commits, with all five query operations failing `THREAD_CONFINEMENT_VIOLATION` from a foreign thread and `TRANSACTION_CLOSED` after close. The only production-source change is `Query` javadoc: the class and each operation now name the pipeline, the lifecycle failures (confinement checked first), and the on-page hydration codes. Targeted runs before the gate: `QueryConstructionAcceptanceTest` 14, `QueryScanAcceptanceTest` 8, `SortPaginationAcceptanceTest` 6, `HydrationAcceptanceTest` 8, `GraphSchemaAcceptanceTest` 7, `MigrationPathAcceptanceTest` 7, `NamedModuleHydrationAcceptanceTest` 13, `ModuleOpeningAcceptanceTest` 4, `JavaSourceLayoutAcceptanceTest` 2 — all passing with non-zero XML counts. Contract amendments in this change: `docs/api/public-api-contract.md` §5.2 (pipeline order, deep-pagination/OID guarantee, page-only hydration failure semantics, result validity, query lifecycle, and the stored-value sort/filter boundary); foundation signature addendum §9.11 (pagination depth closed by §9.12) and new §9.12 (pipeline, comparator discriminators, page-only hydration counts, lifecycle javadoc, and the deferred boundary: full comparator vectors and single-field indexes ticket 20, candidate narrowing tickets 21–22, no physical keys built here); `docs/delivery/implementation-handoff.md` ticket-19 paragraph. Gate: `./gradlew clean acceptance` (run after this comment was written, per the closing steps; count recorded below once the gate has run).

- 2026-12-15: `./gradlew clean acceptance` passes with 513 tests and 0 failures (88 suites). `qualifiedAcceptance` remains bound to the ticket 11 revision pin and is not re-claimed here.

| Requirement | Evidence |
|---|---|
| Explicit lexicographic sorts use persisted comparators, nulls first ascending/last descending, and implicit `Oid ASC` as the final tie-breaker | `SortPaginationAcceptanceTest`, `QueryScanAcceptanceTest` |
| Repeated `where` combines with AND; repeated `orderBy` appends keys; negative offset/limit fail and `limit(0)` returns an empty immutable list | `SortPaginationAcceptanceTest`, `QueryConstructionAcceptanceTest` |
| Exact residual filtering occurs before sorting, offset, and limit; candidate pagination is forbidden | `SortPaginationAcceptanceTest` |
| Only the selected page is hydrated; off-page constructor/cycle/adapter failures do not fail the query | `SortPaginationAcceptanceTest`, `HydrationAcceptanceTest`, `MigrationPathAcceptanceTest` |
| Hydration failure returns no partial list; successful unmodifiable results remain valid after later commits and transaction close | `SortPaginationAcceptanceTest` |
| Hydration, schema-evolution, migration, and JPMS opening regressions | `HydrationAcceptanceTest`, `GraphSchemaAcceptanceTest`, `MigrationPathAcceptanceTest`, `NamedModuleHydrationAcceptanceTest`, `ModuleOpeningAcceptanceTest`, `JavaSourceLayoutAcceptanceTest` |
| Full gate | `TicketEvidenceAcceptanceTest`, `./gradlew clean acceptance` |
