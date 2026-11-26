# 15: Omission, final-field, constructor, and adapter fidelity

**What to build:** Domain authors can intentionally omit state, use records safely, and receive fail-closed diagnostics for unsupported final fields, constructor transformations, or adapter mismatches.

**Blocked by:** 12 — Durable schema descriptors, bindings, and canonical value codec; 13 — Record/POJO hydration and API-mediated JPMS opening.

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [ ] Java `transient`, OZimDB `@Transient`, programmatic omission, static/synthetic exclusion, exact POJO Field/accessor binding, inheritance/override/bridge rules, and conflict diagnostics match the contract.
- [ ] Every current record component must be persisted; omission fails registration rather than inventing constructor defaults.
- [ ] Persisted final POJO fields fail with `FINAL_POJO_FIELD_UNSUPPORTED`; compatible mutable rebinding restores hydration without rewriting history.
- [ ] Constructor rejection and observable record normalization fail after whole-graph validation; constructors/adapters are never executed as registration probes.
- [ ] Adapter round trips canonically; hidden OID references, wrong declared types, missing adapters, and version mismatches fail correctly.
- [ ] Failures are atomic, structured, and return no partial Java graph.
