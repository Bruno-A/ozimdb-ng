# 05: Safe database creation, genesis, directory lease, and basic close

**What to build:** An application can safely create or reopen a local database directory, exclude competing owners, obtain a durable empty database, and close it without deleting `LOCK`.

**Blocked by:** 03 — Foundation bootstrap, module policy, and acceptance baseline; 04 — Version-1 WAL transactions, segments, and integrity extensions.

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Path classification handles absent final directory, missing parent, empty/nonempty directory, unrelated files, non-directory, final symlink, symlinked ancestor, and valid existing database as specified.
- [ ] Creation synchronizes the parent, acquires the in-process fair lock and dedicated OS lease, probes durability under lease, and publishes durable genesis before returning.
- [ ] Partial genesis fails closed; retry is allowed only for empty or recognized probe/`LOCK` residue.
- [ ] Basic close is idempotent, releases proven resources, retains `LOCK`, and reports `CLOSE_FAILED` when cleanup cannot be proven.
- [ ] Windows strict open fails before all filesystem side effects.
