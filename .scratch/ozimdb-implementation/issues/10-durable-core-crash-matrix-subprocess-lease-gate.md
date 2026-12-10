# 10: Durable Core deterministic crash matrix and subprocess lease gate

**What to build:** A release maintainer can prove deterministic crash safety and lease correctness across every required transaction, segment, checkpoint, reader, and integrity-mode dimension.

**Blocked by:** 04 — Version-1 mutation log transactions, segments, and integrity extensions; 05 — Safe database creation, genesis, directory lease, and basic close; 06 — Scalar graph tracer: register, persist, get, commit, reopen; 07 — SWMR snapshots, serialized writers, and write overlay; 08 — Non-genesis checkpoint capture, publication policy, and signed anchors; 09 — Recovery, crash-tail repair, poison, and close failure semantics.

**Governed by:** [Crash Test Matrix](../../ozimdb-mvp/issues/11-crash-test-matrix.md), [Unknown Outcome and Recovery Protocol](../../ozimdb-mvp/issues/22-unknown-outcome-recovery-protocol.md), [Database Creation and Close Failure Semantics](../../ozimdb-mvp/issues/24-creation-and-close-failure-semantics.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Every applicable crash-matrix row executes in all three Integrity Modes with no skipped or sampled required cells.
- [x] Each case records durable-operation ordering, visible/durable images, caller outcome, poison state, recovered prefix, high-waters, and artifact inventory.
- [x] Simple/spanning tails, partial BEGIN/COMMIT/ABORT, empty reservations, repeated repair crashes, checkpoints, close, and unknown-outcome cases pass.
- [x] Subprocess tests cover contention, timeout, interruption, same-JVM overlap, process death, stale `LOCK`, and reacquisition.
- [x] Benchmark Smoke exercises the transaction, recovery, checkpoint, storage, and graph-write families the Durable Core gate requires; the Foundation skeleton benchmark alone is not enough.
- [x] Clean acceptance reruns Foundation and Durable Core benchmark Smoke without performance assertions.

## Comments

- 2026-12-10: The recorded prerequisite is done. `FaultPlan` now carries an occurrence selector and an artifact selector: `fromOccurrence(event, n)` injects from the nth occurrence of that boundary onwards, `onArtifact(event, fragment, n)` limits the injection to the artifacts whose path text contains the fragment, and `withPartialLengthMinusOne()` declares the `length - 1` partial byte count the crash matrix requires next to the zero-byte count. The occurrence is counted per artifact, so the second force of the first segment is a different boundary from the second force of the manifest, and one plan can now reach the genesis publication, the first non-genesis checkpoint, and the terminal force of one transaction. `FaultDriverContractAcceptanceTest` proves the new selectors and the amended partial semantics.

- 2026-12-10: The partial injection now fails the caller. A partial write or truncation stops at the declared byte count and then reports an ambiguous failure, because a caller that observed a partial artifact never observed a completed operation. The mutation log needs that distinction: without it the log advances its write offset past bytes that were never written and the resulting file is neither a crash tail nor a repairable boundary. The amendment is visible in the creation path: a partial write at the capability probe now fails the probe with `IO_ERROR` instead of being detected later as `PUBLICATION_FAILED`. Both outcomes fail closed, `CreationFaultAcceptanceTest` records the change, and the public API contract now states which code the probe reports.

- 2026-12-10: The subprocess lease layer found a real defect in the Directory Lease. A POSIX advisory lock is dropped when the process closes any other descriptor of the same file, so the durable-storage seam opened and closed a second descriptor on `LOCK` for the lease metadata write, truncation, and force, which silently released the lease while the database still believed it owned the directory. A second process could then open the same database at the same time. The lock artifact is now touched only through the lease's one dedicated channel, exactly as the Java 17 durability decision requires, and `LeaseAwareStorage` routes the write, truncation, and force of the lock artifact to it. The fault driver still observes those boundaries, so the `LOCK` metadata initialization stays injectable.

- 2026-12-10: `CrashMatrixAcceptanceTest` runs the Durable Core rows of the crash matrix through the real engine in all three Integrity Modes and keeps the evidence record the matrix requires: the durable-operation ordering, the visible state and the durable images of the injected boundary, the caller outcome, the poison state, the recovered committed prefix, the transaction and OID high-waters, the artifact inventory, and the durable mutation-log structure of the case. Seventeen cases over sixteen rows run in `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN`, and the coverage ledger in `build/evidence/crash-matrix-ledger.json` records every executed cell. The build verifies the ledger independently and fails when a case did not run in every mode, and the ledger is byte-for-byte reproducible.

- 2026-12-10: The TL-08 case proves that a repair is repeatable. A crash leaves a short crash tail, the next open fails inside the repair itself, and the open after that repeats the repair and completes it, so a failed repair never accepts a later commit and never skips the corruption.

- 2026-12-10: The storage-seam rows of the crash matrix now run in all three Integrity Modes as well. The mutation-log fixture takes the mode under test, keeps the chain head and the deterministic signing key of that mode, and commits every fixture transaction with the extension its mode requires, so the tail classification, the eligible repair, the fatal corruption classes, and the recovered allocator high-waters are proven in each mode rather than in `NONE` alone. The creation faults of CR-01 to CR-03 run in all three modes too, and the subprocess lease layer covers LS-03, LS-04, LS-05, and LS-07 with real child JVMs.

- 2026-12-10: The first requirement stays open. The crash matrix lists 87 rows, and the three-mode evidence covers the transaction, tail, creation-probe, checkpoint-publication, lease, and unknown-outcome families of it. The remaining rows still have evidence, but only in `NONE` mode: the genesis publication rows CR-04 to CR-09, the ordering and binding rows TX-01 and TX-10, the rotation rows RT-01 to RT-08, the scan corruption classes CO-01 to CO-20, the remaining checkpoint rows CP-01 and CP-03 to CP-12, the close rows LS-08 to LS-10, and the reconciliation rows RC-01 to RC-08. They stay with the suites that already prove them, and each of them still needs its mode parameter.

- 2026-12-10: The remaining three-mode coverage is split into four slices, so the sweep is worked as tracer bullets rather than one long pass. `10a` takes the mode in the mutation-log fixture, which unblocks the twenty-one storage-seam rows; `10b` takes the mode in the class-path application fixtures and their suites, which unblocks the twenty engine-level rows; `10c` takes the mode in the subprocess lease layer, which unblocks the five lease rows; and `10d` adds the two missing corruption fixtures, where a read or provider failure must be reported as an environmental failure rather than fabricated corruption. `10d` is blocked by `10a` because it adds its scenarios to the same fixture. [The crash-matrix coverage index](../../../docs/testing/crash-matrix-coverage.md) names the suite and the gap for every row, and the index is what each slice updates when it lands.- 2026-12-10: The rotation rows need the storage module rather than the engine, because the engine's segment size is a product default and only the storage module configures a narrow segment. The qualified Linux real-storage evidence stays with ticket 11.

- 2026-12-10: `./gradlew clean acceptance` and `./gradlew qualifiedAcceptance` pass.

- 2026-12-10: Evidence table. Every ticked requirement names the suite that proves it; the guardrail is `TicketEvidenceAcceptanceTest`.

| Requirement | Evidence |
| --- | --- |
| Each case records durable-operation ordering, visible/durable images, caller outcome, poison state, recovered prefix, high-waters, and artifact inventory. | `CrashMatrixAcceptanceTest` |
| Simple/spanning tails, partial BEGIN/COMMIT/ABORT, empty reservations, repeated repair crashes, checkpoints, close, and unknown-outcome cases pass. | `CrashMatrixAcceptanceTest`, `CrashTailRepairAcceptanceTest` |
| Subprocess tests cover contention, timeout, interruption, same-JVM overlap, process death, stale `LOCK`, and reacquisition. | `LeaseSubprocessAcceptanceTest`, `DirectoryLeaseAcceptanceTest` |
| Benchmark Smoke exercises the transaction, recovery, checkpoint, storage, and graph-write families the Durable Core gate requires; the Foundation skeleton benchmark alone is not enough. | `BenchmarkFamilyAcceptanceTest` |
| Clean acceptance reruns Foundation and Durable Core benchmark Smoke without performance assertions. | `BenchmarkFamilyAcceptanceTest`, `BuildSkeletonAcceptanceTest` |
