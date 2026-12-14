# 16: Compatible schema evolution, renames, and enum changes

**What to build:** Existing databases tolerate compatible model changes lazily while preserving historical schemas and requiring explicit migration for unsafe changes.

**Blocked by:** 12 — Durable schema descriptors, bindings, and canonical value codec; 13 — Record/POJO hydration and API-mediated JPMS opening; 14 — Structural containers, managed identity, cycles, and delete integrity; 15 — Omission, final-field, constructor, and adapter fidelity.

**Governed by:** [Schema Compatibility Matrix](../../ozimdb-mvp/issues/05-schema-compatibility-matrix.md), [Index Evolution Under Field Removal or Rename](../../ozimdb-mvp/issues/28-index-evolution-field-removal-rename.md).

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [x] Added fields receive Java defaults, removed fields are ignored on current reads but retained historically, and `int` to `long` widening is transparent.
- [x] Explicit class/field renames retain stable IDs and update current bindings without rewriting historical descriptors.
- [x] Enum additions are compatible; enum renames/removals require migration and preserve historical raw names.
- [x] Reference-target, hierarchy, adapter identity/version, collection-kind, and other unsafe changes fail with `MIGRATION_REQUIRED` unless an explicit path is supplied.
- [x] Reads use snapshot-pinned schema versions; evolved objects move to the latest schema only on their next explicit write.

## Comments

- 2026-12-14: Landed compatible evolution, renames, and the migration gate. `SchemaEvolution` (schema runtime) classifies descriptor pairs by Field ID (add/remove/reorder, top-level `int`→`long`, enum supersets automatic; crossed Field ID swaps migration-required, not renames); `SchemaRuntime` gained explicit registration outcomes — new-version publication for automatic changes, binding-only publication for pure class/package renames, runtime-only rebind for pure field renames — and `MIGRATION_REQUIRED` for migration-required changes without a covering supplied `MigrationPath`. Field allocation (`SchemaPlans`) reproduces the current Field ID for a field that keeps its name and allocates fresh above every retained ID otherwise, so Field IDs are never reused and renames without explicit IDs are never inferred. Publication is net-final per transaction (`CatalogStaging`): one net version per Class ID, revert-to-base publishes nothing, supplied paths publish durably in the same `SCHEMA_DEFINE` with duplicate retained identities rejected. Hydration evolves stored objects lazily by Field ID to the snapshot-pinned current version (stored-shape validation, surviving-field references, evolved-graph cycle/fidelity checks, Java defaults for added fields including record components); migration-required differences fail with `MIGRATION_REQUIRED`, or `UPCASTER_MISSING` when a path is retained without a bound executor — execution itself remains ticket 17. Startup re-registration binds renamed classes by explicit Class ID under classification (drift including swaps still fails `SCHEMA_VERSION_CONFLICT`) and recovers Class IDs from the durable binding name. Contract amendments in the same change: foundation addendum §9.9, public API contract §6.1 evolution paragraph, `SchemaRegistry` javadoc (`MIGRATION_REQUIRED`), and the handoff ticket-16 paragraph. One same-transaction boundary is recorded in §9.9: a class first registered in a transaction must be committed before a structural evolution in the same transaction. Targeted evidence before the gate: `./gradlew acceptanceTest` targeting `SchemaEvolutionAcceptanceTest`, `GraphSchemaAcceptanceTest`, `HydrationAcceptanceTest`, `GraphIntegrityAcceptanceTest`, `NamedModuleHydrationAcceptanceTest`, and `ModuleOpeningAcceptanceTest`. The gate for this ticket is `./gradlew clean acceptance`.
- 2026-12-14: `./gradlew qualifiedAcceptance` is bound to the ticket 11 revision (`5695b68`); at this revision it fails on that pin alone, by design. Recorded as a deviation rather than re-claimed qualification; rerunning the rig is a separate operator run (ticket 29).
- 2026-12-14: `./gradlew clean acceptance` passes: 481 tests, 0 failures, 0 errors. The gate caught and this change fixes three items: `ApiInternals` breaching the 700-line ceiling (schema-definition accessors extracted to the package-private `SchemaDefinitionAccess` behind `ApiInternals` delegates), ticket 15's adapter-version expectation updated to `MIGRATION_REQUIRED`, and the tracer's drift case updated to a Field ID swap failing `MIGRATION_REQUIRED` (field removal is now a compatible evolution). The two-axis code review then found and this change also fixes: hierarchy field moves now classified migration-required even when the flattened child descriptor is unchanged, retained-path validation moved before any staging in a registration batch (no partial multi-class publication), within-declaration duplicate paths rejected, stepwise retained path chains recognised at hydration, and `get` javadoc naming the new migration failures.

| Requirement | Evidence |
| --- | --- |
| Added fields receive Java defaults | `SchemaEvolutionAcceptanceTest`, `HydrationAcceptanceTest` |
| Explicit class/field renames retain stable IDs | `SchemaEvolutionAcceptanceTest` |
| Enum additions are compatible | `SchemaEvolutionAcceptanceTest` |
| other unsafe changes fail with `MIGRATION_REQUIRED` unless an explicit path is supplied | `SchemaEvolutionAcceptanceTest`, `HydrationAcceptanceTest` |
| Reads use snapshot-pinned schema versions | `SchemaEvolutionAcceptanceTest`, `GraphSchemaAcceptanceTest`, `NamedModuleHydrationAcceptanceTest` |
