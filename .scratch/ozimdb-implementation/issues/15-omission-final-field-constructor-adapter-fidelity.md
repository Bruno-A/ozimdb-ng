# 15: Omission, final-field, constructor, and adapter fidelity

**What to build:** Domain authors can intentionally omit state, use records safely, and receive fail-closed diagnostics for unsupported final fields, constructor transformations, or adapter mismatches.

**Blocked by:** 12 — Durable schema descriptors, bindings, and canonical value codec; 13 — Record/POJO hydration and API-mediated JPMS opening.

**Governed by:** [Transient Annotation and Record Omission](../../ozimdb-mvp/issues/27-transient-annotation-record-omission.md), [Final POJO Field Policy](../../ozimdb-mvp/issues/17-final-pojo-field-policy.md), [Constructor Invariant Policy](../../ozimdb-mvp/issues/18-constructor-invariant-policy.md), [Schema Value Binary Codec and Adapter Metadata](../../ozimdb-mvp/issues/30-schema-value-binary-codec-and-adapter-metadata.md).

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [ ] Java `transient`, OZimDB `@Transient`, programmatic omission, static/synthetic exclusion, exact POJO Field/accessor binding, inheritance/override/bridge rules, and conflict diagnostics match the contract.
- [ ] Every current record component must be persisted; omission fails registration rather than inventing constructor defaults.
- [ ] Persisted final POJO fields fail with `FINAL_POJO_FIELD_UNSUPPORTED`; compatible mutable rebinding restores hydration without rewriting history.
- [ ] Constructor rejection and observable record normalization fail after whole-graph validation; constructors/adapters are never executed as registration probes.
- [ ] Adapter round trips canonically; hidden OID references, wrong declared types, missing adapters, and version mismatches fail correctly.
- [ ] Failures are atomic, structured, and return no partial Java graph.
