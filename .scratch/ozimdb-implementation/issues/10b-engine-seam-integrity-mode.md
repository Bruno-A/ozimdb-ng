# 10b: The engine seam takes the Integrity Mode

**What to build:** The class-path application fixtures and their suites run the creation, partial-genesis, SWMR, recovery, poison, checkpoint, and codec scenarios in the Integrity Mode under test, so the engine-level rows of the crash matrix carry the same evidence in `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN` that they already carry in `NONE` alone.

**Blocked by:** None (can start immediately).

**Governed by:** [Crash Test Matrix](../../ozimdb-mvp/issues/11-crash-test-matrix.md), [Unknown Outcome and Recovery Protocol](../../ozimdb-mvp/issues/22-unknown-outcome-recovery-protocol.md), [Database Creation and Close Failure Semantics](../../ozimdb-mvp/issues/24-creation-and-close-failure-semantics.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] The SWMR fixture takes the Integrity Mode under test, and every class-path application fixture that already offers the option runs its scenarios in all three modes.
- [ ] The creation, partial-genesis, SWMR, recovery, poison, checkpoint, and codec suites assert the same outcome in each of the three Integrity Modes.
- [ ] The crash-matrix coverage index records CR-08, CR-09, TX-01, CP-01, CP-03 to CP-06, CP-08, CP-10 to CP-12, LS-08, LS-10, RC-03, RC-04, CO-12, CO-13, CO-19, and CO-20 as three-mode evidence.

## Comments

- 2026-12-10: Split out of ticket 10 during the crash-matrix coverage sweep. The coverage index named the class-path application fixtures as the seam that holds back twenty engine-level rows. Four of those fixtures already read the mode from their options, so the sweep is mostly a loop in the suites plus the missing mode option on the SWMR fixture.
