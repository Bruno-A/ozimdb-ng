# 07: SWMR snapshots, serialized writers, and write overlay

**What to build:** Multiple sessions can read stable snapshots while one serialized writer commits, with bounded contention and read-your-writes inside the writer.

**Blocked by:** 06 — Scalar graph tracer: register, persist, get, commit, reopen.

**Governed by:** [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md), [Aborted Transaction ID Durability](../../ozimdb-mvp/issues/21-aborted-transaction-id-durability.md), [Graph Traversal and Container Semantics](../../ozimdb-mvp/issues/25-graph-traversal-container-semantics.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [x] Concurrent readers retain one pinned snapshot and never observe partial or mixed commits.
- [x] Writers serialize fairly, honor `writerTimeout`, and fail with `WRITER_TIMEOUT` on bounded contention.
- [x] A write transaction sees its private staged mutations; other sessions and readers do not.
- [x] Rollback discards the complete overlay; successful commit publishes only after durable terminal records.
- [x] Sessions/transactions are thread-confined, `Database` remains thread-safe, and closing reads releases snapshot resources.

## Comments

- 2026-12-10: Implemented the SWMR contract on top of the ticket-06 engine. `EngineSession`, `EngineReadTransaction`, and `EngineWriteTransaction` now record their owner thread and reject every foreign call through `ThreadConfinement` with `LifecycleException` / `THREAD_CONFINEMENT_VIOLATION` before any state is read, any slot is acquired, or any snapshot is released; `id()` and both `close()` methods are guarded as well, and the index registry reuses the transaction guard. Public javadoc names the failure on `Session`, `ReadTransaction`, `WriteTransaction`, and the two registries; no signature, module, or baseline change was needed.

- 2026-12-10: The writer position is now a fair `Semaphore` with explicit owner tracking instead of the reentrant lock. A reentrant lock let one thread hold two live write transactions at once; the second transaction captured its base state before the first published, so its commit would have published a state built from the stale base and silently dropped the first commit. A same-thread reentry now fails immediately with `WRITER_TIMEOUT`, while queued writers are still granted FIFO and honor the configured `writerTimeout`.

- 2026-12-10: Acceptance evidence is `SwmrAcceptanceTest` driving the real engine in child JVMs on a real module path through a class-path application fixture. Five cases prove a pinned snapshot across three commits with a fresh reader seeing the whole new state; read-your-writes, other-session invisibility, and complete-overlay rollback for updates, puts, deletes, and schema registrations; four concurrent readers against thirty committing generations with no mixed pair and one reader pinned across the whole run; `WRITER_TIMEOUT` after the configured bound, FIFO acquisition order, and immediate same-thread rejection with the original transaction still committing once; and all nineteen confined entry points rejected from foreign threads followed by owner-side success, including that a rejected close invalidates and releases nothing. `CommitBindingAcceptanceTest` remains the durable-terminal-before-publication evidence. `./gradlew acceptanceTest`, `./gradlew checkApiCompatibility` (additions `[]`), and `./gradlew qualifiedAcceptance` pass.

- 2026-12-10: Retained scope. Pinned read snapshots stay valid without a reference count because committed states are immutable and shared; only checkpoint-generation retention can add a release mechanism (ticket 08). Read-only inspection of a poisoned handle stays with ticket 09, and durable fault ordering with ticket 10.

- 2026-12-10: Review corrections. ADR 0004 records the non-reentrant fair writer gate and adds it as an amendment; the public contract §3.2 now states that `write()` is non-reentrant and that thread confinement is checked before lifecycle state. Same-thread reentry is surfaced as `IllegalStateException` (a programming error) instead of overloading the `WRITER_TIMEOUT` retry signal, `EngineDatabase.releaseWriter` proves the releasing thread owns the position, and the confinement failure context carries the real database lifecycle state instead of a hardcoded `OPEN`. A read transaction now drops its pinned `DatabaseState` reference on close and reports `TRANSACTION_CLOSED` afterwards. `SchemaRegistry.register` names its `TRANSACTION_POISONED` failure, the fixture runner is shared with the tracer through `ClassPathFixture`, the fairness case waits on the waiter thread's queued state instead of fixed sleeps, and the evidence covers `WriteTransaction.close`, both registry entry points, and snapshot release (twenty-two confined operations). The registry's delegation to the owning transaction's guard is retained deliberately: the registry is a view over that transaction, so the guard belongs to the transaction rather than moving into the registry.

- 2026-12-10: Evidence table. Every ticked requirement names the suite that proves it; the guardrail is `TicketEvidenceAcceptanceTest`.

| Requirement | Evidence |
| --- | --- |
| Concurrent readers retain one pinned snapshot and never observe partial or mixed commits. | `SwmrAcceptanceTest` |
| Writers serialize fairly, honor `writerTimeout`, and fail with `WRITER_TIMEOUT` on bounded contention. | `SwmrAcceptanceTest` |
| A write transaction sees its private staged mutations; other sessions and readers do not. | `SwmrAcceptanceTest` |
| Rollback discards the complete overlay; successful commit publishes only after durable terminal records. | `SwmrAcceptanceTest`, `CommitBindingAcceptanceTest` |
| Sessions/transactions are thread-confined, `Database` remains thread-safe, and closing reads releases snapshot resources. | `SwmrAcceptanceTest` |
