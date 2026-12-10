# OZimDB Crash and Fault Test Matrix

Status: normative test design with all policy cells resolved
Date: 2026-11-25
Ticket: [Crash Test Matrix](../../.scratch/ozimdb-mvp/issues/11-crash-test-matrix.md)

## 1. Purpose and authority

This matrix defines the crash, fault-injection, corruption, and recovery evidence required for the OZimDB version-1 durable core. A test case is complete only when it proves both:

1. the required durable-operation ordering; and
2. the recovered logical state and artifact state.

The authoritative contracts are:

- [Java 17 Durability Semantics](../../.scratch/ozimdb-mvp/issues/01-java17-durability-semantics.md).
- [Storage Format Contract](../../.scratch/ozimdb-mvp/issues/04-storage-format-contract.md).
- [Integrity Format and Keys](../../.scratch/ozimdb-mvp/issues/09-integrity-format-and-keys.md).
- [OZimDB MVP Implementation Specification](../../.scratch/ozimdb-mvp/spec.md).
- [SWMR with Snapshot Isolation](../adr/0004-swmr-snapshot-isolation.md).
- [Fail-Closed Durability Profile](../adr/0010-fail-closed-durability-profile.md).
- [Version 1 Storage Format](../adr/0011-version-1-storage-format.md).

Where older research discusses renaming sealed segments, the resolved Storage Format Contract supersedes it: segment names are final and contiguous, and lower segments become logically sealed when a higher contiguous segment exists. No segment rename is part of the version-1 protocol.

All policy-pending cells have been resolved by linked decision tickets; section 10 records that no policy cells remain.

## 2. Scope

### In scope

- Database creation through genesis checkpoint and initial manifest publication.
- Mutation append, commit, publication, and rollback.
- Segment creation, exact-fit rotation, oversized records, and transactions spanning segments.
- Simple and spanning aborted tails.
- Checkpoint and manifest publication.
- Normal close, Directory Lease release, stale locks, and process death.
- Unknown Publication Outcome and recovery reconciliation.
- Strict corruption and torn-tail classification.
- `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN` modes.
- Pinned Read Snapshot behavior during commit, checkpoint, and close failures.

### Out of scope for this matrix

- Windows strict directory durability, which remains with [Windows Directory Durability Posture](../../.scratch/ozimdb-mvp/issues/15-windows-directory-durability.md).
- Actual hardware power-cut qualification, which requires a separate qualified harness on each claimed platform/filesystem/device.
- Network, FUSE, tmpfs, removable, and unqualified virtual storage.
- Concurrent multi-process writers.
- Export and State Restore publication, which have separate Offline History conformance requirements.
- Performance measurement.

## 3. Fault model and harness requirements

### 3.1 Visible bytes versus durable bytes

The fault driver must maintain separate representations of:

- **Visible filesystem state:** what a read after the injected operation can observe.
- **Simulated durable state:** what a crash image is allowed to contain after power loss.

A successful write is not a durability barrier. A successful atomic move provides atomic visibility, not power-loss durability. Readback after a failed force or rename does not prove that the effect was durable.

### 3.2 Injection modes

Every applicable durable boundary is exercised in these modes:

- **BEFORE:** throw or crash before the operation takes effect.
- **AFTER:** let the operation take effect, then throw an ambiguous exception.
- **PARTIAL:** for writes and truncation, stop at a declared partial byte count, including zero and `length - 1`.
- **CRASH:** terminate the test JVM or fault-driver subprocess at the boundary without running normal `close`, `finally`, unlock, or cleanup paths.

For power-loss semantics, a crash point may have more than one permitted durable image. Tests must enumerate the contractually permitted images rather than assume that visible state equals durable state.

### 3.3 Required fault-driver events

The deterministic driver wraps the narrow durable-storage seam and records at least:

- `beforeWrite`, `afterPartialWrite`, `afterFullWrite`.
- `beforeTruncate`, `afterPartialTruncate`, `afterFullTruncate`.
- `beforeForce`, `forceFailed`, `afterForce`.
- `beforeAtomicMove`, `atomicMoveFailed`, `afterAtomicMove`.
- `beforeDirectorySync`, `directorySyncFailed`, `afterDirectorySync`.
- `beforeCommitPublication`, `afterCommitPublication`.
- `beforeLockRelease`, `afterLockRelease`.

Each event records artifact path, byte offset or length, transaction ID when known, integrity mode, visible state, durable-state alternatives, and the expected next permitted operation.

### 3.4 Write and frame coverage

For each record and artifact component, test:

- Header, payload, CRC, digest, signature envelope, checkpoint block, trailer, and manifest fields as applicable.
- Zero-byte, partial, and full writes.
- Exact-fit and one-byte-over segment boundaries.
- `length - 1` versus full-length torn frames. These are not equivalent: the former may be a recoverable crash tail; a full-length bad-CRC frame is fatal.
- Invalid, minimum, oversized, and overflowing lengths before allocation.

The implementation may choose syscall chunking and temporary-file strategies. Tests attach to the durable-storage operations while asserting the semantic ordering below.

## 4. Contractual operation sequences

### 4.1 Database creation

1. Qualify the Durability Profile and acquire the in-process fair lock plus one dedicated OS Directory Lease.
2. Fix the Database UUID and Integrity Mode; establish the required layout.
3. Publish the genesis Checkpoint at transaction `0` using the checkpoint sequence in section 4.5.
4. Publish the initial Manifest binding that checkpoint.
5. Accept writes only after the genesis checkpoint and initial manifest are durable.

Signed mode requires signed genesis checkpoint and manifest artifacts. The exact timing of first-segment creation is not fixed; tests cover whichever actual strategy the implementation uses.

### 4.2 Transaction reservation and commit

1. Acquire the serialized writer position and stage the private Write Overlay.
2. Append exactly one `TRANSACTION_BEGIN` for the reserved transaction ID, rotating first if necessary.
3. Force BEGIN's segment, including new-segment name durability, before returning the WriteTransaction or exposing its ID/provisional OIDs.
4. Append all mutation frames in deterministic metadata and ascending-OID order, rotating when necessary.
5. Force every segment containing transaction mutations, including sealed earlier segments.
6. Append the Commit Record last with the same transaction ID, mutation count, SHA-256 mutation digest, and mode-specific integrity extension.
7. Force the Commit Record's segment again if it was already forced at step 5.
8. Publish the complete transaction to Current State.
9. Return success and release the writer position.

No step 8 or 9 may occur before step 7 succeeds. BEGIN is excluded from the mutation digest; `NONE` still carries and validates the SHA-256 mutation digest. Once COMMIT append begins, explicit rollback is forbidden and only reconciliation may determine the outcome.

### 4.3 Segment creation and rotation

1. Decide rotation before a record that does not fit; never split a record.
2. Create the next contiguous segment and write its 56-byte header.
3. Force the new segment's contents.
4. Synchronize its directory entry.
5. Resume the append, repeating rotation if required.

No BEGIN, mutation, or commit may depend on the new segment before steps 3 and 4 succeed. A single oversized record may occupy an otherwise empty oversized segment. Lower segments are logically sealed and immutable without renaming.

### 4.4 Aborted tails and reservations

The same terminal-repair sequence applies to simple and spanning transactions:

1. Validate BEGIN, the committed prefix, and all complete mutation frames.
2. Retain BEGIN and complete valid mutation frames.
3. Truncate only an incomplete final mutation, COMMIT, or ABORT fragment to the last complete safe boundary.
4. Force the truncation.
5. Append an Abort Record with reason `2` (`recovery`), correct transaction ID, retained mutation count/digest, rotating first if necessary.
6. Force the Abort Record's segment and make any new segment name durable.
7. Only then accept later transactions.

An Abort Record applies no mutations and does not advance the Chain Head. Complete valid COMMIT/ABORT is terminal and never duplicated. Partial BEGIN is truncated only when no complete reservation exists; partial ABORT is reconstructed for the same reserved ID. Full-length bad-CRC records remain fatal. Exact poison/read/lease transitions remain under [Unknown Outcome and Recovery Protocol](../../.scratch/ozimdb-mvp/issues/22-unknown-outcome-recovery-protocol.md).

### 4.5 Checkpoint publication

1. Capture the full Checkpoint at transaction `N`, including catalogs, ordered object blocks, high-water marks, and Chain Head.
2. Write the same-directory temporary checkpoint.
3. Force the temporary checkpoint.
4. Atomically move it to its immutable Checkpoint Generation name.
5. Synchronize the checkpoint directory.
6. Write the temporary Manifest referencing the exact generation, length, SHA-256, transaction ID, and Chain Head.
7. Force the temporary Manifest.
8. Atomically replace `MANIFEST`.
9. Synchronize the database directory.

No copy/delete fallback is permitted. Every published Checkpoint Generation is retained. Temporary and unreferenced generation files are ignored without automatic deletion.

### 4.6 Close and lock release

1. Refuse close while any read or write transaction is active; retain the lease.
2. Release the live OS Directory Lease.
3. Release the in-process fair lock and close dedicated resources.
4. Retain `LOCK`.

No final checkpoint is mandated.

### 4.7 Recovery and unknown outcome

1. Acquire the lease and validate configuration, authoritative Manifest, referenced Checkpoint, segment structure, and committed recovery path.
2. Classify the first unresolved tail or corruption using a strictly read-only pass.
3. Repair only eligible unresolved reservations/partial tails using section 4.4.
4. Run the durability-confirmation pass: re-force recovery-path segments in order, sync segment names, re-force the authoritative Checkpoint and Manifest, and sync their directories.
5. Reconstruct Current State and rebuild indexes from the authoritative Checkpoint plus subsequent committed records.
6. Permit writes only after repair and confirmation succeed.

On an ambiguous force or publication failure, the current handle is terminally poisoned. Existing snapshots/read-only inspection may finish; close performs no durable writes and retains the lease until active transactions end. A valid Commit Record found on reopen is committed even if the caller previously received an error; a valid Abort Record is terminal; valid BEGIN with mutations but no terminal is durably aborted. Reopen performs read-only classification, eligible repair, and durability confirmation before activation under [Unknown Outcome and Recovery Protocol](../../.scratch/ozimdb-mvp/issues/22-unknown-outcome-recovery-protocol.md).

## 5. Boundary matrix

Legend:

- **Prefix** means the last valid committed transaction visible after recovery.
- **Old/new** means either complete authoritative generation may survive, but both must reconstruct the same committed Current State.
- **Pending** links to a decision ticket; the test requirement exists, but its expected policy outcome must not be invented.

### 5.1 Creation and genesis publication

| ID | Boundary | Required injection | Expected outcome and assertions |
|---|---|---|---|
| CR-01 | Durability Profile probe | BEFORE/AFTER/CRASH at probe file create, write, force, move, and directory sync | Static preflight precedes side effects; the real probe runs under the Directory Lease before genesis. Failure leaves no authoritative artifacts; only recognized probe/LOCK residue may be retried. |
| CR-02 | Directory and Directory Lease acquisition | Create/open/lock failure, timeout, same-JVM overlap, crash after acquisition | No successful open without a live lease. `LOCK` existence is not ownership. |
| CR-03 | `LOCK` metadata initialization | Partial/full write and force failures | Fail closed; no writes accepted. Metadata inconsistency is a verification warning, never an ownership token. |
| CR-04 | Genesis checkpoint temporary write/force | Partial/full write, BEFORE/AFTER force | Creation fails; no initial Manifest may reference an invalid checkpoint. |
| CR-05 | Genesis checkpoint rename and checkpoint-directory sync | BEFORE/AFTER move and sync | Old/no authoritative Manifest; orphan generation may remain and is ignored. |
| CR-06 | Initial Manifest temporary write/force | Partial/full write and force failures | No successful creation; genesis checkpoint alone is not a valid database. |
| CR-07 | Initial Manifest replacement and database-directory sync | BEFORE/AFTER move and sync | Only a complete forced genesis pair may be accepted; ambiguous publication fails closed. |
| CR-08 | Crash after complete durable genesis but before open returns | CRASH | Next open recovers the valid empty genesis without recreating identity. Partial/invalid genesis fails `CREATION_INCOMPLETE`; only empty/recognized probe-or-`LOCK` residue is retryable. |
| CR-09 | Path classification and parent sync | Missing parent, empty/nonempty directory, unrelated file, non-directory, final symlink, symlinked ancestor | Only an existing real parent is accepted; create/sync only the final directory; initialize empty directories; reject unrelated files/final symlinks; reopen valid databases. |

### 5.2 Mutation append and commit

| ID | Boundary | Required injection | Expected outcome and assertions |
|---|---|---|---|
| TX-00 | BEGIN reservation write/force | Zero/partial/full write; BEFORE/AFTER force; crash; rotation | No transaction/ID is exposed before a known force. Partial BEGIN may be truncated only when no complete reservation exists; ambiguous force poisons writes; durable BEGIN is retained and later terminated. |
| TX-01 | Writer acquisition and overlay staging | Memory failure before durable append | No transaction is returned; any already-durable BEGIN remains reserved and must be aborted. |
| TX-02 | Mutation frame write | Zero/partial/full write; AFTER exception | No Commit Record means no visible mutations. BEGIN and complete frames are retained; only partial bytes are truncated before forced recovery ABORT. |
| TX-03 | Pre-commit force of every mutation-bearing segment | BEFORE/AFTER/CRASH for each segment | Commit must not be written or reported successful before all required forces succeed. Ambiguous force poisons writes. |
| TX-04 | Commit Record write | Zero/partial/full write; AFTER exception | A short final Commit Record is an uncommitted tail; a full-length bad-CRC Commit Record is fatal; a valid complete Commit Record is reconciled according to durability. |
| TX-05 | Final Commit Record force | BEFORE/AFTER/CRASH | No success or Current State publication before a known successful force. Ambiguous outcome poisons writes. |
| TX-06 | Current State publication | BEFORE/AFTER/CRASH | Readers see either the complete old state or complete new state, never partial mutations. Crash after durable commit still recovers the commit. |
| TX-07 | Success return and writer release | Failure/crash after durable publication | Caller may observe an error despite a durable commit; reconciliation must not duplicate or roll back the commit. |
| TX-08 | Explicit rollback | Failure/crash before, during, and after ABORT append/force | BEGIN remains durable; one reason-1 ABORT with zero/retained mutation count/digest is forced. No mutation applies; ambiguous ABORT poisons writes; no caller rollback after COMMIT append begins. |
| TX-09 | Empty transaction | Attempt commit with no net mutation after BEGIN | Rejected with `EMPTY_TRANSACTION` and resolved by forced reason-1 ABORT using count 0 and SHA-256(empty); no empty Commit Record. |
| TX-10 | Mutation ordering and binding | Reorder metadata/OIDs; remove or replace a valid-CRC mutation; wrong count/digest; missing/duplicate BEGIN | Fatal corruption; COMMIT/ABORT bind the exact ordered mutation frames including CRCs, excluding BEGIN. |

### 5.3 Segment creation, sealing, and spanning transactions

| ID | Boundary | Required injection | Expected outcome and assertions |
|---|---|---|---|
| RT-01 | Exact-fit active segment | Record exactly fills remaining bytes; next record triggers rotation | No split; rotation occurs before the next non-fitting record. |
| RT-02 | New segment create/header write | BEFORE/AFTER create; zero/partial/full header write | No dependent BEGIN, mutation, or commit. Gaps, duplicates, invalid headers, and bad links are fatal. |
| RT-03 | New segment force | BEFORE/AFTER/CRASH | No BEGIN, mutation, or commit may depend on the name or contents before a successful force. |
| RT-04 | New segment directory sync | BEFORE/AFTER/CRASH | No dependent record before success; durable image may show old or new segment, never an invalid committed dependency. |
| RT-05 | Resume append after rotation | Crash/failure between durable segment creation and first record | Empty valid active segment is recoverable; sealed segments remain immutable. |
| RT-06 | Oversized record | Record larger than configured segment size; frame at and above configured maximum | One record may occupy an empty oversized segment; records never split; configured maximum/overflow fails closed before allocation. |
| RT-07 | Multiple rotations and committed spanning transaction | Fault at every participating segment and commit force | Every mutation-bearing segment is forced before Commit Record append; final segment is forced again after commit. |
| RT-08 | Failed or ambiguous rotation retry | Failure after a higher segment becomes visible | Adopt a complete valid empty segment and confirm it; recreate an absent next sequence only when no durable record depends on it; partial header/gap/duplicate/bad link is fatal; never delete or rename segments. |

### 5.4 Simple and spanning aborted tails

| ID | Boundary | Required injection | Expected outcome and assertions |
|---|---|---|---|
| TL-01 | Clean EOF with no unresolved BEGIN | No fault | Recovery continues at the exact terminal boundary. EOF after BEGIN without COMMIT/ABORT is not clean and requires repair. |
| TL-02 | Complete valid mutations without terminal in active segment | Crash/failure at TX-04 BEFORE | Retain BEGIN and complete frames; append forced reason-2 ABORT with retained count/digest; no mutation applies. |
| TL-03 | Short incomplete mutation, COMMIT, or ABORT after BEGIN at final active EOF | Truncate fixture at every byte boundary | Recoverable Crash Tail warning; truncate only partial bytes, retain BEGIN/complete frames, and force terminal repair. |
| TL-04 | Full-length bad-CRC BEGIN, mutation, COMMIT, or ABORT at final EOF | Corrupt any byte, including CRC | Fatal `CRC_MISMATCH`; never truncate or downgrade to warning. |
| TL-05 | Incomplete active fragment after BEGIN/mutations in sealed segments | Spanning transaction plus partial active frame | Preserve BEGIN and sealed complete records; remove only active partial bytes; append forced recovery ABORT before later commits. |
| TL-06 | Abort Record append/force | Partial/full write; BEFORE/AFTER force; rotation if required | Complete valid ABORT is terminal; partial ABORT is truncated/reconstructed; no later commit precedes one complete forced ABORT. Chain Head unchanged. |
| TL-07 | Tail truncate and force | BEFORE/AFTER/CRASH at truncate and force | BEGIN survives every permitted image; old or truncated partial-tail EOF converges to the same reserved ID and committed prefix. |
| TL-08 | Transaction-ID consumption after tail repair | Crash again after truncation and before the next commit | ID cannot be reused because forced BEGIN survives; recovery appends exactly one ABORT. |

### 5.5 Checkpoint and Manifest publication

| ID | Boundary | Required injection | Expected outcome and assertions |
|---|---|---|---|
| CP-01 | Snapshot capture at transaction `N` | Reader pinned; writer active; crash during capture | Capture waits for a transaction terminal under the writer position, freezes `N`/`H`/timestamp/sequence/signer, then releases the writer before I/O; no partial snapshot is authoritative and pinned readers remain valid. |
| CP-02 | Temporary checkpoint write | Zero/partial/full writes across header, blocks, digest, signature | Old Manifest remains authoritative; temporary file is ignored. |
| CP-03 | Temporary checkpoint force/close | BEFORE/AFTER/CRASH | No rename or Manifest dependency before a known successful force. |
| CP-04 | Checkpoint atomic move | BEFORE/AFTER/CRASH | A complete valid directory-synced final generation is retained and eligible for Offline History even if unreferenced; conflicting existing bytes are fatal. No copy/delete/overwrite fallback. |
| CP-05 | Checkpoint-directory sync | BEFORE/AFTER/CRASH | No new Manifest may depend on the generation before a known successful barrier. |
| CP-06 | Temporary Manifest write/force | Partial/full write; BEFORE/AFTER force | Old Manifest remains authoritative; no partial Manifest is accepted. |
| CP-07 | Manifest atomic replacement | BEFORE/AFTER/CRASH | Old or new complete Manifest may survive; both reference durable valid checkpoints. Ambiguous outcome poisons writes. |
| CP-08 | Database-directory sync | BEFORE/AFTER/CRASH | Old/new outcome is acceptable only if each complete Manifest is valid and reconstructs the same Current State. |
| CP-09 | Publication return and pinned readers | Failure/crash after durable publication | Checkpoint never invalidates pinned Read Snapshots or exposes partial Current State. |
| CP-10 | Retry with existing generation/temp name | Crash then retry publication | Temps are ignored; identical existing final bytes may be adopted/confirmed; conflicting finals are fatal; ambiguous publication poisons for close/reopen; known pre-Manifest failure gets one immediate retry. |
| CP-11 | Single-flight and later commits | Concurrent triggers; commit after capture | At most one publication is in flight; one dirty follow-up only if state advanced; later commits replay after the captured checkpoint; no out-of-order Manifest replacement. |
| CP-12 | Frozen timestamp and signer | Signer changes or retry after capture | Checkpoint/Manifest timestamps match capture; one signer identity is pinned for both signatures; mixed-key or changed-byte retry fails. |

### 5.6 Close, lease, and process death

| ID | Boundary | Required injection | Expected outcome and assertions |
|---|---|---|---|
| LS-01 | Close with active read/write transaction | Attempt close | Refused with `ACTIVE_TRANSACTIONS`; lease retained; transactions/snapshots remain valid; idle Sessions are invalidated only after work ends. |
| LS-02 | Normal lease release | No fault | Dedicated channel closed, lease invalid/released, fair lock released last, `LOCK` retained; concurrent close callers share one cleaner. |
| LS-03 | Process death while holding lease | Subprocess kill at transaction/checkpoint boundaries | OS lease released by process death; `LOCK` remains; next process can acquire. |
| LS-04 | Stale or inconsistent `LOCK` | Leave file after crash; corrupt diagnostic metadata | Live lease, not file existence or metadata, determines ownership; metadata mismatch is a warning. |
| LS-05 | Competing owner | Child JVM holds lease; parent attempts acquisition; timeout/interruption | Second owner excluded; same-JVM overlap normalized to the public already-owned outcome. |
| LS-06 | Unlock/close exception | BEFORE/AFTER unlock and channel close | Mark `CLOSED` only after channel close/invalid lease/fair-lock release are observed; post-effect exceptions count as cleanup success; otherwise `CLOSE_FAILED` and idempotent cleanup retry while `CLOSING`. |
| LS-07 | Lock-file retention | Inspect directory after every close/crash path | `LOCK` is never deleted by normal close or recovery. |
| LS-08 | Close-time ABORT failure | Definitive and ambiguous ABORT failure during uncommitted transaction close | Transaction logically closes without duplicate ABORT; definitive failure moves Database to close/reopen-only `FAILED`; ambiguity poisons; neither permits caller retry. |
| LS-09 | Failed-open cleanup | Open failure plus ambiguous unlock/channel close | Best-effort cleanup, `CLOSE_FAILED` with context, no handle, no internal retry; later explicit open probes actual ownership. |
| LS-10 | Close with in-flight checkpoint publication and no active transaction | Attempt close | Stop new triggers, join publication to terminal/stopped state, then release resources; no `ACTIVE_TRANSACTIONS` error solely for checkpoint I/O. |

### 5.7 Unknown outcome and reconciliation

| ID | Boundary | Required injection | Expected outcome and assertions |
|---|---|---|---|
| RC-01 | Ambiguous commit force with valid durable Commit Record | AFTER force exception, then close/reopen | Commit is promoted even though caller received an error; no duplicate transaction or mutation. |
| RC-02 | Ambiguous commit force without valid Commit Record | BEFORE force exception or crash image without commit | Retain BEGIN/complete mutations and append forced recovery ABORT; no partial Current State; repair precedes appends. |
| RC-03 | Poisoned write/read behavior | Attempt new session/transaction, mutation, commit/rollback, checkpoint, and read-only inspection after ambiguous outcome | Existing snapshots and read-only inspection of an already-open WriteTransaction remain usable; all new/state-changing operations fail `TRANSACTION_POISONED` with original context. |
| RC-04 | Lease and repair transition | Fault while closing, reopening, truncating, or appending Abort Record | Lease remains held until close; poisoned close performs no durable write; reopen performs read-only classification, eligible repair, then durability confirmation before activation. |
| RC-05 | Crash during tail repair | Crash at each truncate/force/abort boundary | Recovery is repeatable; no later commit is accepted before durable repair; corruption is never silently skipped. |
| RC-06 | Post-reconciliation high-water marks | BEGIN/commit/abort mix followed by restart | No durable BEGIN, commit, or abort ID is reused; committed OIDs never recycled; aborted-only OID reuse is permitted but not required. |
| RC-07 | No poison record | Inspect Mutation Log after ambiguity | No special poison record is written; BEGIN/COMMIT/ABORT are ordinary durable records. |
| RC-08 | Ambiguous BEGIN force | AFTER force exception with/without durable BEGIN | No transaction returned; writes poisoned. Durable BEGIN is retained and recovery-aborted; reuse only when no BEGIN survived and ID was never exposed. |
| RC-09 | Durability confirmation | Fail/crash at each recovery-path segment force, segment-name sync, Checkpoint force/sync, and Manifest force/sync | Open returns no handle until all confirmation barriers succeed; a later open repeats idempotently; no writes activate early. |

## 6. Corruption and torn-tail matrix

| ID | Fixture | Required outcome |
|---|---|---|
| CO-01 | Short incomplete uncommitted frame at final active EOF after BEGIN | Recoverable `RECOVERABLE_CRASH_TAIL`; retain BEGIN/complete frames, truncate partial bytes, and force one recovery Abort Record. |
| CO-02 | Short/incomplete frame followed by later records | Fatal `TRANSACTION_BOUNDARY_ERROR`; interior corruption. |
| CO-03 | Complete frame with invalid, impossible, oversized, or overflowing length | Fatal `INVALID_FRAME`/`INVALID_FIELD`; not tail-repair eligible. |
| CO-04 | Full-length bad-CRC BEGIN, mutation, COMMIT, or ABORT, including EOF | Fatal `CRC_MISMATCH` in every Integrity Mode. |
| CO-05 | Complete valid mutations without terminal at EOF after BEGIN | Retain BEGIN/frames and append forced recovery ABORT; no mutation applies, regardless of segment layout. |
| CO-06 | Missing, duplicate, reordered, or count-mismatched bound mutations | Fatal count/digest mismatch. |
| CO-07 | Bad mutation digest, previous Chain Head, computed head, or Manifest head | Fatal digest/chain mismatch; aborts and checkpoints do not advance the chain. |
| CO-08 | Bad/missing signed commit, checkpoint, or Manifest signature; bad Key ID/fingerprint | Fatal signature/trust error in signed mode; never downgrade. |
| CO-09 | Nonzero chain/signature fields where forbidden | Fatal mode/format mismatch. `NONE` still requires the mutation digest and checkpoint SHA-256. |
| CO-10 | Segment gap, duplicate sequence, bad previous link, or filename/header sequence mismatch | Fatal sequence/link mismatch; no skip, selection, or rename repair. |
| CO-11 | Database UUID or Integrity Mode mismatch across artifacts | Fatal identity/metadata mismatch. |
| CO-12 | Invalid referenced Manifest or Checkpoint: structure, CRC, SHA-256, signature, counts, `transaction_high_water < transaction_id`, length/hash binding, or missing artifact | Fatal; no fallback to another Checkpoint Generation. |
| CO-13 | Temporary or unreferenced final checkpoint artifacts, even if internally unusable | Ignored and retained; unreferenced generations listed where applicable. |
| CO-14 | Unknown core record or unknown major version | Fatal. Only same-major optional records with flag bit 0 are skippable. |
| CO-15 | `LOCK` metadata inconsistency | Warning `LOCK_METADATA_MISMATCH`; live OS lease remains authoritative. |
| CO-16 | Environmental read/provider failure during verification | `UNVERIFIABLE`/`IO_ERROR`, not fabricated corruption or success. |
| CO-17 | Trailing zero/preallocated region | Invalid record, not automatically a crash tail; version 1 must not preallocate log length. |
| CO-18 | Unresolved transaction followed by a later Commit Record without repair | Fatal interior corruption. |
| CO-19 | Unknown/mismatched PV1, SchemaType, IRValue, temporal, or index tags; nonzero reserved fields; trailing bytes; invalid UTF-8/scalar/temporal/decimal/NaN forms; descriptor/value/adapter mismatch | Fatal structured corruption; no partial decode or semantic fallback. |
| CO-20 | Noncanonical/unsorted/duplicate set, map, descriptor, index, object, or checkpoint chunk data; count/high-water/block-order mismatch; oversized single checkpoint entry | Fatal structured corruption; no silent repair, truncation, or repartitioning. |

Verification stops at the first failure in the prescribed order and reports artifact, byte offset, record/block type, transaction ID when known, and expected/actual values.

## 7. Required cross-product

Use the full applicable cross-product, not pairwise sampling.

| Dimension | Required values |
|---|---|
| Integrity Mode | `NONE`, `HASH_CHAIN`, `SIGNED_HASH_CHAIN` for every durable boundary and corruption fixture. |
| Transaction shape | BEGIN-only/partial BEGIN; empty reserved transaction; same-segment single/multiple mutations; metadata plus object mutations; rotation before BEGIN/mutation/Commit Record; oversized record; multiple rotations; committed spanning transaction; simple/spanning uncommitted tail; explicit rollback; partial ABORT retry. |
| Checkpoint state | Genesis authoritative; non-genesis authoritative with post-checkpoint Mutation Log; every in-flight publication boundary; old/new Manifest outcomes; temporary/unreferenced artifacts; corrupt referenced artifacts. |
| Segment state | Ample active capacity; exact fit; new name not yet durable; active plus one/multiple sealed segments; oversized segment; gap/duplicate/bad-link fixtures. |
| Reader state | No readers; reader pinned before commit; reader pinned across checkpoint publication; active reader during close. |
| Lease state | Free; held by same JVM; held by child JVM; stale `LOCK`; release failure before/after effect. |

### Permitted reductions

- Physical truncation offsets within one short frame share an outcome class, but each test still asserts the exact repaired EOF.
- `length - 1` and full-length `length` are never equivalent.
- Process-crash tests with live readers are recovery-equivalent to tests without readers because JVM death destroys all pinned snapshots.
- A reader that closes before the fault is equivalent to no reader.
- The three Integrity Modes share I/O ordering but are not test-equivalent because their validation outcomes differ.
- Genesis is the transaction-`0` Checkpoint specialization and still needs separate signature and artifact assertions.
- Old- and new-Manifest outcomes are logically state-equivalent but need different artifact and replay-path assertions.
- Normal open validates the authoritative checkpoint and current recovery path; full-history corruption checks belong to explicit `verify` and State Restore.

## 8. Recovery assertions

Every recovery test asserts all applicable items:

### Committed prefix and Current State

- The recovered prefix is exactly the authoritative Checkpoint plus fully validated commits through the last valid Commit Record.
- No aborted, partial, or ambiguous transaction is partially visible.
- Genesis reconstruction is the empty Current State at transaction `0`.
- Old- and new-Manifest checkpoint outcomes reconstruct identical logical state.
- Existing pinned snapshots remain at their original transaction; new snapshots see only published or reconciled commits.

### Identities and high-water marks

- `checkpoint.header_length` is 112 and the fixed header includes `index_high_water`; header CRC and signed-mode signature cover it.
- `checkpoint.transaction_id` is the latest committed state; `checkpoint.transaction_high_water >= transaction_id` and may include later BEGIN/ABORT reservations.
- Active segment and allocator high-water state are derived from the authoritative Checkpoint plus Mutation Log, including valid BEGIN/COMMIT/ABORT IDs.
- No transaction ID represented by a durable BEGIN, Commit Record, or Abort Record is reused.
- Transaction-ID durability follows [Aborted Transaction ID Durability](../../.scratch/ozimdb-mvp/issues/21-aborted-transaction-id-durability.md).
- OID high-water advances only for committed identities and remains at least the greatest live OID.
- OIDs allocated only inside an aborted transaction may be reused; existing committed OIDs are never recycled.
- Index high-water is the greatest committed IndexId ever defined, never decreases on drop, and survives checkpoint/reopen/restore; aborted provisional IndexIds may be reused.

### Abort and integrity state

- No aborted mutation, schema change, or index change is applied.
- Every recovery Abort Record has reason `2`, correct transaction ID/count/digest, is durable, and exactly one terminal COMMIT/ABORT follows every BEGIN before later transactions.
- Aborts and checkpoints do not advance the Chain Head.
- Commit digest validation applies in every mode; chain validation in chained modes; signature and key-identity validation in signed mode.

### Indexes and snapshots

- Indexes with available executable semantics are rebuilt from authoritative recovered Current State; structurally valid definitions with unavailable semantics remain internally pending/unusable without partial derived state.
- Indexed queries and scan fallback return identical snapshot-consistent results whenever predicate semantics are evaluable; missing migration/tokenizer semantics still fail under the normal schema/query rules.
- No index state from an aborted transaction survives.
- Checkpoint failure never invalidates a pinned Read Snapshot.

### Lease and poison state

- A second JVM cannot acquire the live lease while the first holds it.
- Stale or inconsistent `LOCK` metadata does not imply ownership.
- Normal close with active transactions refuses and retains the lease.
- Process death releases the live OS lease but leaves `LOCK`.
- Ambiguous force/publication terminally poisons the handle; existing snapshots/read-only inspection may finish, but new/state-changing operations fail `TRANSACTION_POISONED`.
- The lease remains held until close, and poisoned close performs no durable write.
- Required tail repair and the durability-confirmation pass complete before the first subsequent append or write activation.

## 9. Evidence record and execution layers

The implementation index of this matrix — which production class owns each
boundary, which acceptance suite proves it, and which Integrity Modes it runs
in — is [the crash matrix coverage index](crash-matrix-coverage.md).

Each executed case retains:

- Case ID and source matrix row.
- Integrity Mode, transaction shape, segment/checkpoint/reader/lease variant.
- Injection event, mode, byte offset, and visible/durable images.
- Ordered durable-operation log.
- Caller exception or success, poison state, and permitted subsequent operations.
- Recovered committed prefix, transaction/OID/index high-water marks, artifact inventory, state digest, pending-index disposition, and index/query equivalence result.
- Verification Report and first failure location when applicable.
- JDK, OS, filesystem, Durability Profile, and Git commit.

The required execution layers are distinct:

1. **Deterministic fault-injection tests:** every applicable matrix cell.
2. **Subprocess lease tests:** contention, timeout, interruption, same-JVM overlap, process kill, stale `LOCK`, and reacquisition.
3. **Qualified real-platform tests:** each claimed runtime/filesystem/device, including repeated real power-cut or VM-snapshot trials where claimed. A killed JVM does not prove power-loss durability.

## 10. Policy-pending cells

No policy-pending cells remain in this matrix. Creation, close, checkpoint, unknown-outcome, and aborted-ID outcomes are defined by their resolved tickets.

## 11. Completion criteria

The crash matrix is complete when:

- Every applicable deterministic cell passes from a clean build in every required Integrity Mode.
- Every pending cell is linked to a resolved follow-up decision and updated with its chosen expected outcome.
- Subprocess lease tests pass.
- Claimed platforms have separate qualified real-storage evidence; unsupported platforms are reported explicitly.
- No test accepts silent repair, fallback copying/deletion, partial Current State, transaction-ID reuse prohibited by contract, or deletion of `LOCK`.

These criteria feed the Durable Core and Hardening gates in [Milestone Acceptance Gates](../../.scratch/ozimdb-mvp/issues/14-milestone-acceptance-gates.md).
