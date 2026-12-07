# 06: Scalar graph tracer: register, persist, get, commit, reopen

**What to build:** A consumer can explicitly register a scalar POJO, persist/get/update/delete it through the public API, commit, close, reopen, and observe the same durable state.

**Blocked by:** 04 — Version-1 mutation log transactions, segments, and integrity extensions; 05 — Safe database creation, genesis, directory lease, and basic close; 12a — Scalar schema and value codec.

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Schema registration and public read/write transaction operations work end-to-end for a scalar-only POJO.
- [ ] Commit publishes atomically; rollback and close-without-commit leave no visible object or catalog mutation.
- [ ] Reopen reconstructs objects from the genesis checkpoint plus the mutation log and preserves root OID, ClassId, schema version, and scalar values.
- [ ] Persisting an attached root returns its existing OID without implicit update; type mismatch and missing-OID errors are deterministic.
- [ ] Durable object records reference retained schema versions and use deterministic OID/field ordering.
- [ ] Descriptor and object bodies are written and read through the scalar codec of ticket 12a; the remaining value grammar stays with ticket 12.

## Comments

- 2026-12-07: Blocking edge on 12a added during the Durable Core re-plan. The tracer cannot write a `SCHEMA_DEFINE` or `OBJECT_PUT` field body without the scalar codec, which ticket 04 deliberately left opaque, and ticket 12 starts only after the Durable Core gate. Checkbox 3 is tightened to the genesis checkpoint plus the mutation log, because content-bearing checkpoint generations arrive with ticket 08.
