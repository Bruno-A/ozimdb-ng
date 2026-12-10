# 10c: The subprocess lease layer takes the Integrity Mode

**What to build:** The subprocess Directory Lease layer runs its contention, timeout, interruption, process-death, stale-lock, and reacquisition cases in the Integrity Mode under test, so the lease rows of the crash matrix carry the same evidence in `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN` that they already carry in `NONE` alone.

**Blocked by:** None (can start immediately).

**Governed by:** [Crash Test Matrix](../../ozimdb-mvp/issues/11-crash-test-matrix.md), [Database Creation and Close Failure Semantics](../../ozimdb-mvp/issues/24-creation-and-close-failure-semantics.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] The lease fixture takes the Integrity Mode under test and opens the database in that mode.
- [ ] The subprocess lease suite runs every case in all three Integrity Modes and asserts the same outcome in each.
- [ ] The crash-matrix coverage index records CR-02, LS-03, LS-04, LS-05, and CO-15 as three-mode evidence.

## Comments

- 2026-12-10: Split out of ticket 10 during the crash-matrix coverage sweep. The subprocess lease layer proved the Directory Lease exclusive across processes, but it ran in `NONE` alone, so the lease rows of the crash matrix carry single-mode evidence.
