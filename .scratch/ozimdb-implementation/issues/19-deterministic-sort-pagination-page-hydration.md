# 19: Deterministic sort, pagination, and page-only hydration

**What to build:** Applications can retrieve stable, materialized pages with deterministic null ordering and without constructing off-page objects.

**Blocked by:** 18 — FieldRef binding and snapshot-bound 3VL scan queries.

**Governed by:** [Query Planner Contract](../../ozimdb-mvp/issues/08-query-planner-contract.md), [Index Key Type and Comparator Contract](../../ozimdb-mvp/issues/31-index-key-type-and-comparator-contract.md), [Null Predicate Semantics](../../ozimdb-mvp/issues/20-null-predicate-semantics.md).

**Status:** ready-for-agent

**Milestone:** Query/Index

- [ ] Explicit lexicographic sorts use persisted comparators, nulls first ascending/last descending, and implicit `Oid ASC` as the final tie-breaker.
- [ ] Repeated `where` combines with AND; repeated `orderBy` appends keys; negative offset/limit fail and `limit(0)` returns an empty immutable list.
- [ ] Exact residual filtering occurs before sorting, offset, and limit; candidate pagination is forbidden.
- [ ] Only the selected page is hydrated; off-page constructor/cycle/adapter failures do not fail the query.
- [ ] Hydration failure returns no partial list; successful unmodifiable results remain valid after later commits and transaction close.
