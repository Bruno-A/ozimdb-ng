# Aborted Transaction ID Durability

Type: grilling
Status: resolved
Blocked by: 04, 11

## Question

How must OZimDB durably consume transaction IDs aborted by explicit rollback, simple Crash Tail truncation, and Unknown Publication Outcome reconciliation, given that aborted IDs are permanent, MANIFEST changes only at creation and checkpoint publication, and simple-tail truncation can erase the only durable trace? Should every abort write an Abort Record, persist another high-water mark, or use another version-1-compatible mechanism, and what ordering and recovery rules apply?

## Answer

Accepted by Bruno on 2026-11-26.

### Decision

Strict permanence is retained: every transaction ID exposed through a returned `WriteTransaction` is permanently consumed once its transaction begins, whether it later commits, rolls back, or crashes.

Version 1 gains a durable `TRANSACTION_BEGIN` reservation record. An abort record written only after failure is insufficient because a crash can occur before any durable trace exists.

### BEGIN record

Add core record type `8 = TRANSACTION_BEGIN` with flags `0`:

```text
payload_major u8 = 1
payload_minor u8 = 0
reserved u16 = 0
```

The existing envelope carries the positive transaction ID. The complete frame is 24 bytes. BEGIN has no timestamp, mutation count, digest, chain head, or signature.

Ordering:

1. Acquire the serialized writer position and confirm the database is not poisoned.
2. Compute the next ID from allocator high-water and fail closed on overflow.
3. If needed, create/force/directory-sync the next segment before appending BEGIN.
4. Append exactly one BEGIN for the transaction.
5. Force its segment.
6. Only after a known successful force may `Session.write()` return the `WriteTransaction` and expose `id()` or provisional OIDs.

BEGIN is excluded from mutation digests, integrity-chain preimages, and commit signatures.

### Allocator high-water

A durable BEGIN immediately advances allocator `transaction_high_water` without changing Current State.

Allocator high-water is the maximum transaction ID represented by any valid BEGIN, COMMIT, or ABORT in the authoritative checkpoint plus Mutation Log. Committed state remains identified separately by the latest valid COMMIT.

Checkpoint semantics are amended:

- `checkpoint.transaction_id` = latest committed state represented by the checkpoint.
- `checkpoint.transaction_high_water` = maximum reserved/consumed ID visible at checkpoint capture.
- `transaction_high_water >= transaction_id`; equality is no longer required.

A checkpoint never fabricates a commit for an aborted reservation. `verifiedThroughTransactionId` continues to advance only after verified commits.

### Termination

Every durable BEGIN has exactly one durable terminal record:

- COMMIT for a committed transaction.
- ABORT reason `1` for explicit rollback.
- ABORT reason `2` for recovery.

BEGIN, COMMIT, and ABORT do not change OID high-water semantics. OIDs allocated only in aborted transactions may be reused if unexposed; committed OIDs are never recycled.

### ABORT payload and digest

The existing ABORT payload is retained:

```text
payload_major u8 = 1
payload_minor u8 = 0
reserved u16 = 0
reason u8 = 1 or 2
reserved u8 = 0
mutation_count u32
mutation_digest[32]
```

`mutation_count` and `mutation_digest` cover only complete valid mutation frames after BEGIN, using the same ordered frame coverage as COMMIT. BEGIN is excluded.

For zero complete mutations:

```text
mutation_count = 0
mutation_digest = SHA-256(empty)
              = e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855
```

Truncated partial-frame bytes are excluded.

### Explicit rollback and empty transactions

- Explicit rollback before COMMIT append appends and forces ABORT reason `1`.
- Rollback before any durable mutation uses count `0` and the empty digest.
- Empty commit is rejected after BEGIN and resolved with forced ABORT reason `1`; it is no longer literally “before storage.”
- Closing an uncommitted transaction must durably abort its reservation and may fail. Exact close lifecycle remains with [Database Creation and Close Failure Semantics](24-creation-and-close-failure-semantics.md).
- A failed or ambiguous ABORT force reports `ROLLBACK_FAILED`; ambiguity also poisons writes. The BEGIN remains durable and the ID remains consumed.

  Amended 2026-12-10: the reported code follows the taxonomy that owns this lifecycle, not this paragraph's earlier wording. A definitive ABORT failure, where the abort provably had no effect, reports `ROLLBACK_FAILED` and moves the handle to the close/reopen-only `FAILED` state. An ambiguous ABORT force, where the abort bytes are written but not proved durable, reports `UNKNOWN_PUBLICATION_OUTCOME` and poisons the handle, because only the next open can resolve whether that terminal exists. This is the split recorded in the error taxonomy of [Unknown Outcome and Recovery Protocol](22-unknown-outcome-recovery-protocol.md) and in the close lifecycle of [Database Creation and Close Failure Semantics](24-creation-and-close-failure-semantics.md), both of which own this decision; the ID durability rule of this paragraph is unchanged.

### Commit-attempt boundary

Once COMMIT append begins, explicit rollback/ABORT is forbidden. A complete or ambiguous COMMIT is handled only through poison and reconciliation:

- Valid durable COMMIT wins and is committed.
- No valid COMMIT means recovery aborts the reservation.
- Callers cannot override a possibly committed outcome by appending ABORT.

### Recovery and simple/spanning tails

Recovery retains BEGIN and complete valid mutation frames. It truncates only an incomplete final mutation, COMMIT, or ABORT fragment to the last complete safe boundary, preserving BEGIN.

For a valid BEGIN with no terminal:

1. Retain complete valid mutation frames.
2. Truncate any short incomplete trailing mutation/COMMIT/ABORT bytes.
3. Force the truncation.
4. Append ABORT reason `2` with the retained count/digest.
5. Rotate first if necessary, with durable new-segment name.
6. Force ABORT.
7. Only then accept later transactions.

This applies whether BEGIN/mutations occupy one segment or span sealed segments. The simple/spanning distinction no longer changes ID preservation.

Repeated crashes converge:

- Complete valid COMMIT: no ABORT.
- Complete valid ABORT: no duplicate.
- Partial COMMIT: truncate and resolve the reservation with recovery ABORT.
- Partial ABORT: truncate and reconstruct the identical terminal.
- Partial BEGIN at final EOF: no complete reservation existed and no transaction could have been returned; truncate it and permit candidate reuse.
- Full-length bad-CRC BEGIN, mutation, COMMIT, or ABORT: fatal, including EOF.

Interior unterminated BEGIN, duplicate BEGIN, duplicate terminals, ABORT without BEGIN, COMMIT without BEGIN, and records after a terminal without a new valid BEGIN are fatal `TRANSACTION_BOUNDARY_ERROR`/corruption failures.

### Ambiguous BEGIN

- Known pre-effect BEGIN failure: no transaction returned and no durable ID consumed.
- Ambiguous BEGIN write/force: no transaction returned, writes poisoned with `UNKNOWN_PUBLICATION_OUTCOME`, and reconciliation required.
- Complete valid BEGIN found during reconciliation is reserved even if the caller never received the transaction; recovery appends ABORT if no terminal exists.
- ID reuse is allowed only when no BEGIN was durable and the ID was never exposed.

### Offline history and verification

Read-only Offline History treats a valid BEGIN with uncommitted complete mutations or a short tail as `RECOVERABLE_CRASH_TAIL` warning and reconstructs only the committed prefix. It does not modify the source or append ABORT. Normal open remains responsible for durable repair.

Full verification validates BEGIN/terminal ordering, counts validated aborted mutation records, and never applies aborted mutations. `transactions` still counts commits only; `verifiedThroughTransactionId` still advances only on commits. Aborted IDs remain invalid History Targets.

### Integrity and authenticity

BEGIN and ABORT are CRC32C-protected but are not individually signed or chain-bound. They do not advance the Chain Head. Signed checkpoints anchor `transaction_high_water` at publication. Authenticity of aborted-ID consumption between signed checkpoint anchors is outside the MVP integrity claim; existing signed commit/checkpoint guarantees are unchanged.

### Errors

- Transaction-ID overflow fails closed before BEGIN with `TRANSACTION_ID_EXHAUSTED`.
- Ambiguous reservation/termination uses `UNKNOWN_PUBLICATION_OUTCOME` and poisons writes.
- Explicit abort failure uses `ROLLBACK_FAILED`.
- Empty commit uses `EMPTY_TRANSACTION` and a terminal ABORT.
- Corruption and boundary failures remain fatal.

### Format compatibility and cost

BEGIN is a required core record. Readers that do not understand type 8 fail closed on unknown core records; they cannot silently reopen and allocate from a database containing reservations. No released implementation exists, so this is a pre-release amendment to version 1 rather than a migration of deployed data.

The accepted cost is:

- 24-byte BEGIN plus at least one file force per write transaction.
- 62-byte ABORT plus one force per rollback/recovery abort.
- Potential extra segment rotation and recovery scans.
- No change to COMMIT digest/signature work.

Reliability takes precedence over optimizing away the reservation barrier.

### Follow-up ownership

- [Unknown Outcome and Recovery Protocol](22-unknown-outcome-recovery-protocol.md) owns poison/read/lease/repair sequencing and BEGIN/ABORT reconciliation details.
- [Checkpoint Publication Concurrency and Retry](23-checkpoint-concurrency-and-retry.md) owns checkpoint capture boundaries versus active reservations and retry behavior.
- [Database Creation and Close Failure Semantics](24-creation-and-close-failure-semantics.md) owns uncommitted-transaction close and failed ABORT lifecycle.
- [Crash Test Matrix](11-crash-test-matrix.md) is amended with BEGIN/partial-BEGIN/partial-ABORT/empty-reservation cases.
