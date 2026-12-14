# 15: Omission, final-field, constructor, and adapter fidelity

**What to build:** Domain authors can intentionally omit state, use records safely, and receive fail-closed diagnostics for unsupported final fields, constructor transformations, or adapter mismatches.

**Blocked by:** 12 — Durable schema descriptors, bindings, and canonical value codec; 13 — Record/POJO hydration and API-mediated JPMS opening.

**Governed by:** [Transient Annotation and Record Omission](../../ozimdb-mvp/issues/27-transient-annotation-record-omission.md), [Final POJO Field Policy](../../ozimdb-mvp/issues/17-final-pojo-field-policy.md), [Constructor Invariant Policy](../../ozimdb-mvp/issues/18-constructor-invariant-policy.md), [Schema Value Binary Codec and Adapter Metadata](../../ozimdb-mvp/issues/30-schema-value-binary-codec-and-adapter-metadata.md).

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [x] Java `transient`, OZimDB `@Transient`, programmatic omission, static/synthetic exclusion, exact POJO Field/accessor binding, inheritance/override/bridge rules, and conflict diagnostics match the contract.
- [x] Every current record component must be persisted; omission fails registration rather than inventing constructor defaults.
- [x] Persisted final POJO fields fail with `FINAL_POJO_FIELD_UNSUPPORTED`; compatible mutable rebinding restores hydration without rewriting history.
- [x] Constructor rejection and observable record normalization fail after whole-graph validation; constructors/adapters are never executed as registration probes.
- [x] Adapter round trips canonically; hidden OID references, wrong declared types, missing adapters, and version mismatches fail correctly.
- [x] Failures are atomic, structured, and return no partial Java graph.

## Comments

- 2026-12-14: Implemented omission resolution, accessor identity, all-offenders final-field rejection, and whole-graph constructor fidelity. Accessor identity is captured API-side from serializable lambdas (`AccessorCapture` through `ApiInternals.captureAccessor`: synthetic-hidden classes only, reflected `writeReplace` only, direct virtual/interface method references with zero captures) and normalized schema-side (`AccessorNormalizer` in the already-exported `org.ozim.db.internal.schema.accessor`): accessor-only record selections and `transientField` declarations match components by normalized identity, `@Transient(METHOD)` is evaluated on the exact resolved accessor (best-effort for `Field`-aware declarations, preserving ticket 13's no-deep-opening public-record hydration), adapters match by resolved method, and plain lambdas fail `UNSUPPORTED_FIELD_ACCESSOR` where matching is required. `OmissionResolver` evaluates static/synthetic/Java-`transient`/field- and accessor-level `@Transient`/programmatic markers per exact concrete binding before descriptor building, collecting every conflict into one atomic `INVALID_SCHEMA_DEFINITION` (incompatible field/accessor pairings fail `INCOMPATIBLE_FIELD_TYPE`), requires every record component persisted naming each omitted component with index and reason, and collects persisted final POJO fields into one `FINAL_POJO_FIELD_UNSUPPORTED` failure with the structured `finalFields` context; omitted getters/adapters are never invoked and omitted containers are never traversed. Hydration of graphs containing a freshly constructed record is verified whole-graph by `GraphReencoder` after population: re-encoding through the registered accessors and comparing canonical IR bytes by OID detects component transformation, off-graph reference substitution, and child-POJO mutation as `CONSTRUCTOR_NORMALIZATION_UNSUPPORTED`, while the decode-time adapter round-trip baseline keeps `ADAPTER_ROUNDTRIP_MISMATCH` attribution and runs before any constructor; cached instances are skipped and POJO-only graphs are not re-encoded. Contract amendments land in the same change: `public-api-contract.md` §6.1/§6.7/§6.8, foundation addendum §9.8 (with §9.5/§9.6 deferral sentences updated), the delivery handoff paragraph, and `GraphHydration`/`SchemaRuntime` javadocs; the ticket-13 `HydrationAcceptanceTest` expectation for accessor-only records flips to success. No public member, module descriptor, or durable byte changed. The closing gate command is `./gradlew clean acceptance`.

- 2026-12-14: `./gradlew clean acceptance` passes with 472 tests and `./gradlew checkApiCompatibility` reports no additions (part of the acceptance gate; no public member changed). Deviation from the closing checklist: `./gradlew qualifiedAcceptance` fails on the revision pin alone — the 369 qualified trials are recorded at `5695b68` and any later revision is unevidenced by design; rerunning the rig is a separate operator run (ticket 29), so Durable Core qualification is not re-claimed at this revision.

- 2026-12-14: Evidence table. Every ticked requirement names its proving suite(s).

| Requirement | Evidence |
| --- | --- |
| Java `transient`, OZimDB `@Transient`, programmatic omission, static/synthetic exclusion, exact POJO Field/accessor binding, inheritance/override/bridge rules, and conflict diagnostics match the contract. | `OmissionFidelityAcceptanceTest` |
| Every current record component must be persisted; omission fails registration rather than inventing constructor defaults. | `OmissionFidelityAcceptanceTest`, `HydrationAcceptanceTest` |
| Persisted final POJO fields fail with `FINAL_POJO_FIELD_UNSUPPORTED`; compatible mutable rebinding restores hydration without rewriting history. | `OmissionFidelityAcceptanceTest` |
| Constructor rejection and observable record normalization fail after whole-graph validation; constructors/adapters are never executed as registration probes. | `OmissionFidelityAcceptanceTest`, `HydrationAcceptanceTest` |
| Adapter round trips canonically; hidden OID references, wrong declared types, missing adapters, and version mismatches fail correctly. | `OmissionFidelityAcceptanceTest`, `GraphSchemaAcceptanceTest` |
| Failures are atomic, structured, and return no partial Java graph. | `OmissionFidelityAcceptanceTest` |
