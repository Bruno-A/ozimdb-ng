# SWMR with Snapshot Isolation

One writer serializes commits behind a fair lock with a configurable timeout, while readers pin independent snapshots and never block the writer. Write transactions use a private overlay and publish only after a durable commit record; this makes isolation boundaries explicit and avoids ambient transaction state.

## Amendment: non-reentrant writer gate (ticket 07)

The writer gate is a fair semaphore, not a reentrant lock. The position is non-reentrant: a thread that already holds it and starts a second write transaction fails immediately with `IllegalStateException` (a programming error), while `WRITER_TIMEOUT` remains the bounded-contention signal for every other thread. This closes a lost-update path where the second transaction captured its base state before the first published, so its commit would have rebuilt that stale base and silently dropped the first commit.
