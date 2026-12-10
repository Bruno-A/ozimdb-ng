# 10a: The storage seam takes the Integrity Mode

**What to build:** The mutation-log acceptance fixture runs its scan, corruption, transaction-binding, rotation, high-water, genesis-publication, and integrity scenarios in the Integrity Mode under test, so the storage-seam rows of the crash matrix carry the same evidence in `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN` that they already carry in `NONE` alone.

**Blocked by:** None (can start immediately).

**Governed by:** [Crash Test Matrix](../../ozimdb-mvp/issues/11-crash-test-matrix.md), [Integrity Format and Keys](../../ozimdb-mvp/issues/09-integrity-format-and-keys.md), [Storage Format Contract](../../ozimdb-mvp/issues/04-storage-format-contract.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] The mutation-log fixture takes the Integrity Mode under test and commits every fixture transaction with the extension that mode requires, keeping the chain head and the deterministic signing key of that mode.
- [ ] The scan, corruption, transaction-binding, rotation, high-water, genesis-publication, and integrity scenarios run in all three Integrity Modes, and their suites assert the same outcome in each.
- [ ] The crash-matrix coverage index records RT-01 to RT-08, TX-10, CR-04 to CR-07, CO-03, CO-06 to CO-09, CO-11, CO-14, and RC-07 as three-mode evidence.

## Comments

- 2026-12-10: Split out of ticket 10 during the crash-matrix coverage sweep. The coverage index named the mutation-log fixture as the seam that holds back twenty-one storage-seam rows, and the fixture already keeps a per-mode chain head and signing key, so the scenarios only have to take the mode instead of hard-coding `NONE`.
