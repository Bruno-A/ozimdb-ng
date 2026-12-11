# 10b: The engine seam takes the Integrity Mode

**What to build:** The class-path application fixtures and their suites run the creation, partial-genesis, SWMR, recovery, poison, checkpoint, and codec scenarios in the Integrity Mode under test, so the engine-level rows of the crash matrix carry the same evidence in `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN` that they already carry in `NONE` alone.

**Blocked by:** None (can start immediately).

**Governed by:** [Crash Test Matrix](../../ozimdb-mvp/issues/11-crash-test-matrix.md), [Unknown Outcome and Recovery Protocol](../../ozimdb-mvp/issues/22-unknown-outcome-recovery-protocol.md), [Database Creation and Close Failure Semantics](../../ozimdb-mvp/issues/24-creation-and-close-failure-semantics.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [x] The SWMR fixture takes the Integrity Mode under test, and every class-path application fixture that already offers the option runs its scenarios in all three modes.
- [x] The creation, partial-genesis, SWMR, recovery, poison, checkpoint, and codec suites assert the same outcome in each of the three Integrity Modes.
- [x] The crash-matrix coverage index records CR-08, CR-09, TX-01, CP-01, CP-03 to CP-06, CP-08, CP-10 to CP-12, LS-08, LS-10, RC-03, RC-04, CO-12, CO-13, CO-19, and CO-20 as three-mode evidence.

## Comments

- 2026-12-10: Split out of ticket 10 during the crash-matrix coverage sweep. The coverage index named the class-path application fixtures as the seam that holds back twenty engine-level rows. Four of those fixtures already read the mode from their options, so the sweep is mostly a loop in the suites plus the missing mode option on the SWMR fixture.

- 2026-12-11: The SWMR fixture now takes the mode. It applies the mode-correct `IntegrityConfig` and signs with the deterministic fixture key in signed mode, so the snapshot, overlay, reader, writer, and confinement scenarios prove the same outcome in all three modes.

- 2026-12-11: The graph-tracer fixture already read the mode, so the sweep reaches it too: `ScalarGraphTracerAcceptanceTest` runs its six scenarios in all three modes, and its chain scenario stays scoped to the two chained modes, where a chain exists.

- 2026-12-11: Every application fixture that signs now shares one key source, `SigningKeySource`, because the fixtures compile as separate modules from their own inline sources and cannot share a class through the test class path. The key is fixed rather than generated, so a later open of the same directory verifies the genesis that key signed and the retained evidence stays byte-for-byte reproducible.

- 2026-12-11: The engine seam runs through one harness. `IntegrityModes` owns the three modes, the loop over them, and the failure message that names the mode a case broke in; `ApplicationFixtureModes` runs a class-path application fixture in one mode or in all three, each mode in its own directory, because a database created in one mode is not a database the next mode may open; `LogFixtureModes` does the same for the mutation-log fixture. A suite that runs its fixture in the three modes then asserts the same outcome in each, and a case whose precondition belongs to one mode — a broken chain link, a broken signature, a mode mismatch — names that mode instead of pretending to run everywhere.

- 2026-12-11: The creation and recovery fixtures sign with a fixed key rather than a generated one. A later open of the same directory has to verify the genesis that key signed, and a generated key made the signed reopen fail; the fixed key also keeps the retained evidence byte-for-byte reproducible.

- 2026-12-11: The [crash-matrix coverage index](../../../docs/testing/crash-matrix-coverage.md) records the twenty engine-level rows as three-mode evidence: CR-08, CR-09, TX-01, CP-01, CP-03 to CP-06, CP-08, CP-10 to CP-12, LS-08, LS-10, RC-03, RC-04, CO-12, CO-13, CO-19, and CO-20. Its summary now reads eighty rows with three-mode evidence and seven with `NONE`-only evidence; the remaining seven are the five lease rows and the two environmental corruption rows, so tickets 10c and 10d close the Durable Core sweep.

- 2026-12-11: Follow-up from the spec review: `DatabaseCloseAcceptanceTest` also takes the mode, so LS-01, LS-02, and LS-06 hold on that suite as well as on the crash matrix. LS-07 keeps its three-mode claim on the crash matrix and names the lease suite as still owing its mode, at ticket 10c.

- 2026-12-11: `./gradlew clean acceptance` and `./gradlew qualifiedAcceptance` pass (370 acceptance tests).

- 2026-12-11: Evidence table. Every ticked requirement names the suite that proves it; the guardrail is `TicketEvidenceAcceptanceTest`.

| Requirement | Evidence |
| --- | --- |
| The SWMR fixture takes the Integrity Mode under test, and every class-path application fixture that already offers the option runs its scenarios in all three modes. | `SwmrAcceptanceTest`, `CheckpointCaptureAcceptanceTest`, `RecoveryConfirmationAcceptanceTest`, `PoisonedHandleAcceptanceTest`, `ScalarGraphTracerAcceptanceTest` |
| The creation, partial-genesis, SWMR, recovery, poison, checkpoint, and codec suites assert the same outcome in each of the three Integrity Modes. | `DatabaseCreationAcceptanceTest`, `PartialGenesisAcceptanceTest`, `SwmrAcceptanceTest`, `RecoveryConfirmationAcceptanceTest`, `RecoveryCloseAcceptanceTest`, `PoisonedHandleAcceptanceTest`, `CheckpointCaptureAcceptanceTest`, `CheckpointFailureAcceptanceTest`, `CheckpointPublicationAcceptanceTest`, `CheckpointGenerationAcceptanceTest`, `CheckpointSingleFlightAcceptanceTest`, `CheckpointSignatureAcceptanceTest`, `CheckpointLifecycleAcceptanceTest`, `CheckpointChunkingAcceptanceTest`, `ScalarValueVectorAcceptanceTest`, `SchemaTypeScalarVectorAcceptanceTest`, `ObjectPayloadAcceptanceTest`, `SchemaDefinePayloadAcceptanceTest`, `ScalarObjectLogRoundTripAcceptanceTest` |
| The crash-matrix coverage index records CR-08, CR-09, TX-01, CP-01, CP-03 to CP-06, CP-08, CP-10 to CP-12, LS-08, LS-10, RC-03, RC-04, CO-12, CO-13, CO-19, and CO-20 as three-mode evidence. | `SwmrAcceptanceTest`, `DatabaseCreationAcceptanceTest`, `PartialGenesisAcceptanceTest`, `CheckpointFailureAcceptanceTest`, `RecoveryConfirmationAcceptanceTest`, `ScalarValueVectorAcceptanceTest`, `CheckpointChunkingAcceptanceTest`, tickets 10c, 10d |
