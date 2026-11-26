# Java 17 Durability Semantics

Type: research
Status: resolved
Blocked by:

## Question

What exact Java 17 and NIO guarantees and portable limitations apply to `FileChannel.force`, directory fsync, atomic move, file locks, and torn-tail detection on supported platforms, and what filesystem abstraction and test seams are required to implement the validated durability contract?

## Answer

A durable commit requires more than `FileChannel.force(true)`:

- Force every segment containing transaction mutations, write the Commit Record last, force its segment, and only then publish Current State.
- Make a new segment's file contents and directory entry durable before any commit depends on its name.
- Publish checkpoints by forcing the snapshot, making its immutable name durable, atomically replacing a forced manifest, and syncing the manifest directory.
- `ATOMIC_MOVE` provides atomic visibility, not power-loss durability; existing-target replacement is implementation-specific and must be probed.
- Use one dedicated lock-file channel plus an in-process fair lock. OS file locks are advisory, and lock-file existence after a crash does not imply ownership.
- CRC32C and lengths detect many incomplete records, but a fully present bad-CRC record is fatal even at the tail under the strict rule.
- A force or rename failure after the operation may have taken effect requires a poisoned/unknown-outcome state; the engine must not blindly append or reuse transaction IDs.
- Recovery must truncate and force an aborted active-segment tail before new appends. Aborted transactions spanning sealed segments require an explicit abort boundary or a revised rotation/truncation policy.
- Keep platform mechanics behind a narrow `DurableStorage` abstraction with explicit file force, directory sync, atomic move, and directory lease operations.

Java 17 has no portable Windows directory fsync. Strict Windows durability therefore needs a validated native adapter, an explicitly privileged volume-flush option, or an explicitly reduced support claim; [Windows Directory Durability Posture](15-windows-directory-durability.md) now excludes strict Windows durable open/export/restore for the MVP while allowing read-only offline audit. Full-length torn-record handling and aborted spanning-transaction representation are settled by **Storage Format Contract** and **Crash Test Matrix**.

Research artifact: `research/java17-durability-semantics.md` at `dac6e9fd97ba1e5a386e72a16ed505bc44b8b693` on `research/java17-durability-semantics`.
