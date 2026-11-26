# Checkpoint Publication Concurrency and Retry

Type: grilling
Status: resolved
Blocked by: 04, 09, 11, 21, 22

## Question

May checkpoint capture and publication overlap with commits or active TRANSACTION_BEGIN/ABORT reservations, how are committed transaction_id and allocator transaction_high_water captured and serialized, what happens to pinned Read Snapshots and concurrent checkpoint requests, how do ambiguous publication poison and reopen durability confirmation apply, and how are retries handled when an immutable Checkpoint Generation name or temporary artifact already exists?

## Answer

Accepted by Bruno on 2026-11-26.

### Trigger and API

Checkpoint triggering is internal/automatic in the MVP. No public `Database.checkpoint`, asynchronous checkpoint, cancellation, or result API is added. Deterministic benchmark/test-support controls may request checkpoints without becoming consumer API.

The initial automatic cadence is every 10,000 committed transactions. Cadence is internal/test-support configuration, not a public builder option or a benchmark-derived product default.

### Capture boundary

Checkpoint capture briefly acquires the serialized writer position between transaction terminals. No write transaction is active during capture.

Capture freezes one immutable unit containing:

- Current State at committed `transaction_id = N`.
- Chain Head after commit `N`.
- Allocator `transaction_high_water = H`, with `H >= N`.
- OID high-water mark.
- Index high-water mark.
- Schema and Index Catalogs visible at the cut.
- Checkpoint Generation sequence.
- Checkpoint timestamp.
- Active signer identity in signed mode.

The writer position is released before checkpoint encoding/file I/O. Commits, BEGIN, and ABORT may continue after capture. Their records remain in the Mutation Log and are replayed after the older checkpoint.

Pinned Read Snapshots remain valid and unchanged throughout capture and publication.

### Single-flight state machine

At most one checkpoint publication is in flight per Database:

```text
IDLE
  -> CAPTURING
  -> CAPTURED
  -> CHECKPOINT_TEMP_WRITE
  -> CHECKPOINT_TEMP_FORCE
  -> CHECKPOINT_MOVE
  -> CHECKPOINT_DIR_SYNC
  -> MANIFEST_TEMP_WRITE
  -> MANIFEST_TEMP_FORCE
  -> MANIFEST_REPLACE
  -> DATABASE_DIR_SYNC
  -> PUBLISHED
  -> IDLE
```

Additional triggers during publication do not alter frozen bytes. They set at most one dirty flag. One follow-up checkpoint is scheduled after publication only if Current State advanced; otherwise the flag is cleared.

An older capture can never replace a newer Manifest because publication is single-flight and ordered.

### Generation, timestamp, and signatures

- Allocate the next sequence before encoding: one greater than the highest existing final Checkpoint Generation sequence, including unreferenced generations.
- Sequences strictly increase and may have gaps. Overflow fails closed.
- Never reuse a final generation name.
- Freeze the checkpoint timestamp at capture and copy it exactly into the Manifest checkpoint timestamp.
- Freeze deterministic checkpoint bytes and signatures before publication I/O.
- Pin one active signer identity for both Checkpoint and Manifest signatures. If that identity becomes unavailable before publication completes, publication fails; mixed-key artifacts are forbidden.
- BEGIN/ABORT reservations included in `H` do not fabricate committed state. `transaction_id` remains `N`.

### Publication ordering

The existing order is retained:

1. Write a unique same-directory temporary Checkpoint.
2. Force the temporary Checkpoint.
3. Atomically move it to its immutable final generation name.
4. Synchronize the Checkpoint directory.
5. Write a unique temporary Manifest referencing the exact generation, transaction, timestamp, length, SHA-256, Chain Head, and signature.
6. Force the temporary Manifest.
7. Atomically replace `MANIFEST`.
8. Synchronize the database directory.

No copy/delete fallback, final-generation overwrite, segment rename, or temporary-file deletion is used.

### Existing artifacts and retry

- Existing temporary files are ignored; retry uses a new UUID temporary name.
- An existing final generation with byte-identical frozen content may be adopted and confirmed.
- An existing final generation with different content is fatal immutable-name corruption.
- A known pre-effect or pre-Manifest failure leaves the old Manifest authoritative and the handle `NORMAL`.
- A known pre-Manifest failure permits at most one immediate internal retry of the same frozen generation. A second failure reports `PUBLICATION_FAILED` and leaves one dirty follow-up for a later trigger; it does not loop.
- Any ambiguous final-name move, directory sync, Manifest replacement, force, or publication outcome poisons the handle under Unknown Outcome and Recovery Protocol. There is no same-handle retry.
- A failed attempt never makes a durable commit appear retryable or alters commit outcome.

### Poison, close, and later commits

- If the handle becomes poisoned before Manifest replacement, the in-flight checkpoint stops before replacement. Any final Checkpoint already created is retained as unreferenced.
- If Manifest replacement was already attempted, the atomic old/new outcome is resolved by close/reopen under Unknown Outcome and Recovery Protocol.
- Poisoned close performs no new durable write and still stops/joins any in-flight publisher before releasing files or the Directory Lease.
- Normal close stops new checkpoint triggers and joins the in-flight publication to a terminal outcome before releasing the Directory Lease.
- Close does not mandate a final checkpoint.
- Commits after capture remain valid and are replayed after the published checkpoint.
- Reopen accepts whichever complete old/new Manifest is authoritative only if its referenced Checkpoint is valid and state-equivalent. The recovery-confirmation pass re-forces/syncs the chosen Checkpoint and Manifest.

### Checkpoint provenance and Offline History

Every complete valid final Checkpoint Generation whose name has been directory-synced is eligible for Offline History after full checkpoint and chain verification, even when a newer Manifest no longer references it.

Normal open still follows only the authoritative Manifest. Temporary files and invalid final generations are not eligible. Retained valid generations are listed rather than deleted; `ignoredUnpublishedCheckpoints` is limited to artifacts that are not eligible publication candidates.

This removes the ambiguity between older published checkpoints and crash orphans: a valid durable final generation can be verified and used without a separate provenance record.

### Failure semantics

- Known preparation/pre-Manifest failure: `PUBLICATION_FAILED`, handle remains `NORMAL`, bounded retry/dirty follow-up.
- Ambiguous durable publication: `UNKNOWN_PUBLICATION_OUTCOME`, handle poisoned.
- Invalid referenced Manifest/Checkpoint or conflicting immutable final: `CORRUPTION_DETECTED`/fatal open.
- Sequence overflow: fail closed before encoding.
- Signer unavailability: publication failure; no mixed-key fallback.

### Required conformance coverage

- Capture waits for active transaction terminal and records a consistent `N`/`H` cut.
- Commits during publication replay correctly after the checkpoint.
- Single-flight ordering, dirty coalescing, and no out-of-order Manifest replacement.
- Frozen timestamp, bytes, signer, and retry identity.
- Existing temp/final artifacts, generation gaps, overflow, and no-clobber behavior.
- Every publication failure/crash boundary and old/new Manifest recovery.
- Poison before replacement, poison during/after replacement, and close joining in-flight I/O.
- Pinned Read Snapshot validity.
- Offline use of older valid final generations and rejection of invalid/temporary artifacts.
