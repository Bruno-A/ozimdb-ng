# 10: Durable Core deterministic crash matrix and subprocess lease gate

**What to build:** A release maintainer can prove deterministic crash safety and lease correctness across every required transaction, segment, checkpoint, reader, and integrity-mode dimension.

**Blocked by:** 04 — Version-1 mutation log transactions, segments, and integrity extensions; 05 — Safe database creation, genesis, directory lease, and basic close; 06 — Scalar graph tracer: register, persist, get, commit, reopen; 07 — SWMR snapshots, serialized writers, and write overlay; 08 — Non-genesis checkpoint capture, publication policy, and signed anchors; 09 — Recovery, crash-tail repair, poison, and close failure semantics.

**Governed by:** [Crash Test Matrix](../../ozimdb-mvp/issues/11-crash-test-matrix.md), [Unknown Outcome and Recovery Protocol](../../ozimdb-mvp/issues/22-unknown-outcome-recovery-protocol.md), [Database Creation and Close Failure Semantics](../../ozimdb-mvp/issues/24-creation-and-close-failure-semantics.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Every applicable crash-matrix row executes in all three Integrity Modes with no skipped or sampled required cells.
- [ ] Each case records durable-operation ordering, visible/durable images, caller outcome, poison state, recovered prefix, high-waters, and artifact inventory.
- [ ] Simple/spanning tails, partial BEGIN/COMMIT/ABORT, empty reservations, repeated repair crashes, checkpoints, close, and unknown-outcome cases pass.
- [ ] Subprocess tests cover contention, timeout, interruption, same-JVM overlap, process death, stale `LOCK`, and reacquisition.
- [ ] Benchmark Smoke exercises the transaction, recovery, checkpoint, storage, and graph-write families the Durable Core gate requires; the Foundation skeleton benchmark alone is not enough.
- [ ] Clean acceptance reruns Foundation and Durable Core benchmark Smoke without performance assertions.

## Comments

- 2026-12-07: Benchmark-family bullet added during the Durable Core re-plan. The milestone gate requires Smoke coverage of the transaction, recovery, checkpoint, storage, and available graph-write families, and only the Foundation skeleton benchmark exists today.

- 2026-12-07: Prerequisite recorded during the ticket-05 retro. `FaultPlan` injects at every occurrence of a boundary, and the creation capability probe is the first seam operation, so an engine-level plan cannot reach a later genesis-publication boundary. Ticket 05 therefore evidences CR-04 to CR-07 in `GenesisPublicationFaultAcceptanceTest` by driving the production publication classes directly. Before the crash matrix can inject at later boundaries through the real engine, add an occurrence selector to `FaultPlan` (for example `skipOccurrences` or `fromOccurrence`) with its contract-test update.
