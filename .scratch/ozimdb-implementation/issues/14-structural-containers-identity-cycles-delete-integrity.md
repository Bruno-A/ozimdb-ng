# 14: Structural containers, managed identity, cycles, and delete integrity

**What to build:** Applications can persist rich graphs with arrays, collections, maps, Optional values, shared references, supported cycles, explicit updates, and safe non-cascading deletes.

**Blocked by:** 12 — Durable schema descriptors, bindings, and canonical value codec; 13 — Record/POJO hydration and API-mediated JPMS opening.

**Governed by:** [Graph Traversal and Container Semantics](../../ozimdb-mvp/issues/25-graph-traversal-container-semantics.md), [Record-Only Cycle Policy](../../ozimdb-mvp/issues/16-record-only-cycle-policy.md), [Schema Hydration Metadata](../../ozimdb-mvp/issues/26-schema-hydration-metadata.md).

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [x] Arrays/lists preserve order, duplicates, and nulls; sets/maps hydrate canonically into `LinkedHashSet`/`LinkedHashMap`; null Optional and empty Optional remain distinct.
- [x] Shared containers lose aliasing while shared managed objects preserve OID identity; equal-but-distinct objects receive distinct OIDs.
- [x] Map keys/values, arrays, containers, and present Optional values participate in reference, cycle, and deletion validation.
- [x] POJO-broken cycles round-trip; all-record and container-only cycles fail atomically with `UNSUPPORTED_GRAPH_CYCLE` and no committed OIDs.
- [x] Update preserves root OID/ClassId, validates the complete replacement graph, and never cascade-deletes former children.
- [x] Delete validates the final overlay, permits mutually deleted cycles, and fails when any live field/container/map/Optional reference remains.

## Comments

- 2026-12-10: Follow-up from the ticket 06 code review. The tracer's attachment identity map is private to one `WriteTransaction`, so an instance owned by an earlier committed transaction or another session is re-persisted under a new OID instead of failing `AMBIGUOUS_ATTACHMENT`, and ownership is not released on session close. This ticket must move ownership tracking to the engine/session scope and reject cross-transaction adoption. The tracer's `delete` is also intentionally validation-free because scalar POJOs have no outgoing references; this ticket owns the final-overlay referential validation and `REFERENTIAL_INTEGRITY_VIOLATION`.

- 2026-12-14: Implemented structural containers, session-scoped managed identity, cycle validation, and final-overlay delete integrity. Capture (`GraphCapture`, with `ContainerCapture`/`LeafCapture` extracted to respect the 700-line ceiling) tracks active containers by reference identity, validates array component types even for zero-length arrays, verifies sets/maps against `LinkedHashSet`/`LinkedHashMap` semantics and canonical encoded-byte uniqueness (`UNSUPPORTED_CONTAINER_VALUE`), and cycle-validates the complete reachable graph including already-attached objects (`GraphCycleValidator`, removing supported POJOs must leave an acyclic graph) before anything is staged. Hydration preflights the stored graph (`StoredGraphValidator`: exact descriptor fields, intermediate value types, durable `ReferenceType` targets, and the cycle policy under the current bindings) before any constructor runs, fills POJO shells in reverse discovery order so containers observe populated equality state, fails atomically when current equality collapses a stored set/map, and returns every reachable instance (`HydratedGraph`) so read and write transactions preserve one instance per OID across separate loads. Attachment ownership moves to the engine (`AttachmentRegistry`, session-scoped, released on session close, pruned on committed delete): cross-transaction and cross-session adoption — root or reachable — fails `AMBIGUOUS_ATTACHMENT`, same-transaction reuse and explicit `update(OID, instance)` recapture are preserved, and rolled-back captures publish no ownership. Update preserves root OID/ClassId (`TYPE_MISMATCH` is now a repairable `TransactionException`), validates cycles through already-attached children, and never cascade-deletes; `FIELD_ACCESS_FAILED`/`UNSUPPORTED_CONTAINER_VALUE`/`UNSUPPORTED_GRAPH_CYCLE` are rollback-only with the original failure retained as the cause of later `TRANSACTION_POISONED`. `delete` stages and commit validates the whole final overlay (`ReferentialIntegrity`) before appending any durable record: a live field/array/list/set/map-key/map-value/present-Optional reference fails with `REFERENTIAL_INTEGRITY_VIOLATION` without aborting, leaving the transaction active for repair, while mutually deleted cycles commit as a unit in either operation order. Contract amendments land in the same change: `public-api-contract.md` §3.4 (commit-time referential validation and repair, session-scoped attachment), foundation addendum §9.7, the delivery handoff paragraph, and `WriteTransaction`/`ReadTransaction`/`Session` javadocs. No durable byte, public signature, or module descriptor changed. Deferred by design: omission/final-field/constructor fidelity (ticket 15) and read-time cycle proof through a capability rebind (no persist path can store an unsupported cycle anymore).

- 2026-12-14: Evidence table. Every ticked requirement names its proving suite(s).

| Requirement | Evidence |
| --- | --- |
| Arrays/lists preserve order, duplicates, and nulls; sets/maps hydrate canonically into `LinkedHashSet`/`LinkedHashMap`; null Optional and empty Optional remain distinct. | `GraphIntegrityAcceptanceTest`, `GraphSchemaAcceptanceTest` |
| Shared containers lose aliasing while shared managed objects preserve OID identity; equal-but-distinct objects receive distinct OIDs. | `GraphIntegrityAcceptanceTest`, `HydrationAcceptanceTest` |
| Map keys/values, arrays, containers, and present Optional values participate in reference, cycle, and deletion validation. | `GraphIntegrityAcceptanceTest` |
| POJO-broken cycles round-trip; all-record and container-only cycles fail atomically with `UNSUPPORTED_GRAPH_CYCLE` and no committed OIDs. | `GraphIntegrityAcceptanceTest`, `HydrationAcceptanceTest` |
| Update preserves root OID/ClassId, validates the complete replacement graph, and never cascade-deletes former children. | `GraphIntegrityAcceptanceTest` |
| Delete validates the final overlay, permits mutually deleted cycles, and fails when any live field/container/map/Optional reference remains. | `GraphIntegrityAcceptanceTest` |
| Ownership tracking moves to engine/session scope; cross-transaction adoption fails `AMBIGUOUS_ATTACHMENT` and session close releases ownership. | `GraphIntegrityAcceptanceTest` |

- 2026-12-14: `./gradlew clean acceptance` passes with 463 tests and `./gradlew checkApiCompatibility` reports no additions (part of the acceptance gate; no public member changed). Deviation from the closing checklist: `./gradlew qualifiedAcceptance` fails on the revision pin alone — the 369 qualified trials are recorded at `5695b68` and any later revision is unevidenced by design; rerunning the rig is a separate operator run (ticket 29), so Durable Core qualification is not re-claimed at this revision.
