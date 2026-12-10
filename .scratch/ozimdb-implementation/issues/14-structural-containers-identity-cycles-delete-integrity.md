# 14: Structural containers, managed identity, cycles, and delete integrity

**What to build:** Applications can persist rich graphs with arrays, collections, maps, Optional values, shared references, supported cycles, explicit updates, and safe non-cascading deletes.

**Blocked by:** 12 — Durable schema descriptors, bindings, and canonical value codec; 13 — Record/POJO hydration and API-mediated JPMS opening.

**Governed by:** [Graph Traversal and Container Semantics](../../ozimdb-mvp/issues/25-graph-traversal-container-semantics.md), [Record-Only Cycle Policy](../../ozimdb-mvp/issues/16-record-only-cycle-policy.md), [Schema Hydration Metadata](../../ozimdb-mvp/issues/26-schema-hydration-metadata.md).

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [ ] Arrays/lists preserve order, duplicates, and nulls; sets/maps hydrate canonically into `LinkedHashSet`/`LinkedHashMap`; null Optional and empty Optional remain distinct.
- [ ] Shared containers lose aliasing while shared managed objects preserve OID identity; equal-but-distinct objects receive distinct OIDs.
- [ ] Map keys/values, arrays, containers, and present Optional values participate in reference, cycle, and deletion validation.
- [ ] POJO-broken cycles round-trip; all-record and container-only cycles fail atomically with `UNSUPPORTED_GRAPH_CYCLE` and no committed OIDs.
- [ ] Update preserves root OID/ClassId, validates the complete replacement graph, and never cascade-deletes former children.
- [ ] Delete validates the final overlay, permits mutually deleted cycles, and fails when any live field/container/map/Optional reference remains.

## Comments

- 2026-12-10: Follow-up from the ticket 06 code review. The tracer's attachment identity map is private to one `WriteTransaction`, so an instance owned by an earlier committed transaction or another session is re-persisted under a new OID instead of failing `AMBIGUOUS_ATTACHMENT`, and ownership is not released on session close. This ticket must move ownership tracking to the engine/session scope and reject cross-transaction adoption. The tracer's `delete` is also intentionally validation-free because scalar POJOs have no outgoing references; this ticket owns the final-overlay referential validation and `REFERENTIAL_INTEGRITY_VIOLATION`.
