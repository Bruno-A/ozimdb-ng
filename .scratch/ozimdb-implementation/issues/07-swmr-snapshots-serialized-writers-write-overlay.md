# 07: SWMR snapshots, serialized writers, and write overlay

**What to build:** Multiple sessions can read stable snapshots while one serialized writer commits, with bounded contention and read-your-writes inside the writer.

**Blocked by:** 06 — Scalar graph tracer: register, persist, get, commit, reopen.

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Concurrent readers retain one pinned snapshot and never observe partial or mixed commits.
- [ ] Writers serialize fairly, honor `writerTimeout`, and fail with `WRITER_TIMEOUT` on bounded contention.
- [ ] A write transaction sees its private staged mutations; other sessions and readers do not.
- [ ] Rollback discards the complete overlay; successful commit publishes only after durable terminal records.
- [ ] Sessions/transactions are thread-confined, `Database` remains thread-safe, and closing reads releases snapshot resources.
