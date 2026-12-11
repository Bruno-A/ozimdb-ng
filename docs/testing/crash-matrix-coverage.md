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
| CR — creation and genesis publication | 9 | 6 | 3 |
| TX — mutation append and commit | 11 | 10 | 1 |
| RT — segment creation, sealing, spanning | 8 | 8 | 0 |
| TL — simple and spanning aborted tails | 8 | 8 | 0 |
| CP — checkpoint and Manifest publication | 12 | 3 | 9 |
| LS — close, lease, and process death | 10 | 5 | 5 |
| RC — unknown outcome and reconciliation | 9 | 7 | 2 |
| CO — corruption and torn tail | 20 | 13 | 7 |
| **Total** | **87** | **60** | **27** |

The Durable Core gate wants every applicable row proven in all three Integrity
Modes. Sixty rows are; the other twenty-seven still carry `NONE`-only evidence,
or none at all, and need their suite to take the mode under test. One row,
CO-16, has no storage-level evidence at all yet, and it is the row the
`NONE`-only column counts without a mode of its own.

The Modes column records the modes in which the row's evidence runs. Where a row
names a suite that still owes its mode, the Gap cell names it; the Durable Core
crash-matrix cases already prove their own rows in all three modes, so a suite
that only adds evidence to those rows does not hold them back.

## CR — creation and genesis publication

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| CR-01 | `engine.CapabilityProbe.run` | `CreationFaultAcceptanceTest`, `WindowsPreflightAcceptanceTest` | all three | — |
| CR-02 | `engine.DirectoryLease.acquire`, `engine.FairDirectoryLocks.retain` | `LeaseSubprocessAcceptanceTest`, `DirectoryLeaseAcceptanceTest` | `NONE` | the subprocess lease layer does not take the mode |
| CR-03 | `engine.DirectoryLease.writeMetadata`, `engine.LeaseAwareStorage.write` | `CreationFaultAcceptanceTest` | all three | — |
| CR-04 | `storage.publication.PublicationSequence.publish` | `GenesisPublicationFaultAcceptanceTest` | all three | — |
| CR-05 | `storage.publication.PublicationSequence.publish` | `GenesisPublicationFaultAcceptanceTest` | all three | — |
| CR-06 | `storage.publication.ManifestPublication.replace` | `GenesisPublicationFaultAcceptanceTest` | all three | — |
| CR-07 | `storage.publication.ManifestPublication.replace` | `GenesisPublicationFaultAcceptanceTest` | all three | — |
| CR-08 | `engine.DatabaseOpen.create`, `engine.DirectoryClassifier.classify` | `PartialGenesisAcceptanceTest` | `NONE` | the partial-genesis fixture builds `NONE` artifacts only |
| CR-09 | `engine.DatabaseOpen.prepareTarget`, `engine.DirectoryClassifier.classify` | `DatabaseCreationAcceptanceTest` | `NONE` | the creation fixture does not take the mode |

## TX — mutation append and commit

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| TX-00 | `storage.log.MutationLog.begin` | `CrashMatrixAcceptanceTest`, `TransactionReservationAcceptanceTest` | all three | — |
| TX-01 | `engine.EngineWriteTransaction.begin`, `engine.EngineDatabase.tryAcquireWriter` | `SwmrAcceptanceTest` | `NONE` | the SWMR fixture does not take the mode |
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
| CP-01 | `engine.CheckpointPublisher.capture` | `CheckpointCaptureAcceptanceTest` | `NONE` | the checkpoint fixture does not take the mode |
| CP-02 | `storage.publication.PublicationSequence.publish` | `CrashMatrixAcceptanceTest` | all three | — |
| CP-03 | `storage.publication.PublicationSequence.publish` | `CheckpointFailureAcceptanceTest` | `NONE` | the checkpoint fixture does not take the mode |
| CP-04 | `storage.publication.PublicationSequence.publish` | `CheckpointPublicationAcceptanceTest` | `NONE` | as CP-03 |
| CP-05 | `storage.publication.PublicationSequence.publish` | `CheckpointFailureAcceptanceTest` | `NONE` | as CP-03 |
| CP-06 | `storage.publication.ManifestPublication.replace` | `CheckpointFailureAcceptanceTest` | `NONE` | as CP-03 |
| CP-07 | `storage.publication.ManifestPublication.replace` | `CrashMatrixAcceptanceTest` | all three | — |
| CP-08 | `storage.publication.ManifestPublication.replace` | `CheckpointFailureAcceptanceTest` | `NONE` | as CP-03 |
| CP-09 | `engine.CheckpointPublisher.publish`, `engine.EngineReadTransaction` | `CrashMatrixAcceptanceTest` | all three | — |
| CP-10 | `storage.publication.CheckpointPublication.publish` | `CheckpointPublicationAcceptanceTest`, `CheckpointRetryAcceptanceTest` | `NONE` | the checkpoint fixture does not take the mode |
| CP-11 | `engine.CheckpointPublisher.publishFlights` | `CheckpointSingleFlightAcceptanceTest` | `NONE` | as CP-10 |
| CP-12 | `engine.CheckpointPublisher.capture` | `CheckpointSignatureAcceptanceTest` | `NONE` | as CP-10 |

## LS — close, lease, and process death

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| LS-01 | `engine.EngineDatabase.close` | `CrashMatrixAcceptanceTest`, `DatabaseCloseAcceptanceTest` | all three | — |
| LS-02 | `engine.DirectoryLease.release`, `engine.LeaseAwareStorage.releaseLock` | `CrashMatrixAcceptanceTest`, `DatabaseCloseAcceptanceTest` | all three | — |
| LS-03 | the OS lease over `LOCK` | `LeaseSubprocessAcceptanceTest` | `NONE` | the subprocess lease layer does not take the mode |
| LS-04 | `engine.LockMetadata.encode`, `engine.DirectoryLease.acquire` | `LeaseSubprocessAcceptanceTest` | `NONE` | as LS-03 |
| LS-05 | `engine.DirectoryLease.acquire`, `engine.FairDirectoryLocks.retain` | `LeaseSubprocessAcceptanceTest`, `DirectoryLeaseAcceptanceTest` | `NONE` | as LS-03 |
| LS-06 | `engine.EngineDatabase.close`, `engine.DirectoryLease.release` | `CrashMatrixAcceptanceTest`, `DatabaseCloseAcceptanceTest` | all three | — |
| LS-07 | `engine.DirectoryLease.acquire`, `engine.EngineDatabase.close` | `CrashMatrixAcceptanceTest`, `LeaseSubprocessAcceptanceTest` | all three | — |
| LS-08 | `engine.EngineWriteTransaction.close`, `storage.log.MutationLog.abort` | `RecoveryCloseAcceptanceTest` | `NONE` | the recovery fixture does not take the mode |
| LS-09 | `engine.DatabaseOpen.cleanup` | `RecoveryCloseAcceptanceTest`, `CreationFaultAcceptanceTest` | all three | — |
| LS-10 | `engine.CheckpointPublisher.close`, `engine.EngineDatabase.close` | `CheckpointLifecycleAcceptanceTest` | `NONE` | the checkpoint fixture does not take the mode |

## RC — unknown outcome and reconciliation

| Row | Owner | Evidence | Modes | Gap |
|---|---|---|---|---|
| RC-01 | `storage.log.MutationLog.commit`, `engine.LogReplay.replay` | `CrashMatrixAcceptanceTest` | all three | — |
| RC-02 | `storage.log.MutationLog.openRecovering` | `CrashMatrixAcceptanceTest` | all three | — |
| RC-03 | `engine.EngineDatabase.poison`, `engine.EngineFailures.transactionPoisoned` | `PoisonedHandleAcceptanceTest` | `NONE` | the poison fixture does not take the mode |
| RC-04 | `engine.DatabaseOpen.attach`, `storage.log.MutationLog.openRecovering` | `RecoveryConfirmationAcceptanceTest` | `NONE` | the recovery fixture does not take the mode |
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
| CO-07 | `storage.log.MutationLog.commit`, `engine.CommitChainVerifier.verify` | `IntegrityExtensionAcceptanceTest`, `RecoveryConfirmationAcceptanceTest` | all three | the recovery fixture does not take the mode yet |
| CO-08 | `engine.IntegrityKeys.verify`, `engine.CommitChainVerifier.verify` | `IntegrityExtensionAcceptanceTest`, `CheckpointSignatureAcceptanceTest`, `RecoveryConfirmationAcceptanceTest` | all three | the checkpoint and recovery fixtures do not take the mode yet |
| CO-09 | `storage.log.MutationLog.commit`, `crypto.CommitIntegrityExtension.decode` | `IntegrityExtensionAcceptanceTest`, `GenesisEnvelopeAcceptanceTest` | all three | — |
| CO-10 | `storage.log.LogScanner.scan` | `CrashTailRepairAcceptanceTest`, `LogScanAcceptanceTest` | all three | — |
| CO-11 | `engine.PublishedAuthority.load`, `storage.log.LogScanner.scan` | `LogScanAcceptanceTest`, `PartialGenesisAcceptanceTest` | all three | the partial-genesis fixture does not take the mode yet |
| CO-12 | `engine.PublishedAuthority.load`, `storage.publication.Manifest.decode`, `storage.publication.Checkpoint.decode` | `PartialGenesisAcceptanceTest`, `GenesisEnvelopeAcceptanceTest`, `CheckpointFailureAcceptanceTest` | `NONE` | the checkpoint fixture does not take the mode |
| CO-13 | `engine.PublishedAuthority.load`, `storage.publication.CheckpointLayout` | `CheckpointPublicationAcceptanceTest`, `CheckpointGenerationAcceptanceTest` | `NONE` | as CO-12 |
| CO-14 | `storage.log.Frame`, `storage.log.RecordType` | `LogScanAcceptanceTest` | all three | — |
| CO-15 | `engine.LockMetadata.encode` | `LeaseSubprocessAcceptanceTest` | `NONE` | the subprocess lease layer does not take the mode |
| CO-16 | `storage.log.LogScanner.scan`, `engine.PublishedAuthority.read` | none | — | no storage-level fixture injects a read or provider failure yet |
| CO-17 | `storage.log.LogScanner.scan` | `LogScanAcceptanceTest` | `NONE` | only the impossible-length case covers it; no fixture builds a trailing zero region |
| CO-18 | `storage.log.LogScanner.scan` | `CrashTailRepairAcceptanceTest` | all three | — |
| CO-19 | `schema.codec.SchemaValueCodec`, `storage.log.Frame` | `ScalarValueVectorAcceptanceTest`, `SchemaTypeScalarVectorAcceptanceTest`, `ObjectPayloadAcceptanceTest`, `SchemaDefinePayloadAcceptanceTest` | `NONE` | the codec fixtures do not take the mode |
| CO-20 | `storage.publication.CheckpointContent.chunk`, `schema.codec.CheckpointPayloadCodec`, `engine.LogReplay.replay` | `CheckpointChunkingAcceptanceTest`, `CheckpointCaptureAcceptanceTest`, `ObjectPayloadAcceptanceTest` | `NONE` | the checkpoint fixture does not take the mode |

## Closing a gap

A row moves to *three-mode evidence* when its proving suite takes the integrity
mode under test and runs its cases in all three. The storage seam is closed:
the mutation-log fixture takes the mode, keeps the chain head and the
deterministic signing key of that mode, and commits every fixture transaction
with the extension that mode requires. The remaining seams are:

- The class-path application fixtures already read the mode from their
  options, so the engine-level suites need the mode plumbed through their
  scenario switch.
- The codec scenarios do not run in all three modes yet, so the codec rows
  CO-19 and CO-20 stay with the engine slice.
- The subprocess lease layer does not take the mode, so the lease rows need it
  plumbed through the lease fixture.
- The `runFixture` task runs any fixture in seconds, so a suite that takes the
  mode can be exercised while it is written.

The crash-matrix ledger in `build/evidence/crash-matrix-ledger.json` records
the cells the crash-matrix runner executed, and the build verifies it
independently: a case that did not run in every mode fails the gate.
