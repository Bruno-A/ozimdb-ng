# 10a: The storage seam takes the Integrity Mode

**What to build:** The mutation-log acceptance fixture runs its scan, corruption, transaction-binding, rotation, high-water, genesis-publication, and integrity scenarios in the Integrity Mode under test, so the storage-seam rows of the crash matrix carry the same evidence in `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN` that they already carry in `NONE` alone.

**Blocked by:** None (can start immediately).

**Governed by:** [Crash Test Matrix](../../ozimdb-mvp/issues/11-crash-test-matrix.md), [Integrity Format and Keys](../../ozimdb-mvp/issues/09-integrity-format-and-keys.md), [Storage Format Contract](../../ozimdb-mvp/issues/04-storage-format-contract.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [x] The mutation-log fixture takes the Integrity Mode under test and commits every fixture transaction with the extension that mode requires, keeping the chain head and the deterministic signing key of that mode.
- [x] The scan, corruption, transaction-binding, rotation, high-water, genesis-publication, and integrity scenarios run in all three Integrity Modes, and their suites assert the same outcome in each.
- [x] The crash-matrix coverage index records RT-01 to RT-08, TX-10, CR-04 to CR-07, CO-03, CO-06 to CO-09, CO-11, CO-14, and RC-07 as three-mode evidence.

## Comments

- 2026-12-10: Split out of ticket 10 during the crash-matrix coverage sweep. The coverage index named the mutation-log fixture as the seam that holds back twenty-one storage-seam rows, and the fixture already keeps a per-mode chain head and signing key, so the scenarios only have to take the mode instead of hard-coding `NONE`.

- 2026-12-11: The mutation-log fixture now takes the Integrity Mode under test as its third argument and every scenario runs in the mode it is given. `IntegrityContext` owns the chain head and the signing key of that mode, so a fixture transaction commits with exactly the extension its mode requires: no bytes in `NONE`, the 70-byte chain block in `HASH_CHAIN`, and the chain block plus the 108-byte-plus-Key-ID signature envelope in `SIGNED_HASH_CHAIN`. The deterministic Ed25519 key moved into one `FixtureKey`, so the commit chain, the genesis checkpoint, and the initial Manifest are signed by the same fixed key and the retained evidence stays byte-for-byte reproducible.

- 2026-12-11: The scan, corruption, transaction-binding, rotation, high-water, genesis-publication, and integrity scenarios keep their outcome in every mode, and the suites prove it. The rotation decision is unchanged by the mode: the commit record grows by the extension bytes, and every rotation case still fills, overflows, spans, or seals exactly as before, so the exact-fit, one-byte-over, oversized, spanning, and sealed-segment expectations are the same numbers in all three modes. The scan classifies the same tail and the same corruption class in all three modes, and the mode and identity mismatches stay fatal. The genesis pair is now published in the mode under test, so the signed checkpoint and the signed Manifest carry the mode signature and the publication faults fail closed the same way in every mode. The transaction-reservation suite, the second consumer of the binding scenario, takes the mode too, so TX-00 is three-mode evidence on its own suites.

- 2026-12-11: The integrity scenario runs the mode under test and reports the extension length, the Key ID, the initial chain head, the final chain head, the public key, and the fingerprint. `IntegrityExtensionAcceptanceTest` asserts the extension layout of each mode against the Integrity Format contract, recomputes the chain head from the committed transaction preimage, and verifies the signed commit with the JDK independently of the production signing code. The abort between the two commits proves that an abort never advances the chain.

- 2026-12-11: Every fixture transaction now commits with the extension its mode requires, including the scalar object round trip, and the mode-agnostic scenarios — the pure cryptographic vectors and the envelope set that covers all three modes at once — report no mode facts of their own. The empty transaction of the binding scenario is the one exception: it is rejected before its commit record is written, so it carries no extension and never advances the chain.

- 2026-12-11: The acceptance test task now takes the compiled mutation-log fixture classes as an input. The fixture is a named module the suites run in a child JVM, so a fixture change must re-run the suites that prove it; without the input an incremental build could keep a stale green.

- 2026-12-11: The [crash-matrix coverage index](../../../docs/testing/crash-matrix-coverage.md) records the twenty-one storage-seam rows as three-mode evidence, and its summary now reads sixty rows with three-mode evidence and twenty-seven with `NONE`-only evidence. The remaining twenty-seven rows stay with the engine-seam, lease-seam, and environmental slices: tickets 10b, 10c, and 10d.

- 2026-12-11: `./gradlew clean acceptance` and `./gradlew qualifiedAcceptance` pass (370 acceptance tests).

- 2026-12-11: Evidence table. Every ticked requirement names the suite that proves it; the guardrail is `TicketEvidenceAcceptanceTest`.

| Requirement | Evidence |
| --- | --- |
| The mutation-log fixture takes the Integrity Mode under test and commits every fixture transaction with the extension that mode requires, keeping the chain head and the deterministic signing key of that mode. | `CommitBindingAcceptanceTest`, `IntegrityExtensionAcceptanceTest`, `RecordFramingAcceptanceTest` |
| The scan, corruption, transaction-binding, rotation, high-water, genesis-publication, and integrity scenarios run in all three Integrity Modes, and their suites assert the same outcome in each. | `LogScanAcceptanceTest`, `CommitBindingAcceptanceTest`, `TransactionReservationAcceptanceTest`, `SegmentRotationAcceptanceTest`, `HighWaterAcceptanceTest`, `GenesisPublicationAcceptanceTest`, `GenesisPublicationFaultAcceptanceTest`, `IntegrityExtensionAcceptanceTest` |
| The crash-matrix coverage index records RT-01 to RT-08, TX-10, CR-04 to CR-07, CO-03, CO-06 to CO-09, CO-11, CO-14, and RC-07 as three-mode evidence. | `SegmentRotationAcceptanceTest`, `LogScanAcceptanceTest`, `CommitBindingAcceptanceTest`, `GenesisPublicationFaultAcceptanceTest`, `IntegrityExtensionAcceptanceTest`, `GenesisEnvelopeAcceptanceTest`, tickets 10b, 10c, 10d |
