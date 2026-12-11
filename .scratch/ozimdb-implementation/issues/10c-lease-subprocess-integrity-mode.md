# 10c: The subprocess lease layer takes the Integrity Mode

**What to build:** The subprocess Directory Lease layer runs its contention, timeout, interruption, process-death, stale-lock, and reacquisition cases in the Integrity Mode under test, so the lease rows of the crash matrix carry the same evidence in `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN` that they already carry in `NONE` alone.

**Blocked by:** None (can start immediately).

**Governed by:** [Crash Test Matrix](../../ozimdb-mvp/issues/11-crash-test-matrix.md), [Database Creation and Close Failure Semantics](../../ozimdb-mvp/issues/24-creation-and-close-failure-semantics.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [x] The lease fixture takes the Integrity Mode under test and opens the database in that mode.
- [x] The subprocess lease suite runs every case in all three Integrity Modes and asserts the same outcome in each.
- [x] The crash-matrix coverage index records CR-02, LS-03, LS-04, LS-05, and CO-15 as three-mode evidence.

## Comments

- 2026-12-10: Split out of ticket 10 during the crash-matrix coverage sweep. The subprocess lease layer proved the Directory Lease exclusive across processes, but it ran in `NONE` alone, so the lease rows of the crash matrix carry single-mode evidence.

- 2026-12-11: The lease fixture now takes the Integrity Mode under test. `LeaseFixture` passes `mode=<name>` to every child command, and `LeaseMain` reads it from its options (defaulting to `NONE` for a bare `runFixture` call) and opens through one builder helper that applies the mode-correct `IntegrityConfig` to `hold`, `open`, and `interrupt` alike. In signed mode it signs with the shared fixed `FixtureSigningKey`, so a successor process verifies the genesis the holder signed instead of failing the signed reopen. The fixture prints the mode it opened in and the suite asserts it, so a plumbing slip back to the `NONE` default cannot pass as three-mode evidence.

- 2026-12-11: `LeaseSubprocessAcceptanceTest` runs every case in all three modes, each mode in its own database directory, and asserts the same outcome in each: a competing owner, a timed-out acquisition, and an interrupted acquisition all report `DATABASE_BUSY`; process death releases the lease and retains `LOCK`; an inconsistent `LOCK` never implies ownership; and a released lease is reacquired by the next process. LS-07's gap closes with the same change, since the subprocess layer no longer owes its mode.

- 2026-12-11: Follow-up in the same spirit as ticket 10b's `DatabaseCloseAcceptanceTest`: `DirectoryLeaseAcceptanceTest`, the same-JVM evidence named for CR-02 and LS-05, also takes the mode through `ApplicationFixtureModes` and the creation fixture, so neither lease suite holds those rows at single-mode evidence.

- 2026-12-11: The [crash-matrix coverage index](../../../docs/testing/crash-matrix-coverage.md) records CR-02, LS-03, LS-04, LS-05, and CO-15 as three-mode evidence. Its summary now reads eighty-five rows with three-mode evidence and two with `NONE`-only or no evidence; the remaining two are the environmental corruption rows, so ticket 10d closes the Durable Core sweep.

- 2026-12-11: `./gradlew clean acceptance` and `./gradlew qualifiedAcceptance` pass (370 acceptance tests).

- 2026-12-11: Evidence table. Every ticked requirement names the suite that proves it; the guardrail is `TicketEvidenceAcceptanceTest`.

| Requirement | Evidence |
| --- | --- |
| The lease fixture takes the Integrity Mode under test and opens the database in that mode. | `LeaseSubprocessAcceptanceTest`, `DirectoryLeaseAcceptanceTest` |
| The subprocess lease suite runs every case in all three Integrity Modes and asserts the same outcome in each. | `LeaseSubprocessAcceptanceTest` |
| The crash-matrix coverage index records CR-02, LS-03, LS-04, LS-05, and CO-15 as three-mode evidence. | `LeaseSubprocessAcceptanceTest`, `DirectoryLeaseAcceptanceTest`, ticket 10d |
