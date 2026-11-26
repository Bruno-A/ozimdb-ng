# Database Creation and Close Failure Semantics

Type: grilling
Status: resolved
Blocked by: 01, 04, 11, 12, 21, 22

## Question

After failures or crashes during directory and lease setup, genesis checkpoint and manifest publication, uncommitted-transaction ABORT, in-flight checkpoint publication, or lock release, should OZimDB fail closed and require operator cleanup, safely resume or reconcile, or expose a defined retryable lifecycle state; how does no-durable-write poisoned close interact with active outcome-unknown transactions and checkpoint joining; and when is Database close considered complete after an ambiguous ABORT, unlock, or close exception?

## Answer

Accepted by Bruno on 2026-11-26.

### Path classification

`Database.open(Path)` classifies the final path as follows:

| Path state | Behavior |
|---|---|
| Absent final directory with existing real parent | Create only the final directory, then synchronize the parent before initialization. |
| Missing parent | Fail with `INVALID_DATABASE_DIRECTORY`; parents are not created recursively. |
| Existing empty real directory | Initialize in place. |
| Existing valid OZimDB directory | Open through normal validation/recovery; never recreate genesis. |
| Existing non-directory | Fail with `INVALID_DATABASE_DIRECTORY`. |
| Final path is a symlink | Fail with `INVALID_DATABASE_DIRECTORY`. Symlinked ancestors are allowed. |
| Valid database containing unrelated non-OZimDB files | Fail with `INVALID_DATABASE_DIRECTORY`. Recognized OZimDB artifacts and retained temporary/probe files are allowed. |
| Nonempty directory with no valid authoritative Manifest/Checkpoint | Fail closed; classify recognized creation residue versus partial genesis as described below. |

Directory classification and lease acquisition must be race-safe. No initialization occurs without the in-process fair lock and live OS Directory Lease.

### Creation sequence

1. Perform static configuration, platform, Windows, crypto, signer/verifier, and Durability Profile preflight before side effects.
2. Classify the path and create only the final directory if absent and its real parent exists.
3. Synchronize the parent of a newly created database directory.
4. Acquire the in-process fair lock and dedicated OS Directory Lease.
5. Run the real filesystem capability probe under that lease, before genesis Checkpoint or Manifest publication.
6. Fix Database UUID and Integrity Mode for the creation attempt.
7. Publish the genesis Checkpoint and initial Manifest using the accepted force/name/manifest ordering.
8. Run normal validation and durability confirmation.
9. Return a Database handle only after the complete genesis pair is durable and validated.

Probe files use unique recognized temporary names. Probe or `LOCK` residue is non-authoritative and retained; OZimDB does not recursively delete a failed creation directory.

### Creation retry and partial genesis

A failed `Database.open` returns no handle. A later explicit open is a new attempt; there is no internal retry loop.

Retry is permitted only when no authoritative genesis Checkpoint or Manifest exists and the directory is empty or contains solely recognized probe/`LOCK` residue. Retry may reuse the directory but must acquire a fresh live lease and rerun classification/probe.

The following are not automatically resumable:

- Partial or invalid final genesis Checkpoint.
- Partial or invalid final Manifest.
- Conflicting immutable Checkpoint generation content.
- Missing Manifest with any mutation history.
- Any state whose creation identity, Integrity Mode, timestamp, signer, or authoritative artifacts cannot be proven.

These fail with `CREATION_INCOMPLETE` or `CORRUPTION_DETECTED` and require explicit operator cleanup after proving no live Directory Lease exists. OZimDB does not overwrite genesis, invent a replacement UUID, delete `LOCK`, or remove authoritative artifacts automatically.

A complete valid durable genesis pair is opened as an existing empty database. It is never recreated. Configuration, trust, integrity-mode, and capability mismatches fail rather than changing the existing identity.

### Close gates

`Database.close()` is idempotent and uses one shared close operation for concurrent callers.

1. Atomically fence new sessions, transactions, mutations, and checkpoint triggers.
2. If any ReadTransaction or WriteTransaction is active, refuse with `ACTIVE_TRANSACTIONS`, retain the lease, and remain usable for a later close retry.
3. Invalidate idle Sessions automatically; callers need not close them individually.
4. Stop new checkpoint triggers.
5. Join any in-flight checkpoint publication to a terminal/stopped state before releasing files or the Directory Lease.
6. Do not create a final checkpoint merely for close.
7. Close the dedicated lock channel, invalidate/release the OS Directory Lease, release the in-process fair lock last, and retain `LOCK`.

Concurrent close callers elect one cleaner. Other callers wait for its terminal result and then return idempotently.

### Normal uncommitted transaction close

Normal `WriteTransaction.close()` appends and forces ABORT reason `1` for its durable BEGIN.

- Success: the transaction is logically closed and its ID remains consumed.
- Definitive ABORT failure: throw `ROLLBACK_FAILED`, logically close the transaction so it cannot deadlock Database close, and move the Database to a close/reopen-only `FAILED` state. No caller retry or later transaction is allowed on that handle.
- Ambiguous ABORT failure: throw `UNKNOWN_PUBLICATION_OUTCOME`, logically close the transaction, and enter `POISONED`.
- Repeated transaction close performs no second ABORT.

A failed normal close-time ABORT therefore never leaves an active transaction permanently blocking the path to reopen recovery.

### Poisoned close

Poisoned close follows Unknown Outcome and Recovery Protocol:

- Existing ReadTransactions close normally.
- An outcome-unknown WriteTransaction may perform read-only inspection, then close without BEGIN, COMMIT, ABORT, retry, truncate, force, or directory sync.
- Session close performs no durable write.
- Any in-flight checkpoint publisher is stopped before Manifest replacement when possible and joined before resource/lease release. If replacement was already attempted, reopen resolves the old/new outcome.
- Database close releases the lease only after all transactions and publisher work are terminal.
- `LOCK` is retained.
- Durable transaction/checkpoint outcomes remain unresolved until reopen.

### Close completion and retry

A Database is `CLOSED` only when:

1. No ReadTransaction or WriteTransaction remains active.
2. No checkpoint publisher is in flight.
3. New work is fenced off.
4. The dedicated lock channel is closed and its lease is invalid/released.
5. The in-process fair lock is released.
6. `LOCK` remains present.

Close completion is based on observed resource state, not merely on whether an exception was thrown:

- A channel-close or unlock exception with observed closed channel/invalid lock is successful cleanup.
- A `ClosedChannelException` during release after the channel is already closed is not a close failure.
- If the channel remains open or lease/resource state cannot be proven, close fails with `CLOSE_FAILED`, the handle is not `CLOSED`, and the fair lock is retained if ownership remains possible.
- While still `CLOSING`, callers may retry idempotent resource cleanup. Retry performs no database write.
- After known `CLOSED`, repeated close is a no-op and later database operations fail with `DATABASE_CLOSED`.

### Failed-open cleanup

If `Database.open` fails and lease/channel cleanup is also ambiguous:

1. Perform best-effort dedicated-channel close.
2. Release the in-process fair lock last when cleanup is proven.
3. Throw `CLOSE_FAILED` with the original failure and cleanup observations.
4. Return no Database handle.
5. Do not retry cleanup internally.

A later explicit open may probe actual ownership. Until cleanup is proven, the directory may remain unavailable with `DATABASE_BUSY`; OZimDB never assumes an exception released the lease.

### Offline close

`OfflineHistory.close()` inherits the same idempotent lease/channel cleanup, `CLOSE_FAILED`, concurrent-close, and resource-state proof rules. Its immutable result values remain usable after close.

### Error taxonomy

Additive core codes:

- `INVALID_DATABASE_DIRECTORY`: missing parent, non-directory, final symlink, unrelated files, or otherwise invalid target classification.
- `CREATION_INCOMPLETE`: recognized partial/unprovable genesis that requires operator cleanup.
- `CLOSE_FAILED`: lease/channel/fair-lock cleanup could not be proven complete.

Existing codes remain distinct:

- `DATABASE_BUSY` for live lease contention/timeout.
- `ACTIVE_TRANSACTIONS` for close refusal.
- `DATABASE_CLOSED` only after known successful close.
- `ROLLBACK_FAILED` for definitive explicit-abort failure.
- `UNKNOWN_PUBLICATION_OUTCOME` for ambiguous durable transaction/checkpoint outcomes.
- `TRANSACTION_POISONED` for later blocked operations on a poisoned handle.
- `CORRUPTION_DETECTED` for definitive artifact/boundary corruption.
- `IO_ERROR` for environmental I/O not better classified.

No public create, cleanup, isClosed, lifecycle-state, or operator-resume API is added.

### Required conformance coverage

- Absent path with existing/missing parent, empty directory, unrelated file, non-directory, final symlink, symlinked ancestor, and valid existing database.
- Parent-directory synchronization before genesis dependency.
- Static preflight and under-lease capability probe ordering.
- Retry with empty/recognized probe-or-`LOCK` residue and rejection of every partial-genesis form.
- Complete genesis reopen without UUID/configuration drift.
- Close with active read/write transactions, idle Sessions, concurrent close callers, and in-flight checkpoint publication.
- Normal close-time ABORT success, definitive failure, ambiguity, and repeated close with no duplicate terminal.
- Poisoned close with outcome-unknown transaction and checkpoint publisher.
- Unlock/channel-close BEFORE/AFTER exceptions, observed lock/channel state, fair-lock release, cleanup retry, and second-JVM acquisition.
- Failed-open cleanup ambiguity and `CLOSE_FAILED`.
- Equivalent OfflineHistory close behavior.
