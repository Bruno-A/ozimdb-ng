# 18: FieldRef binding and snapshot-bound 3VL scan queries

**What to build:** Query authors can use immutable functional field references and composable predicates that bind eagerly to stable schema IDs and execute consistently over one snapshot.

**Blocked by:** 17 — Migration paths, Upcasters, and Graph/Schema gate.

**Governed by:** [Field Reference Binding](../../ozimdb-mvp/issues/19-field-reference-binding.md), [Null Predicate Semantics](../../ozimdb-mvp/issues/20-null-predicate-semantics.md), [Query Planner Contract](../../ozimdb-mvp/issues/08-query-planner-contract.md), [Named-Module Accessor Extraction](../../ozimdb-mvp/issues/29-named-module-accessor-extraction.md).

**Status:** ready-for-agent

**Milestone:** Query/Index

- [x] Direct record/POJO/inherited/generic method references bind to exact ClassId/FieldId; lambdas, captures, static/constructor references, derived getters, and ambiguous bridges fail eagerly.
- [x] Named-module callsite opening, reusable FieldRefs, classloader isolation, and snapshot-pinned binding generations pass.
- [x] Complete SQL 3VL truth tables pass for comparisons, `AND`, `OR`, `NOT`, `ne` versus `NOT(eq)`, and null fields; null comparison operands are rejected.
- [x] Full-text construction rejects null/empty/zero-token terms; null documents are `UNKNOWN`, and scan fallback uses the selected tokenizer without requiring an index.
- [x] Query construction captures the exact root, catalogs, and staged write-overlay changes; execution never invokes accessors.

## Comments

- 2026-12-14: Implemented eager `FieldRef` capture/binding and snapshot-bound 3VL scan execution. `FieldRef.field(...)` captures the raw accessor token in `ozimdb.api` and rejects lambdas, captures/bound receivers, static and constructor references, and custom implementations with `QueryException`/`UNSUPPORTED_FIELD_ACCESSOR` before any user `writeReplace` runs (`MODULE_NOT_OPEN` for closed callsites). Registration now records the resolved accessor method per `FieldBinding` (`SchemaPlans`/`SchemaRuntime`); `where`/`orderBy` resolve the token against the exact owner hierarchy and match it to the pinned generation's `FieldId`, failing `FIELD_NOT_PERSISTED` (derived/transient), `AMBIGUOUS_FIELD_BINDING`, `INVALID_SCHEMA_DEFINITION` (wrong owner), or `INCOMPATIBLE_FIELD_TYPE` (operand/range/sort) before `list()`. covariant/generic references resolve uniquely through the non-bridge method (multi-default ambiguity is unreachable from compilable Java for a concrete owner and stays covered at the normalizer seam by ticket 15's suites). Operands convert eagerly to persisted intermediate values (bound adapter encode, attached-OID references incl. nested containers, integral widening with range checks). Scan execution (`EngineQuery`, `QueryBinding`, `ThreeValuedLogic`, `PersistedComparators`) evaluates exact SQL 3VL over pinned snapshot rows (live overlay for writers), sorts with null placement and OID tie-breaking, and hydrates only the paginated page; the built-in tokenizer identity is `unicode`. One pre-existing hydration defect surfaced and was fixed: `FLOAT` decoding through a `Float`/`Double` ternary unboxed to `double`; `GraphHydration` now branches explicitly. Contract amendments in this change: `docs/api/public-api-contract.md` §5.1 (eager `QueryException` capture failures) and §8.3 (built-in tokenizer ID `unicode`); foundation signature addendum §9.11 (binding codes and operand conversion, snapshot/overlay semantics, the `FLOAT` fix, and deferred scope: index narrowing tickets 20–22, pagination depth ticket 19, stored-value predicate evaluation without pre-migration re-evaluation, and fields registered without a recoverable accessor identity not binding queries until re-registered with a direct method reference); `docs/delivery/implementation-handoff.md` ticket-18 paragraph. Gate: `./gradlew clean acceptance` (run after this comment was written, per the closing steps; count recorded below once the gate has run).

- 2026-12-14: `./gradlew clean acceptance` passes with 507 tests and 0 failures (87 suites). The first gate run failed only on this ticket's evidence-table shape (`TicketEvidenceAcceptanceTest`); the table was corrected to the required form and the gate rerun clean. `qualifiedAcceptance` remains bound to the ticket 11 revision pin and is not re-claimed here.

| Requirement | Evidence |
|---|---|
| Direct record/POJO/inherited/generic method references bind to exact ClassId/FieldId | `QueryConstructionAcceptanceTest`, `QueryScanAcceptanceTest` |
| Named-module callsite opening, reusable FieldRefs, classloader isolation, and snapshot-pinned binding generations pass | `NamedModuleHydrationAcceptanceTest`, `QueryScanAcceptanceTest`, `ModuleOpeningAcceptanceTest` |
| Complete SQL 3VL truth tables pass for comparisons | `QueryScanAcceptanceTest`, `QueryConstructionAcceptanceTest` |
| Full-text construction rejects null/empty/zero-token terms | `QueryConstructionAcceptanceTest`, `QueryScanAcceptanceTest` |
| Query construction captures the exact root, catalogs, and staged write-overlay changes | `QueryScanAcceptanceTest` |
| Persisted equality/range semantics per schema type (substrate for ticket 20) | `QueryScanAcceptanceTest` |
| Sort/pagination/page-only substrate (ticket 19 owns the depth) | `QueryScanAcceptanceTest`, ticket 19 |
| Hydration/evolution/migration regressions incl. the FLOAT decode fix | `HydrationAcceptanceTest`, `SchemaEvolutionAcceptanceTest`, `MigrationPathAcceptanceTest`, `OmissionFidelityAcceptanceTest`, `GraphSchemaAcceptanceTest`, `SwmrAcceptanceTest` |
| Full gate | `TicketEvidenceAcceptanceTest`, `./gradlew clean acceptance` |
