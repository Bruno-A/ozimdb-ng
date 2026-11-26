# 14: Structural containers, managed identity, cycles, and delete integrity

**What to build:** Applications can persist rich graphs with arrays, collections, maps, Optional values, shared references, supported cycles, explicit updates, and safe non-cascading deletes.

**Blocked by:** 12 — Durable schema descriptors, bindings, and canonical value codec; 13 — Record/POJO hydration and API-mediated JPMS opening.

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [ ] Arrays/lists preserve order, duplicates, and nulls; sets/maps hydrate canonically into `LinkedHashSet`/`LinkedHashMap`; null Optional and empty Optional remain distinct.
- [ ] Shared containers lose aliasing while shared managed objects preserve OID identity; equal-but-distinct objects receive distinct OIDs.
- [ ] Map keys/values, arrays, containers, and present Optional values participate in reference, cycle, and deletion validation.
- [ ] POJO-broken cycles round-trip; all-record and container-only cycles fail atomically with `UNSUPPORTED_GRAPH_CYCLE` and no committed OIDs.
- [ ] Update preserves root OID/ClassId, validates the complete replacement graph, and never cascade-deletes former children.
- [ ] Delete validates the final overlay, permits mutually deleted cycles, and fails when any live field/container/map/Optional reference remains.
