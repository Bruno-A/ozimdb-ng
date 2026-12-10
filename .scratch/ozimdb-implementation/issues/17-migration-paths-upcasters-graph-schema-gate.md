# 17: Migration paths, Upcasters, and Graph/Schema gate

**What to build:** Migration authors can compose deterministic class-independent Upcasters across multiple schema versions, and the release maintainer can accept the Graph/Schema milestone.

**Blocked by:** 14 — Structural containers, managed identity, cycles, and delete integrity; 15 — Omission, final-field, constructor, and adapter fidelity; 16 — Compatible schema evolution, renames, and enum changes.

**Governed by:** [Schema Compatibility Matrix](../../ozimdb-mvp/issues/05-schema-compatibility-matrix.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md), [Benchmark Workloads](../../ozimdb-mvp/issues/13-benchmark-workloads.md).

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [ ] Ordered direct and multi-step Migration Paths validate adjacent versions, stable Upcaster IDs, exact output schemas, purity, and atomic publication.
- [ ] Missing classes, Upcasters, adapters, or module openings fail affected Java use without blocking raw reconstruction or export.
- [ ] Post-Upcaster whole-graph validation reruns reference, cycle, final-field, constructor, and adapter checks before Java construction.
- [ ] CRUD, schema-evolution, and supported-cycle examples pass; benchmark Smoke covers graph persistence/hydration and schema registration/evolution.
- [ ] Clean acceptance reruns Foundation and Durable Core, including aborted schema transactions, and retains the complete Graph/Schema evidence bundle.
