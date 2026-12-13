# OZimDB MVP Implementation Handoff

Status: Foundation milestone implemented; Durable Core in progress (version-1 mutation log, safe creation, genesis publication, Directory Lease, basic close, the scalar schema/value codec, the scalar graph tracer with sessions and read/write transactions, SWMR snapshot/serialized-writer behavior, non-genesis checkpoint capture, publication policy, signed anchors, recovery with poison and close-failure semantics, and the deterministic crash matrix with the subprocess lease gate implemented; the qualified local-storage evidence still pending).

This document is a pointer-based entry point. The authoritative decisions live in the linked specification, contracts, ADRs, glossary, and resolved tickets; this index does not duplicate them.

## Start here

1. [Architecture and delivery map](../../.scratch/ozimdb-mvp/map.md)
2. [MVP implementation specification](../../.scratch/ozimdb-mvp/spec.md)
3. [Public API and JPMS contract](../api/public-api-contract.md)
4. [Milestone Acceptance Gates](../../.scratch/ozimdb-mvp/issues/14-milestone-acceptance-gates.md)
5. [GLOSSARY](../../GLOSSARY.md)
6. [ADR series](../adr)

## Normative test and measurement artifacts

- [Crash and fault test matrix](../testing/crash-test-matrix.md)
- [JPMS Fixture Harness](../testing/jpms-fixture-harness.md)
- [Benchmark Workloads](../../.scratch/ozimdb-mvp/issues/13-benchmark-workloads.md)
- [Schema Value Binary Codec and Adapter Metadata](../../.scratch/ozimdb-mvp/issues/30-schema-value-binary-codec-and-adapter-metadata.md)
- [Index Key Type and Comparator Contract](../../.scratch/ozimdb-mvp/issues/31-index-key-type-and-comparator-contract.md)
- [Windows Directory Durability Posture](../../.scratch/ozimdb-mvp/issues/15-windows-directory-durability.md)

## Milestone sequence

| Gate | Required outcome |
|---|---|
| Foundation | Reproducible Gradle/Java 17/JPMS skeleton, exact API baseline, package docs, test/benchmark/example source sets, clean acceptance command. |
| Durable Core | Creation/lease/lifecycle, mutation log/checkpoint/Manifest, transactions, recovery/poison/close, full deterministic crash matrix, subprocess lease tests, qualified local-storage evidence. |
| Graph/Schema | Public graph CRUD, descriptors/bindings, hydration, adapters, codec vectors, schema evolution, cycles, JPMS/classloader behavior. |
| Query/Index | Field binding, 3VL, deterministic planner, comparators/indexes, index evolution, scan/index equivalence, page-only hydration. |
| History/Audit | Full-history verification, integrity modes, reconstruction/materialization, deterministic export, State Restore, CLI, Windows read-only/fail-fast behavior. |
| Hardening | Cumulative clean acceptance, concurrency/resource/fuzz suites, seven examples, compatibility/docs/traceability, release packaging, benchmark baselines, platform qualification. |

Each gate reruns all prior acceptance suites from a clean build. No later gate is accepted before its predecessor.

## Build and acceptance commands to establish in Foundation

```bash
./gradlew clean acceptance
./gradlew qualifiedAcceptance
./gradlew benchmarkFull
```

- PR CI runs clean acceptance, including benchmark Smoke.
- Release evidence adds qualified real-platform runs and three independent Full benchmark runs.
- Slowness alone is not a failure before numerical thresholds are separately approved.

## Evidence package

Every accepted gate retains:

- Committed Git revision and environment manifest.
- Machine-readable test results and crash coverage ledger.
- API/module compatibility report.
- Golden-vector catalog and correctness digests.
- Benchmark Smoke/Full raw output and fixture manifests as applicable.
- Qualified runtime/filesystem/device evidence for every strict-local claim.
- Explicit unsupported-platform and known-limitation list.

The strict-local MVP claim is Linux x86-64 with a pinned OpenJDK 17 patch and at least one named qualified local filesystem/device profile. Windows strict durable open/export/restore remains excluded; Windows read-only offline behavior is tested separately.

## Research and prototype provenance

These branches are local evidence, not production code:

- `research/java17-durability-semantics`
- `research/jdk-crypto-primitives`
- `research/jpms-reflection-hydration`
- `prototype/hydration-spike` at `28f4017`
- `prototype/query-api-spike` at `7e3e12e`
- `prototype/named-module-accessor-extraction` at `fba05b1`

## Implementation tickets

The approved blockers-first vertical-slice graph is published under [`.scratch/ozimdb-implementation/issues/`](../../.scratch/ozimdb-implementation/issues/). It contains 31 ready-for-agent tickets across the six milestones. Gate tickets are 03, 11, 17, 22, 26, and 30.

Every implementation ticket names the decisions that govern it in a `**Governed by:**` pointer to the decision tree, so an implementer reads the accepted contract that owns the behaviour rather than only the implementation summary. `TicketEvidenceAcceptanceTest` requires the pointer and resolves every decision it names.

### Durable Core order

```text
04 ✓
 ├─ 05 ✓ ─┐
 └─ 12a ✓ ┴─ 06 ✓  scalar graph tracer
              └─ 07 ✓  SWMR snapshots, serialized writers, write overlay
                  └─ 08 ✓  non-genesis checkpoint capture, publication policy, signed anchors
                      └─ 09 ✓  recovery, tail repair, poison, close failure
                          └─ 10  crash matrix, subprocess lease gate
                              └─ 11  qualified Linux gate
```

05 and 12a were planned together. 05 owns the genesis instance of the checkpoint and Manifest envelopes because creation must publish them before accepting writes; 08 owns the non-genesis instance and the publication policy. 12a carries only the scalar grammar that ticket 06 needs to write and read an object body; the rest of the value grammar stays with ticket 12 in Graph/Schema.

## Current gaps and next action

The Foundation milestone is implemented: the reproducible Gradle/Java 17/JPMS skeleton, the exact public API baseline, the package documentation, the sole engine provider with its API-mediated opening policy and Windows preflight, the test-support fault-driver contracts, the seven examples, and the machine-readable acceptance evidence. Ticket 05 now implements safe database creation and reopen: path classification, parent synchronization, the in-process fair lock and live OS Directory Lease with a `DATABASE_BUSY` outcome, the under-lease capability probe, the genesis checkpoint and initial `MANIFEST` with the accepted publication order, partial-genesis fail-closed classification, signed-mode genesis, and an idempotent close that retains `LOCK` and reports `CLOSE_FAILED` when cleanup cannot be proved. The checkpoint and Manifest envelopes live in `ozimdb.internal.storage.publication`, and the test-side seam decoration registry lives in `org.ozim.db.internal.storage.seam`. Numerical performance targets and CI thresholds remain post-handoff empirical work.

Durable Core is in progress. Ticket 04 implements the version-1 mutation log in `ozimdb.internal.storage.log`: the 56-byte segment header, framed records with CRC32C and the `PV1` payload prefix, forced `TRANSACTION_BEGIN` reservations, exactly one forced `COMMIT` or `ABORT`, the commit count and digest binding, canonical metadata and object ordering, empty-commit resolution, exact-fit and oversized rotation, spanning transactions, sealed-segment immutability, new-segment force and directory-sync ordering, commit-before-publication ordering, the three integrity-mode commit extensions (with the chain and Ed25519 primitives in `ozimdb.internal.crypto.integrity`), the transaction/OID/index high-water allocators, and a strictly read-only validating scan. The production durable-storage seam now lives in `ozimdb.internal.storage.seam` and is qualified-exported to the engine and to the test-side fault driver, as ADR 0014 requires; ADR 0014 also records the injection hook that decorates the seam instance the engine builds.

Ticket 12a implements the scalar schema and value codec in `ozimdb.internal.schema.codec`, qualified-exported to the engine: every scalar `SchemaType` tag, every scalar `IRValue` tag with its canonical width, NaN, decimal, text, UUID, and blob forms, the `SCHEMA_DEFINE` descriptor body, and the `OBJECT_PUT` and `OBJECT_DELETE` bodies decoded against their retained descriptor. Storage keeps the framing, the payload version prefix, and the identity prefix; the codec validates the complete payload on decode. Golden payloads are pinned as literal bytes in the acceptance suites, and one scalar object round-trips through a real mutation log and the read-only scan unchanged. The temporal, container, Optional, OID-reference, opaque-adapter, catalog-binding, and migration-path grammar remains with ticket 12.

Ticket 06 implements the scalar graph tracer. `org.ozim.db.internal.schema.runtime` is the schema module's third qualified export: it maps scalar Java types, resolves and retains descriptors, holds the live `ClassBinding`/`FieldBinding`, captures a POJO through its registered accessors, and hydrates a POJO shell through its no-arg constructor. The engine now implements `Session`, `ReadTransaction`, and `WriteTransaction`: a read transaction captures one immutable committed state; a write transaction stages schema and object changes in a private overlay, serializes writers with `writerTimeout`, appends canonical `SCHEMA_DEFINE` and ascending-OID object records through the scalar codec, advances the mode-correct integrity chain, forces the terminal, and only then publishes the new state. Rollback and close without commit abort the reservation and discard the overlay; a graph-capture failure marks the transaction rollback-only, and an unprovable terminal poisons the handle for new sessions. Reopen replays only committed transactions and reconstructs the retained descriptors and objects; Runtime Java Bindings are reconstructed by explicit idempotent re-registration, so a read transaction hydrates only after that rebind (startup re-registration remains with ticket 13). The tracer deliberately rejects records, inheritance, references, containers, adapters, renames, and migration paths; queries and index definitions remain explicit `UnsupportedOperationException` boundaries, and replay rejects committed index records rather than silently dropping them.

Ticket 07 implements SWMR snapshots, serialized writers, and thread confinement on top of the ticket-06 engine. `EngineSession`, `EngineReadTransaction`, and `EngineWriteTransaction` carry a `ThreadConfinement` guard, reject foreign calls with `THREAD_CONFINEMENT_VIOLATION` before any state is touched, and report the real database lifecycle state in the failure context; public javadoc names that failure and states that confinement is checked before lifecycle state. The writer position is a fair `Semaphore` with explicit owner tracking, so queued writers are granted FIFO within `writerTimeout`; a second write transaction opened by the writer's own thread is a programming error and fails immediately with `IllegalStateException`, closing the stale-base lost-update path, and only the owning thread may release the position. Closing a read transaction drops its pinned state reference. `SwmrAcceptanceTest` proves pinned snapshots across commits, private overlays, overlay rollback, concurrent readers with no mixed pairs, writer fairness and timeout, snapshot release, and all twenty-two confined entry points rejecting foreign threads.

Ticket 08 implements non-genesis checkpoint capture, publication policy, and signed anchors on top of the ticket-07 engine. `org.ozim.db.internal.engine.CheckpointPublisher` owns the capture and publication policy of *Checkpoint Publication Concurrency and Retry*: it takes the serialized writer position briefly to freeze one immutable unit (Current State, allocator and OID high-water marks, generation, timestamp, and the pinned signer identity), releases that position before any encoding or file work, publishes one generation at a time on one worker, keeps at most one dirty follow-up for an advanced Current State, and stops before Manifest replacement once the handle is poisoned. `CheckpointReplay` reconstructs the durable state and the allocator anchors from the authoritative checkpoint, and the mutation-log replay starts from that base and applies only the commits after the captured transaction, so a reopened database never replays pre-capture history over the checkpoint. `org.ozim.db.internal.schema.codec.CheckpointPayloadCodec` encodes and decodes the canonical checkpoint catalog entries (descriptor, current binding, object body) inside the existing scalar grammar, and `org.ozim.db.internal.storage.publication.CheckpointContent` performs the deterministic greedy chunking with the fail-closed oversized-entry rule and the 12-byte empty block for a zero-entry type. `CheckpointPublication` adopts a byte-identical final generation by re-forcing and re-confirming it and treats different content under the same immutable name as corruption; `PublicationSequence` separates a failure that proves it had no durable effect (a known pre-effect failure, retried once with the same frozen generation) from an ambiguous one, which poisons the handle. The automatic cadence is every 10,000 committed transactions measured from the last published checkpoint, and the deterministic fixture control that requests checkpoints and lowers that cadence lives beside the seam decorator registry as ADR 0014 records, with no public API, descriptor, or baseline change. The Index Catalog, migration paths, offline-history eligibility of older generations, and the poisoned-handle read-only inspection stay with later tickets.

Ticket 09 implements recovery, crash-tail repair, poison, and close failure semantics. `org.ozim.db.internal.storage.log` now reports the last complete frame boundary of the active segment and the unresolved reservation, so `MutationLog.openRecovering` truncates only the short incomplete final frame, forces the truncation, and appends exactly one forced reason-2 `ABORT` for a complete reservation without a terminal; a partial final `TRANSACTION_BEGIN` is only truncated because it consumed no identity. The repaired boundary is scanned again before the handle is returned, and a second open performs no durable operation at all. The engine classifies the log strictly read-only, validates the authoritative Manifest and Checkpoint, replays the committed prefix, and verifies the committed chain and signatures of the recovery path before any durable write; only then does it repair and run the full confirmation pass over every segment, the Mutation Log directory, the referenced Checkpoint, and the Manifest. `EngineDatabase` carries the `POISONED` and `FAILED` lifecycle states: an ambiguous outcome poisons the handle, keeps the original failure as the cause of every later `TRANSACTION_POISONED`, and leaves pinned snapshots and the read-only overlay of an open write transaction usable, while a definitive terminal failure fails the handle without a retry. Poisoned and failed close perform no durable write, retain `LOCK`, and leave reconciliation to the next open; the abort path distinguishes a provable no-effect failure (`ROLLBACK_FAILED`) from an ambiguous one (`UNKNOWN_PUBLICATION_OUTCOME`).

Ticket 10 implements the Durable Core crash matrix and the subprocess lease gate. `FaultPlan` now carries the occurrence and artifact selectors the matrix needs, so one plan can reach the genesis publication, the first non-genesis checkpoint, and the terminal force of one transaction, and a partial write or truncation declares the `length - 1` byte count and then fails the caller ambiguously, because a caller that observed a partial artifact never observed a completed operation. `CrashMatrixAcceptanceTest` drives the real engine through the deterministic fault driver and keeps the evidence record the matrix requires: the durable-operation ordering, the visible state and durable images of the injected boundary, the caller outcome, the poison state, the recovered committed prefix, the transaction and OID high-waters, the artifact inventory, and the durable mutation-log structure. Sixteen cases over fifteen rows run in `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN`, the coverage ledger in `build/evidence/crash-matrix-ledger.json` records every executed cell, the build verifies that ledger independently, and the ledger is byte-for-byte reproducible. The mutation-log fixture takes the integrity mode under test and commits every fixture transaction with the extension that mode requires, so the tail classification, the eligible repair, the fatal corruption classes, and the recovered allocator high-waters are proven in each mode, and the creation faults run in each mode too. The subprocess lease layer found a real defect: a POSIX advisory lock is dropped when the process closes any other descriptor of the same file, so the durable-storage seam opened and closed a second descriptor on `LOCK` for the lease metadata and silently released the lease while the database still believed it owned the directory. The lock artifact is now touched only through the lease's one dedicated channel, as the Java 17 durability decision requires. `LeaseSubprocessAcceptanceTest` proves contention, timeout, interruption, process death, an inconsistent `LOCK`, and reacquisition with real child JVMs in all three Integrity Modes, and the same-JVM overlap stays with `DirectoryLeaseAcceptanceTest`, which takes the mode too. Benchmark Smoke now runs the whole benchmark package on the real module path and covers the transaction, recovery, crash-tail, checkpoint, storage, and graph-write families beside the Foundation skeleton benchmark; no benchmark asserts a performance value. Every crash-matrix row now carries three-mode evidence: the storage seam, the engine seam, and the lease seam are closed, and ticket 10d closes the environmental slice, so the genesis publication, the ordering and binding, the rotation, the scan corruption, the creation, the SWMR, the recovery, the poison, the checkpoint, the codec, the lease, and the environmental rows all carry three-mode evidence. The verification reads now go through the durable-storage seam's `read` operation — the one seam operation that is not durable, so it never enters the durable-operation ordering — and an injected read failure during verification reports the environmental `IO_ERROR`, never a corruption finding or a valid result; a segment ending in a trailing zero region is an invalid record that the recovery path never truncates as a crash tail. ADR 0014 and the signature addendum record the amended seam. The index maps every one of the matrix's 87 rows to the production class that owns the boundary, the suite that proves it, and the Integrity Modes it runs in, so the next durability change starts from a map instead of a re-derivation.

Ticket 11 implements the qualified Linux gate machinery. The claimed profile is one VirtualBox guest stack (Ubuntu 24.04.3, kernel 6.8.0-155-generic, OpenJDK 17.0.21.1, ext4 on the guest virtual disk with host I/O cache off), pinned machine-readably in `docs/testing/qualified-profile.json` and stated row by row in `docs/testing/qualified-linux-profile.md`: of the 87 crash-matrix rows, 41 are power-loss reachable (123 cells over the three Integrity Modes, at least three independent trials each), and the rest are excluded with a recorded basis — in-memory boundaries, same-handle retry semantics, tamper-constructed corruption fixtures, or images a reachable row already trials. `qualifiedAcceptance` now verifies the trial evidence and fails listing every gap (missing trials, pin mismatch, foreign revision, dirty tree) instead of reporting a standing `not-qualified`; the environment manifest records kernel, OS release, CPU, filesystem type/device/mount options, and JVM flags/collectors for the pin. The VirtualBox rig (`tools/qualified-vm/run_trials.py`) drives the qualified fixture, whose workload parks at a planned durable boundary through the fault driver's crash action, snapshots the guest disk at that boundary, cold-boots the crash image with saved RAM state discarded, and checks the recovered state against the row's permitted-image set; a canary (forced data survives, cache-only state does not) validates the rig before trials count, and ADR 0015 records why Podman containers cannot substitute and why the snapshot must be taken at the boundary. RT-06 trials run at the storage level over a narrow segment (the log-fixture module driving the mutation log directly), because an oversized record at engine level would exceed the 64 MiB default segment.

Ticket 11's trial run completed at revision `5695b68`: all 369 trials passed (41 rows × 3 modes × 3 trials) and `./gradlew qualifiedAcceptance` verifies `qualified` with no gaps at that clean revision, which closes the Durable Core gate's qualified-evidence requirement. Two rig protocol corrections were rerun against that same baseline revision and land with this paragraph: TL-06's phase 2 settles before snapshotting so the partial ABORT reaches the virtual disk, and RT-06 uses a mode-sized segment because the commit extension otherwise rotates the seed transaction itself.

Ticket 12 completes the version-1 schema/value codec and the durable catalog: the scalar grammar of ticket 12a is byte-identical inside the now-complete grammar (recursive reference and container types, eleven temporal kinds, canonical set/map ordering, Optional, OID references, and opaque adapter values, all bounded by the 256 nesting limit and pinned as hand-derived golden vectors). `SCHEMA_DEFINE` carries descriptor, durable catalog binding, and migration path changes under validation of ordering, step adjacency, and descriptor type rules (no primitive collection components, top-level-only `OPAQUE`, one shared enum vocabulary per field with enum leaves); checkpoints gain migration-path entries in canonical descriptor/binding/path order. The engine state now carries bindings and paths explicitly — snapshots pin them, log replay applies schema transactions atomically and revalidates superclass, reference-target, and binding-target resolution before publishing, and checkpoint publication writes bindings from that state — while registration publishes one net descriptor+binding define per Class ID. The scalar runtime is replaced by the graph runtime: registration resolves recursive generic types and adapter static contracts, flattens application-superclass fields with stable identities, and graph capture/hydration handle containers, shared and cyclic references, temporals, and adapters (with canonical round-trip checks) through the real engine. Records, the cycle policy and delete integrity, omission/final-field fidelity, renames and evolution, and migration execution remain with tickets 13–17; the qualified-evidence revision pin still names the ticket 11 run, so `qualifiedAcceptance` reports the new revision as unevidenced until the rig reruns. Begin with ticket **13 — Record/POJO hydration and API-mediated JPMS opening**.
