# Crash Matrix Coverage Index

Status: implementation index of the [crash test matrix](crash-test-matrix.md).
Owner: the Durable Core acceptance suites under `src/acceptanceTest/java/org/ozimdb/storage`.

The crash matrix states **what** each boundary must prove. It does not say
**which production class owns the boundary** or **which suite proves it**, so
every durability change had to re-derive that map from the production sources.
This index is that map: one row per matrix row, with the owner, the proving
suite, the Integrity Modes the evidence runs in, and what still needs proof.

## How to read a row

| Column | Meaning |
|---|---|
| Row | The crash-matrix row identifier. |
| Owner | The production class and method that owns the boundary. |
| Evidence | The acceptance suite that proves the row. |
| Modes | The Integrity Modes the evidence runs in. |
| Gap | What still needs proof, when something does. |

The owner column abbreviates the module: `engine` is `ozimdb.internal.engine`,
`storage` is `ozimdb.internal.storage`, `crypto` is `ozimdb.internal.crypto`,
and `schema` is `ozimdb.internal.schema`.

## Summary

| Group | Rows | Three-mode evidence | `NONE`-only evidence |
|---|---:|---:|---:|
| CR — creation and genesis publication | 9 | 9 | 0 |
| TX — mutation append and commit | 11 | 11 | 0 |
| RT — segment creation, sealing, spanning | 8 | 8 | 0 |
| TL — simple and spanning aborted tails | 8 | 8 | 0 |
| CP — checkpoint and Manifest publication | 12 | 12 | 0 |
| LS — close, lease, and process death | 10 | 10 | 0 |
| RC — unknown outcome and reconciliation | 9 | 9 | 0 |
| CO — corruption and torn tail | 20 | 20 | 0 |
| **Total** | **87** | **87** | **0** |

The Durable Core gate wants every applicable row proven in all three Integrity
Modes. All eighty-seven rows are: the storage seam, the engine seam, the lease
seam, and the environmental slice are closed, including the two environmental
corruption rows, CO-16 and CO-17. Ticket 27's deterministic fuzz
(`HardeningAcceptanceTest`) re-exercises the scan, publication, and codec rows
under mutated segment and artifact bytes in all three modes; it changes no
row's Modes or Gap, and the recount above stands.

## Real-platform qualification (ticket 11)

The deterministic evidence above is layer 1. The qualified real-platform layer trials the
power-loss-reachable subset of these rows — 41 rows, 123 cells over the three Integrity
Modes, at least three independent VM-snapshot trials per cell — against the pinned guest
profile in [qualified-linux-profile.md](qualified-linux-profile.md), whose per-row table
states the basis for every applicable and excluded row. The verifier behind
`./gradlew qualifiedAcceptance` fails closed until every applicable cell is covered.
RT-06 is trialed at the storage level over a narrow segment (the oversized
record would exceed the engine's 64 MiB default segment). At revision
`5695b68` all 41 applicable rows verify `qualified` with three passed trials
per cell.

The Modes column records the modes in which the row's evidence runs. Where a row
names a suite that still owes its mode, the Gap cell names that specific suite,
by name; the Durable Core crash-matrix cases already prove their own rows in
all three modes, so a suite that only adds evidence to those rows does not hold
them back — but the Gap cell keeps naming it until it takes the mode too, and
the ticket that closes the row names every suite in the row's Evidence cell in
its checklist.

## CR — creation and genesis publication

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| CR-01 | `engine.CapabilityProbe.run` | `CreationFaultAcceptanceTest`, `WindowsPreflightAcceptanceTest` | all three | — |
| CR-02 | `engine.DirectoryLease.acquire`, `engine.FairDirectoryLocks.retain` | `LeaseSubprocessAcceptanceTest`, `DirectoryLeaseAcceptanceTest` | all three | — |
| CR-03 | `engine.DirectoryLease.writeMetadata`, `engine.LeaseAwareStorage.write` | `CreationFaultAcceptanceTest` | all three | — |
| CR-04 | `storage.publication.PublicationSequence.publish` | `GenesisPublicationFaultAcceptanceTest` | all three | — |
| CR-05 | `storage.publication.PublicationSequence.publish` | `GenesisPublicationFaultAcceptanceTest` | all three | — |
| CR-06 | `storage.publication.ManifestPublication.replace` | `GenesisPublicationFaultAcceptanceTest` | all three | — |
| CR-07 | `storage.publication.ManifestPublication.replace` | `GenesisPublicationFaultAcceptanceTest` | all three | — |
| CR-08 | `engine.DatabaseOpen.create`, `engine.DirectoryClassifier.classify` | `PartialGenesisAcceptanceTest` | all three | — |
| CR-09 | `engine.DatabaseOpen.prepareTarget`, `engine.DirectoryClassifier.classify` | `DatabaseCreationAcceptanceTest` | all three | — |

## TX — mutation append and commit

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| TX-00 | `storage.log.MutationLog.begin` | `CrashMatrixAcceptanceTest`, `TransactionReservationAcceptanceTest` | all three | — |
| TX-01 | `engine.EngineWriteTransaction.begin`, `engine.EngineDatabase.tryAcquireWriter` | `SwmrAcceptanceTest` | all three | — |
| TX-02 | `storage.log.LogTransaction.append`, `storage.log.MutationLog.appendFrame` | `CrashMatrixAcceptanceTest` | all three | — |
| TX-03 | `storage.log.MutationLog.commit` | `CrashMatrixAcceptanceTest` | all three | — |
| TX-04 | `storage.log.MutationLog.commit` | `CrashMatrixAcceptanceTest` | all three | — |
| TX-05 | `storage.log.MutationLog.commit` | `CrashMatrixAcceptanceTest` | all three | — |
| TX-06 | `storage.log.MutationLog.commit`, `engine.EngineWriteTransaction.commit` | `CrashMatrixAcceptanceTest` | all three | — |
| TX-07 | `engine.EngineWriteTransaction.finish` | `CrashMatrixAcceptanceTest`, `SwmrAcceptanceTest` | all three | — |
| TX-08 | `storage.log.MutationLog.abort`, `engine.EngineWriteTransaction.rollback` | `CrashMatrixAcceptanceTest` | all three | — |
| TX-09 | `storage.log.MutationLog.commit`, `engine.EngineWriteTransaction.commit` | `CrashMatrixAcceptanceTest`, `CommitBindingAcceptanceTest` | all three | — |
| TX-10 | `storage.log.LogTransaction.append`, `storage.log.MutationLog.commit` | `CommitBindingAcceptanceTest`, `RecordFramingAcceptanceTest` | all three | — |

## RT — segment creation, sealing, and spanning transactions

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| RT-01 | `storage.log.MutationLog.ensureActiveSegment` | `SegmentRotationAcceptanceTest` | all three | — |
| RT-02 | `storage.log.MutationLog.rotate` | `SegmentRotationAcceptanceTest` | all three | — |
| RT-03 | `storage.log.MutationLog.rotate` | `SegmentRotationAcceptanceTest` | all three | — |
| RT-04 | `storage.log.MutationLog.rotate` | `SegmentRotationAcceptanceTest` | all three | — |
| RT-05 | `storage.log.MutationLog.ensureActiveSegment` | `SegmentRotationAcceptanceTest` | all three | — |
| RT-06 | `storage.log.MutationLog.appendFrame`, `storage.log.MutationLogConfig` | `SegmentRotationAcceptanceTest` | all three | — |
| RT-07 | `storage.log.MutationLog.commit` | `SegmentRotationAcceptanceTest` | all three | — |
| RT-08 | `storage.log.MutationLog.rotate`, `storage.log.LogScanner.scan` | `SegmentRotationAcceptanceTest` | all three | — |

The rotation rows need the storage module rather than the engine: the engine's
segment size is a product default, and only the storage module configures a
narrow segment.

## TL — simple and spanning aborted tails

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| TL-01 | `storage.log.LogScanner.scan`, `storage.log.MutationLog.openRecovering` | `CrashTailRepairAcceptanceTest`, `LogScanAcceptanceTest` | all three | — |
| TL-02 | `storage.log.MutationLog.openRecovering` | `CrashTailRepairAcceptanceTest` | all three | — |
| TL-03 | `storage.log.LogScanner.scan`, `storage.log.MutationLog.openRecovering` | `CrashMatrixAcceptanceTest`, `CrashTailRepairAcceptanceTest` | all three | — |
| TL-04 | `storage.log.Frame`, `storage.log.Crc32c` | `CrashTailRepairAcceptanceTest`, `LogScanAcceptanceTest` | all three | — |
| TL-05 | `storage.log.MutationLog.openRecovering` | `CrashTailRepairAcceptanceTest` | all three | — |
| TL-06 | `storage.log.MutationLog.openRecovering`, `storage.log.MutationLog.abort` | `CrashTailRepairAcceptanceTest` | all three | — |
| TL-07 | `storage.log.MutationLog.openRecovering` | `CrashTailRepairAcceptanceTest` | all three | — |
| TL-08 | `storage.log.MutationLog.openRecovering`, `storage.log.HighWaterMarks` | `CrashMatrixAcceptanceTest`, `CrashTailRepairAcceptanceTest` | all three | — |

## CP — checkpoint and Manifest publication

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| CP-01 | `engine.CheckpointPublisher.capture` | `CheckpointCaptureAcceptanceTest` | all three | — |
| CP-02 | `storage.publication.PublicationSequence.publish` | `CrashMatrixAcceptanceTest` | all three | — |
| CP-03 | `storage.publication.PublicationSequence.publish` | `CheckpointFailureAcceptanceTest` | all three | — |
| CP-04 | `storage.publication.PublicationSequence.publish` | `CheckpointPublicationAcceptanceTest` | all three | — |
| CP-05 | `storage.publication.PublicationSequence.publish` | `CheckpointFailureAcceptanceTest` | all three | — |
| CP-06 | `storage.publication.ManifestPublication.replace` | `CheckpointFailureAcceptanceTest` | all three | — |
| CP-07 | `storage.publication.ManifestPublication.replace` | `CrashMatrixAcceptanceTest` | all three | — |
| CP-08 | `storage.publication.ManifestPublication.replace` | `CheckpointFailureAcceptanceTest` | all three | — |
| CP-09 | `engine.CheckpointPublisher.publish`, `engine.EngineReadTransaction` | `CrashMatrixAcceptanceTest` | all three | — |
| CP-10 | `storage.publication.CheckpointPublication.publish` | `CheckpointPublicationAcceptanceTest`, `CheckpointRetryAcceptanceTest` | all three | — |
| CP-11 | `engine.CheckpointPublisher.publishFlights` | `CheckpointSingleFlightAcceptanceTest` | all three | — |
| CP-12 | `engine.CheckpointPublisher.capture` | `CheckpointSignatureAcceptanceTest` | all three | — |

## LS — close, lease, and process death

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| LS-01 | `engine.EngineDatabase.close` | `CrashMatrixAcceptanceTest`, `DatabaseCloseAcceptanceTest` | all three | — |
| LS-02 | `engine.DirectoryLease.release`, `engine.LeaseAwareStorage.releaseLock` | `CrashMatrixAcceptanceTest`, `DatabaseCloseAcceptanceTest` | all three | — |
| LS-03 | the OS lease over `LOCK` | `LeaseSubprocessAcceptanceTest` | all three | — |
| LS-04 | `engine.LockMetadata.encode`, `engine.DirectoryLease.acquire` | `LeaseSubprocessAcceptanceTest` | all three | — |
| LS-05 | `engine.DirectoryLease.acquire`, `engine.FairDirectoryLocks.retain` | `LeaseSubprocessAcceptanceTest`, `DirectoryLeaseAcceptanceTest` | all three | — |
| LS-06 | `engine.EngineDatabase.close`, `engine.DirectoryLease.release` | `CrashMatrixAcceptanceTest`, `DatabaseCloseAcceptanceTest` | all three | — |
| LS-07 | `engine.DirectoryLease.acquire`, `engine.EngineDatabase.close` | `CrashMatrixAcceptanceTest`, `LeaseSubprocessAcceptanceTest` | all three | — |
| LS-08 | `engine.EngineWriteTransaction.close`, `storage.log.MutationLog.abort` | `RecoveryCloseAcceptanceTest` | all three | — |
| LS-09 | `engine.DatabaseOpen.cleanup` | `RecoveryCloseAcceptanceTest`, `CreationFaultAcceptanceTest` | all three | — |
| LS-10 | `engine.CheckpointPublisher.close`, `engine.EngineDatabase.close` | `CheckpointLifecycleAcceptanceTest` | all three | — |

## RC — unknown outcome and reconciliation

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| RC-01 | `storage.log.MutationLog.commit`, `engine.LogReplay.replay` | `CrashMatrixAcceptanceTest` | all three | — |
| RC-02 | `storage.log.MutationLog.openRecovering` | `CrashMatrixAcceptanceTest` | all three | — |
| RC-03 | `engine.EngineDatabase.poison`, `engine.EngineFailures.transactionPoisoned` | `PoisonedHandleAcceptanceTest` | all three | — |
| RC-04 | `engine.DatabaseOpen.attach`, `storage.log.MutationLog.openRecovering` | `RecoveryConfirmationAcceptanceTest` | all three | — |
| RC-05 | `storage.log.MutationLog.openRecovering` | `CrashMatrixAcceptanceTest` | all three | — |
| RC-06 | `storage.log.HighWaterMarks`, `engine.LogReplay.replay` | `CrashTailRepairAcceptanceTest`, `HighWaterAcceptanceTest` | all three | — |
| RC-07 | `storage.log.RecordType`, `storage.log.Frame` | `LogScanAcceptanceTest` | all three | — |
| RC-08 | `storage.log.MutationLog.begin` | `CrashMatrixAcceptanceTest` | all three | — |
| RC-09 | `engine.PublishedAuthority.confirm` | `CrashMatrixAcceptanceTest`, `RecoveryConfirmationAcceptanceTest` | all three | — |

## CO — corruption and torn tail

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| CO-01 | `storage.log.LogScanner.scan` | `CrashTailRepairAcceptanceTest` | all three | — |
| CO-02 | `storage.log.LogScanner.scan` | `CrashTailRepairAcceptanceTest` | all three | — |
| CO-03 | `storage.log.LogScanner.scan`, `storage.log.Frame` | `LogScanAcceptanceTest` | all three | — |
| CO-04 | `storage.log.Frame`, `storage.log.Crc32c` | `CrashTailRepairAcceptanceTest` | all three | — |
| CO-05 | `storage.log.LogScanner.scan` | `CrashTailRepairAcceptanceTest` | all three | — |
| CO-06 | `storage.log.MutationLog.commit` | `CommitBindingAcceptanceTest` | all three | — |
| CO-07 | `storage.log.MutationLog.commit`, `engine.CommitChainVerifier.verify` | `IntegrityExtensionAcceptanceTest`, `RecoveryConfirmationAcceptanceTest` | all three | — |
| CO-08 | `engine.IntegrityKeys.verify`, `engine.CommitChainVerifier.verify` | `IntegrityExtensionAcceptanceTest`, `CheckpointSignatureAcceptanceTest`, `RecoveryConfirmationAcceptanceTest` | all three | — |
| CO-09 | `storage.log.MutationLog.commit`, `crypto.CommitIntegrityExtension.decode` | `IntegrityExtensionAcceptanceTest`, `GenesisEnvelopeAcceptanceTest` | all three | — |
| CO-10 | `storage.log.LogScanner.scan` | `CrashTailRepairAcceptanceTest`, `LogScanAcceptanceTest` | all three | — |
| CO-11 | `engine.PublishedAuthority.load`, `storage.log.LogScanner.scan` | `LogScanAcceptanceTest`, `PartialGenesisAcceptanceTest` | all three | — |
| CO-12 | `engine.PublishedAuthority.load`, `storage.publication.Manifest.decode`, `storage.publication.Checkpoint.decode` | `PartialGenesisAcceptanceTest`, `GenesisEnvelopeAcceptanceTest`, `CheckpointFailureAcceptanceTest` | all three | — |
| CO-13 | `engine.PublishedAuthority.load`, `storage.publication.CheckpointLayout` | `CheckpointPublicationAcceptanceTest`, `CheckpointGenerationAcceptanceTest` | all three | — |
| CO-14 | `storage.log.Frame`, `storage.log.RecordType` | `LogScanAcceptanceTest` | all three | — |
| CO-15 | `engine.LockMetadata.encode` | `LeaseSubprocessAcceptanceTest` | all three | — |
| CO-16 | `storage.log.LogScanner.scan`, `engine.PublishedAuthority.read` | `LogScanAcceptanceTest`, `CreationFaultAcceptanceTest`, `FaultDriverContractAcceptanceTest` | all three | — |
| CO-17 | `storage.log.LogScanner.scan` | `LogScanAcceptanceTest`, `CrashTailRepairAcceptanceTest` | all three | — |
| CO-18 | `storage.log.LogScanner.scan` | `CrashTailRepairAcceptanceTest` | all three | — |
| CO-19 | `schema.codec.SchemaValueCodec`, `storage.log.Frame` | `ScalarValueVectorAcceptanceTest`, `SchemaTypeScalarVectorAcceptanceTest`, `ObjectPayloadAcceptanceTest`, `SchemaDefinePayloadAcceptanceTest` | all three | — |
| CO-20 | `storage.publication.CheckpointContent.chunk`, `schema.codec.CheckpointPayloadCodec`, `engine.LogReplay.replay` | `CheckpointChunkingAcceptanceTest`, `CheckpointCaptureAcceptanceTest`, `ObjectPayloadAcceptanceTest` | all three | — |

## Closing a gap

A row moves to *three-mode evidence* when its proving suite takes the integrity
mode under test and runs its cases in all three. The storage seam, the engine
seam, and the lease seam are closed: the mutation-log fixture takes the mode,
keeps the chain head and the deterministic signing key of that mode, and commits
every fixture transaction with the extension that mode requires; the class-path
application fixtures read the mode from their options, and the suites that prove
them run their cases in all three modes; and the subprocess lease fixture takes
the mode and opens the database in that mode, signing with the shared fixed
fixture key so a later process verifies the genesis the holder signed. The
environmental seam is closed too: the verification reads go through the
durable-storage seam's `read` operation, so the mutation-log fixture injects a
before-read failure and the scan reports the environmental `IO_ERROR` rather
than a corruption finding, and the fixture builds trailing zero regions that
the scan classifies as invalid records the recovery path never truncates. No
seam remains open.

- The `runFixture` task runs any fixture in seconds, so a suite that takes the
  mode can be exercised while it is written.

The crash-matrix ledger in `build/evidence/crash-matrix-ledger.json` records
the cells the crash-matrix runner executed, and the build verifies it
independently: a case that did not run in every mode fails the gate.
