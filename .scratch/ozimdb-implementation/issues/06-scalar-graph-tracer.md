# 06: Scalar graph tracer: register, persist, get, commit, reopen

**What to build:** A consumer can explicitly register a scalar POJO, persist/get/update/delete it through the public API, commit, close, reopen, and observe the same durable state.

**Blocked by:** 04 — Version-1 WAL transactions, segments, and integrity extensions; 05 — Safe database creation, genesis, directory lease, and basic close.

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Schema registration and public read/write transaction operations work end-to-end for a scalar-only POJO.
- [ ] Commit publishes atomically; rollback and close-without-commit leave no visible object or catalog mutation.
- [ ] Reopen reconstructs objects from checkpoint plus WAL and preserves root OID, ClassId, schema version, and scalar values.
- [ ] Persisting an attached root returns its existing OID without implicit update; type mismatch and missing-OID errors are deterministic.
- [ ] Durable object records reference retained schema versions and use deterministic OID/field ordering.
