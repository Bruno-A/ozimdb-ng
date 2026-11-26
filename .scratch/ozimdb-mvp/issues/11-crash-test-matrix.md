# Crash Test Matrix

Type: task
Status: resolved
Blocked by: 01, 04

## Question

What exhaustive failure matrix should cover writes, truncation, fsync, rename, directory sync, segment sealing, checkpoint publication, and lock release, including the expected committed prefix, corruption behavior, and recovery assertions for each failure point?

## Answer

Completed on 2026-11-25.

The exhaustive test-design artifact is [OZimDB Crash and Fault Test Matrix](../../../docs/testing/crash-test-matrix.md).

It defines:

- Contractual operation sequences for creation, commit, segment rotation, simple and spanning aborts, checkpoint publication, close, recovery, and Unknown Publication Outcome reconciliation.
- BEFORE, AFTER, PARTIAL, and process-CRASH injection at every durable-storage boundary, with visible and simulated durable filesystem states kept separate.
- The applicable cross-product of Integrity Mode, transaction shape, checkpoint state, segment state, reader state, and lease state.
- Corruption and torn-tail cases, including the strict fatal treatment of full-length bad-CRC records.
- Required committed-prefix, Current State, transaction/OID high-water, index rebuild, Read Snapshot, Directory Lease, integrity, and poison/reconciliation assertions.
- Evidence records and the separation between deterministic fault injection, subprocess lease tests, and qualified real-storage power-loss testing.

The artifact does not guess policy where the resolved contracts are silent or contradictory. [Aborted Transaction ID Durability](21-aborted-transaction-id-durability.md) now supplies forced BEGIN reservations and exactly one durable COMMIT/ABORT terminal. Remaining policy-pending cells link to:

- [Unknown Outcome and Recovery Protocol](22-unknown-outcome-recovery-protocol.md): ambiguous BEGIN/write/truncate/rotation behavior, reads during poison, lease and repair transitions, and retry/idempotency.
- [Checkpoint Publication Concurrency and Retry](23-checkpoint-concurrency-and-retry.md): checkpoint/commit overlap, snapshot boundaries, concurrent requests, pinned readers, and immutable-name retries.
- [Database Creation and Close Failure Semantics](24-creation-and-close-failure-semantics.md): partial genesis recovery and close completion after ambiguous lease release.

Windows strict directory durability is excluded by [Windows Directory Durability Posture](15-windows-directory-durability.md); Windows storage-open tests assert fail-fast behavior and no filesystem side effects, while read-only offline audit remains allowed. No implementation or executable crash suite exists yet; this task resolves the test-design work and unblocks those policy decisions.
