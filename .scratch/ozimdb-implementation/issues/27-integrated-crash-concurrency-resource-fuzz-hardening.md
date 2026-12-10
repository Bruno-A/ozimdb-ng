# 27: Integrated crash, concurrency, resource, and fuzz hardening

**What to build:** The complete integrated database survives the full deterministic crash matrix and hostile/resource/concurrency workloads without partial publication or silent repair.

**Blocked by:** 26 — CLI, Windows offline posture, and History/Audit gate.

**Governed by:** [Crash Test Matrix](../../ozimdb-mvp/issues/11-crash-test-matrix.md), [Unknown Outcome and Recovery Protocol](../../ozimdb-mvp/issues/22-unknown-outcome-recovery-protocol.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Hardening

- [ ] Full integrated crash matrix passes from a clean build in every required Integrity Mode and transaction/segment/checkpoint/reader/lease dimension.
- [ ] Subprocess lease, concurrency, schema, query/index, offline, crypto, and CLI suites execute without skips or expected failures.
- [ ] Resource-limit, overflow, hostile-length/count, nesting, allocation, malformed-codec, and deterministic fuzz suites pass.
- [ ] No failure publishes partial Current State, catalog, index generation, export, restore, or Java result graph.
- [ ] Machine-readable results, crash coverage ledger, correctness digests, and environment manifests are retained.
