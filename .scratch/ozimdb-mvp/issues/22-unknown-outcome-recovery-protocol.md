# Unknown Outcome and Recovery Protocol

Type: grilling
Status: resolved
Blocked by: 01, 04, 11, 21

## Question

What exact poison and reconciliation protocol governs ambiguous BEGIN/COMMIT/ABORT writes, file forces, truncation, segment rotation, and publication: which reads and writes remain allowed, when is the Directory Lease retained or released, how is read-only reconciliation distinguished from mutating repair, how are valid BEGIN/COMMIT/ABORT terminals recognized, and what retry and idempotency rules apply before appends resume?

## Answer

Accepted by Bruno on 2026-11-26.

### State model

The protocol separates lifecycle, durability, and recovery phase:

| State | Meaning | Allowed | Forbidden |
|---|---|---|---|
| `NORMAL` | Open, lease owned, recovery confirmed, Current State active | Sessions, reads, serialized writes, checkpoint activity subject to Checkpoint Publication Concurrency and Retry, close | Writes without durable BEGIN; publication before final force; close with active transactions |
| `POISONED` | A durable operation may have taken effect | Existing ReadTransactions; read-only `get`/`query` on an already-open WriteTransaction; transaction/session close; Database close after transactions end | New sessions or transactions; mutations; catalog changes; commit/rollback; checkpoints; any durable close write |
| `CLOSING` | Close requested with no active transactions | Resource cleanup and lease release | New transactions; releasing the lease while transactions are active; deleting `LOCK` |
| `RECOVERY_VALIDATING` | Open has acquired the lease and is classifying durable state | Read-only artifact validation and repair planning | Truncate, append, rotate, force, sync, delete, rename, or publish |
| `RECOVERY_REPAIRING` | Validation found an eligible unresolved reservation/tail | Lease-protected truncate/force/ABORT/rotation for that tail | User writes; modifying sealed segments; repairing definitive corruption |
| `RECOVERY_CONFIRMING` | Repair is complete or no repair was needed | Re-force/re-sync confirmation barriers | User writes or publication before confirmation succeeds |
| `FAILED` | Definitive corruption, unsupported capability, or unrecoverable I/O | Cleanup and later explicit reopen | Silent repair, writes, fallback checkpoint, copy/delete publication |
| `CLOSED` | Known successful close | Idempotent resource cleanup where applicable | Reads, writes, lease-dependent work |

`OPENING`/creation precedes recovery validation. Active-transaction count and lease ownership are orthogonal guards, not inferred from the durability state.

### Entering poison

An ambiguous write, force, truncation, atomic move, directory sync, or publication outcome enters `POISONED`.

- No special poison record is written.
- The current handle never returns to `NORMAL`.
- The Directory Lease remains held for the entire poisoned lifetime.
- Existing pinned ReadTransactions remain valid and may finish.
- An already-open WriteTransaction may perform read-only `get`/`query` inspection of its private Write Overlay.
- Every new session/transaction and every state-changing operation fails with `TRANSACTION_POISONED`.
- Blocked-operation exceptions retain the original ambiguous operation, artifact, transaction ID, and cause as immutable context.

### Close while poisoned

- Active ReadTransactions must close normally.
- An existing WriteTransaction may close, but close performs no BEGIN, COMMIT, ABORT, retry, truncate, force, or directory sync.
- Session close performs no durable write.
- Any in-flight checkpoint publisher is stopped before Manifest replacement when possible and joined before resource/lease release.
- Database close releases the lease only after all transactions and publisher work end.
- `LOCK` is retained.
- All unresolved durable outcomes are left for the next open.

A definitive close-time ABORT failure logically closes the transaction, reports `ROLLBACK_FAILED`, and moves the Database to a close/reopen-only `FAILED` state; ambiguity enters `POISONED`. Neither permits caller retry. Exact lease-release completion and `CLOSE_FAILED` cleanup proof are defined by [Database Creation and Close Failure Semantics](24-creation-and-close-failure-semantics.md).

### Reopen: validation and classification

Open acquires the in-process lock and live OS Directory Lease before authoritative work.

`RECOVERY_VALIDATING` is strictly read-only and performs:

1. Configuration and durability-capability validation.
2. Authoritative Manifest validation: structure, CRC, signature where applicable, Database UUID, Integrity Mode.
3. Referenced Checkpoint validation: structure, CRCs, SHA-256, signature, counts, high-water marks, and exact Manifest binding. No fallback to another generation.
4. Segment validation: contiguous sequences, valid headers/previous links, and filename/header agreement.
5. Recovery-path scan: BEGIN/mutation/terminal ordering, commit count/digest, chain/signature checks.
6. Tail classification and deterministic repair planning.

Normal open validates the authoritative recovery path, not all retained history. Full-history verification remains an Offline History operation.

### Terminal recognition

A terminal is valid only after complete boundary and integrity validation, not merely CRC readback.

- Valid BEGIN + valid COMMIT: committed; COMMIT wins even if the caller received an error.
- Valid BEGIN + valid ABORT: aborted; ABORT is terminal and is not duplicated.
- Valid BEGIN with no terminal: unresolved reservation; repair appends reason-2 ABORT.
- Short partial BEGIN at final EOF: no complete reservation existed and no transaction could have been returned; truncate it and permit candidate reuse.
- Short partial mutation, COMMIT, or ABORT after BEGIN at final active EOF: recoverable Crash Tail; retain BEGIN/complete mutations, truncate only partial bytes, force, and append reason-2 ABORT.
- Full-length bad-CRC BEGIN, mutation, COMMIT, or ABORT: fatal, including EOF.
- Interior unterminated BEGIN, duplicate BEGIN/terminals, ABORT/COMMIT without BEGIN, and records after a terminal without a new valid BEGIN: fatal boundary corruption.

A partial COMMIT is therefore recoverable under the same rule as other incomplete uncommitted final frames.

### Mutating repair

For an eligible unresolved reservation:

1. Retain BEGIN and complete valid mutation frames.
2. Truncate only the incomplete final mutation/COMMIT/ABORT fragment to the last complete safe boundary.
3. Force the truncation.
4. Append ABORT reason `2` with the retained mutation count/digest.
5. Rotate first if necessary, making the new segment name durable.
6. Force ABORT.
7. Revalidate the repaired boundary.

Repair never modifies sealed segments, truncates bad-CRC records, fills gaps, renames segments, or deletes artifacts.

### Durability confirmation

Visible readback after a failed force/rename/sync does not prove durability. Before any handle returns to `NORMAL`, `RECOVERY_CONFIRMING` performs a conservative confirmation pass on every open:

1. Re-force every segment on the authoritative recovery path in ascending segment order, including the active segment. This re-establishes mutation data before terminal data.
2. Synchronize the Mutation Log directory to confirm all depended-on segment names.
3. Re-force the authoritative referenced Checkpoint.
4. Synchronize the Checkpoint directory.
5. Re-force the authoritative Manifest.
6. Synchronize the database directory.

The pass runs even when classification found no repair, because no durable poison record identifies which earlier force was ambiguous. Unreferenced checkpoint generations and temporary files are not confirmed or deleted.

If any confirmation operation fails or has an ambiguous outcome, open fails, returns no Database handle, releases resources/lease through normal failure cleanup, and leaves writes disabled. A later open repeats validation and confirmation.

### Segment rotation ambiguity

- A complete valid empty higher segment left by ambiguous creation is accepted as active and included in confirmation.
- If the next name is absent and no durable record depends on it, recovery may create that sequence and complete the normal create/force/directory-sync sequence.
- A partial/invalid header, gap, duplicate sequence, bad previous link, or missing segment containing a depended-on record is fatal.
- No segment is deleted or renamed to repair continuity.
- No dependent BEGIN, mutation, or terminal is accepted before name durability is confirmed.

### Checkpoint ambiguity

- Ambiguous Checkpoint/Manifest publication poisons writes.
- Temporary and unreferenced final checkpoint artifacts are ignored and retained.
- Whichever complete old/new Manifest is authoritative in the durable image is accepted only if its referenced Checkpoint is valid and reconstructs the same committed Current State.
- An invalid authoritative Manifest or referenced Checkpoint is fatal; there is no fallback to another generation.
- The confirmation pass re-forces/syncs the chosen Checkpoint and Manifest before activation.
- Capture concurrency and immutable-name retry remain with [Checkpoint Publication Concurrency and Retry](23-checkpoint-concurrency-and-retry.md).

### Activation

Only after validation, eligible repair, and durability confirmation succeed may the engine:

1. Reconstruct Current State from the authoritative Checkpoint plus validated commits.
2. Apply no aborted mutations.
3. Rebuild indexes whose executable semantics are available from authoritative Current State; retain structurally valid definitions as internally pending/unusable otherwise, without exposing partial derived state.
4. Derive allocator, OID, and index high-water marks, including valid BEGIN/COMMIT/ABORT and committed INDEX_DEFINE IDs.
5. Atomically activate the recovered state and return the Database handle.

Successful reopen silently applies the durable COMMIT/ABORT outcome. No public recovery report or status is added.

### Retry and idempotency

- A known pre-effect BEGIN failure returns no transaction and consumes no durable ID; a later explicit `Session.write()` may retry.
- Any mutation, COMMIT, or ABORT terminal-attempt failure requires close/reopen. Caller retry is forbidden.
- Complete valid COMMIT/ABORT is never duplicated.
- Partial COMMIT is truncated and resolved with recovery ABORT; partial ABORT is truncated and reconstructed deterministically for the same reserved ID.
- Each open attempts recovery once. It does not loop internally on ambiguous repair/confirmation.
- A process crash during validation, repair, or confirmation leaves the next open to repeat the same idempotent sequence.
- No automatic retry, blind append, or transaction-ID reuse occurs.

### Error taxonomy

- `UNKNOWN_PUBLICATION_OUTCOME`: any ambiguous durable write/force/truncate/move/sync outcome.
- `COMMIT_FAILED`: definitive commit failure with no ambiguous durable effect.
- `ROLLBACK_FAILED`: definitive explicit-abort failure with no ambiguous durable effect.
- `TRANSACTION_POISONED`: every later blocked operation on a poisoned handle.
- `PUBLICATION_FAILED`: definitive checkpoint/Manifest publication failure.
- `IO_ERROR`: environmental I/O that prevents validation/repair/confirmation.
- `CORRUPTION_DETECTED`: definitive corruption or boundary failure.

Detailed `VerificationIssueCode` values remain report-schema codes; live exceptions use the core taxonomy plus structured context.

### Public API

No public `reconcile`, `status`, lifecycle-state, or recovery-report type is added. Recovery remains internal to `Database.open`. Existing exception types and structured context are sufficient.

### Crash-matrix consequences

- RC-03/RC-04/RC-08 and RT-08 now have defined outcomes.
- Add tests for read-only classification making no source changes, durability-confirmation barriers, crash during confirmation, partial COMMIT repair, valid empty rotated segments, and no duplicate terminals.
- Offline History remains read-only and is not a durability-confirmation mechanism.
