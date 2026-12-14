# 20: Fixed comparators and transactional single-field indexes

**What to build:** Index administrators can define non-unique single-field indexes that accelerate equality/range queries while preserving exact scan semantics.

**Blocked by:** 18 — FieldRef binding and snapshot-bound 3VL scan queries; 19 — Deterministic sort, pagination, and page-only hydration.

**Governed by:** [Index Key Type and Comparator Contract](../../ozimdb-mvp/issues/31-index-key-type-and-comparator-contract.md), [Query Planner Contract](../../ozimdb-mvp/issues/08-query-planner-contract.md), [Field Reference Binding](../../ozimdb-mvp/issues/19-field-reference-binding.md).

**Status:** ready-for-agent

**Milestone:** Query/Index

- [x] Table-driven vectors cover every eligible/ineligible type, boxed equivalents, integral boundaries, Unicode, UUID high bits, byte-array prefixes, temporal offsets, BigDecimal scale, NaN, infinities, and signed zero.
- [x] Range/sort/index construction rejects ineligible types; equality-only values remain scan-capable.
- [x] `IndexRegistry.define/drop`, index payloads, checkpoint index blocks, and index high-water bind eagerly and publish atomically with object mutations.
- [x] Ordered indexes represent null as a first-class key state; candidates are supersets of `TRUE` rows and exact residual filtering preserves 3VL.
- [x] Duplicate logical indexes remain independent; deterministic plan inspection records all used IndexIds and fallback reasons.
- [x] Aborted index changes leave no catalog, allocator, or derived-state effect.

## Comments

- 2026-12-15: Landed the full fixed-comparator vectors and transactional single-field indexes over the ticket-18/19 scan substrate. `IndexPayloadCodec` implements ticket 30's `INDEX_DEFINE`/`INDEX_DROP` bodies and checkpoint index entries (the mutation body starts at the Class ID under the storage-owned identity prefix, as with `SCHEMA_DEFINE`); `DatabaseState` carries the live index catalog, log and checkpoint replay apply defines/drops atomically, checkpoint publication writes real index blocks with the live `index_count`, and the allocator never reuses a committed ID. `IndexRegistry.define` binds eagerly through the query-binding path against the staged generation and validates eligibility/distinctness/tokenizer registration before allocating or staging (`SchemaException` mapping in contract §8.1; definitions for all three kinds bind and persist, probing is single-field here); `IndexStaging` publishes one net schema→drop→define→object diff, define/drop pairs in one transaction commit no ID, and rollback leaves no catalog, allocator, or derived-state trace. `IndexPlanner` intersects single-field probes for top-level `AND` conjuncts over logical entries with null as a first-class key and records scan fallbacks for everything else, with the exact 3VL residual still governing results; deterministic plans (operation, used IndexIds ascending, fallback reasons) reach fixtures through the `QueryPlanInjection` test-support seam in the storage seam package (ADR 0014 amended in this change). Two findings are recorded in foundation addendum §9.13: `BigDecimal("1E+3")` cannot be persisted under the codec plain-form rule, so the vector stores plain `1000` and proves `1E+3` as a query operand; and `EngineWriteTransaction`'s ownership fence moved to `WriteAttachmentGuard` so the class stays under the size ceiling (689 lines) as staging lands. Targeted runs before the gate: `ComparatorIndexAcceptanceTest` 3, `QueryConstructionAcceptanceTest` 14, `QueryScanAcceptanceTest` 8, `SortPaginationAcceptanceTest` 6, `HydrationAcceptanceTest` 8, `GraphSchemaAcceptanceTest` 7, `MigrationPathAcceptanceTest` 7, `NamedModuleHydrationAcceptanceTest` 13, `ModuleOpeningAcceptanceTest` 4, `JavaSourceLayoutAcceptanceTest` 2, `TicketEvidenceAcceptanceTest` 4, `ApiManifestAcceptanceTest` 10 (compatibility report `additions: []`), `ExamplesExecutionAcceptanceTest` 3, `ExamplesCompilationAcceptanceTest` 4, `TestSupportIsolationAcceptanceTest` 6, `ModuleDescriptorContractAcceptanceTest` 11, `ModuleManifestAcceptanceTest` 2, `PackageDocumentationAcceptanceTest` 1 — all passing with non-zero XML counts. Contract amendments in this change: `docs/api/public-api-contract.md` §8.1 (eager index-definition failures, net-diff publication and provisional-ID reuse) and §5.4 (the single-field planner slice and plan-record contents); foundation signature addendum §9.13; ADR 0014 (query-plan hook paragraph); `docs/delivery/implementation-handoff.md` ticket-20 paragraph. Gate: `./gradlew clean acceptance` (run after this comment was written, per the closing steps; count recorded below once the gate has run).

- 2026-12-15: `./gradlew clean acceptance` passes with 516 tests and 0 failures (89 suites). `qualifiedAcceptance` remains bound to the ticket 11 revision pin and is not re-claimed here.

| Requirement | Evidence |
|---|---|
| Table-driven vectors cover every eligible/ineligible type, boxed equivalents, integral boundaries, Unicode, UUID high bits, byte-array prefixes, temporal offsets, BigDecimal scale, NaN, infinities, and signed zero | `ComparatorIndexAcceptanceTest` |
| Range/sort/index construction rejects ineligible types; equality-only values remain scan-capable | `ComparatorIndexAcceptanceTest`, `QueryScanAcceptanceTest` |
| `IndexRegistry.define/drop`, index payloads, checkpoint index blocks, and index high-water bind eagerly and publish atomically with object mutations | `ComparatorIndexAcceptanceTest`, `CheckpointCaptureAcceptanceTest` |
| Ordered indexes represent null as a first-class key state; candidates are supersets of `TRUE` rows and exact residual filtering preserves 3VL | `ComparatorIndexAcceptanceTest` |
| Duplicate logical indexes remain independent; deterministic plan inspection records all used IndexIds and fallback reasons | `ComparatorIndexAcceptanceTest` |
| Aborted index changes leave no catalog, allocator, or derived-state effect | `ComparatorIndexAcceptanceTest` |
| Hydration, schema-evolution, migration, and JPMS opening regressions | `HydrationAcceptanceTest`, `GraphSchemaAcceptanceTest`, `MigrationPathAcceptanceTest`, `NamedModuleHydrationAcceptanceTest`, `ModuleOpeningAcceptanceTest`, `JavaSourceLayoutAcceptanceTest` |
| Full gate | `TicketEvidenceAcceptanceTest`, `./gradlew clean acceptance` |
