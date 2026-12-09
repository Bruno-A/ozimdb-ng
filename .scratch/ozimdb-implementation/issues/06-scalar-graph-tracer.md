# 06: Scalar graph tracer: register, persist, get, commit, reopen

**What to build:** A consumer can explicitly register a scalar POJO, persist/get/update/delete it through the public API, commit, close, reopen, and observe the same durable state.

**Blocked by:** 04 — Version-1 mutation log transactions, segments, and integrity extensions; 05 — Safe database creation, genesis, directory lease, and basic close; 12a — Scalar schema and value codec.

**Status:** ready-for-agent

**Milestone:** Durable Core

- [x] Schema registration and public read/write transaction operations work end-to-end for a scalar-only POJO.
- [x] Commit publishes atomically; rollback and close-without-commit leave no visible object or catalog mutation.
- [x] Reopen reconstructs objects from the genesis checkpoint plus the mutation log and preserves root OID, ClassId, schema version, and scalar values.
- [x] Persisting an attached root returns its existing OID without implicit update; type mismatch and missing-OID errors are deterministic.
- [x] Durable object records reference retained schema versions and use deterministic OID/field ordering.
- [x] Descriptor and object bodies are written and read through the scalar codec of ticket 12a; the remaining value grammar stays with ticket 12.

## Comments

- 2026-12-07: Blocking edge on 12a added during the Durable Core re-plan. The tracer cannot write a `SCHEMA_DEFINE` or `OBJECT_PUT` field body without the scalar codec, which ticket 04 deliberately left opaque, and ticket 12 starts only after the Durable Core gate. Checkbox 3 is tightened to the genesis checkpoint plus the mutation log, because content-bearing checkpoint generations arrive with ticket 08.

- 2026-12-09: Implemented the scalar graph tracer. `org.ozim.db.internal.schema.runtime` now owns scalar Java-type mapping, descriptor resolution, the live `ClassBinding`/`FieldBinding`, capture through registered accessors, and POJO-shell hydration; it is the schema module's third qualified export, recorded in addendum §9.4. Registration is explicit and field-aware: a new class gets the next positive Class ID and ascending Field IDs, an identical re-registration is an idempotent runtime rebind with no durable record, and structural drift fails with `SCHEMA_VERSION_CONFLICT`. Records, inherited persisted fields, references, containers, adapters, renames, and migration paths are rejected with the accepted public codes because later tickets own them; final POJO fields fail with `FINAL_POJO_FIELD_UNSUPPORTED`.

- 2026-12-09: The engine now implements `Session`, `ReadTransaction`, and `WriteTransaction`. A read transaction captures one immutable committed `DatabaseState`. A write transaction stages descriptors, Runtime Java Bindings, object puts, and deletes in a private overlay; commit builds all codec bodies first, appends canonical `SCHEMA_DEFINE` records by ascending Class ID and object records by ascending OID, advances the mode-correct integrity chain, forces the terminal, and only then swaps the committed state. Rollback, close without commit, and every failed operation discard the overlay; an empty commit is forced to `ABORT` and reported as `EMPTY_TRANSACTION`. Writers are serialized through a fair lock honoring `writerTimeout`; queries and index definitions remain explicit `UnsupportedOperationException` boundaries until their milestones.

- 2026-12-09: Reopen replays only committed transactions from the version-1 log through `SchemaValueCodec` and `decodeObjectPutIdentity`, so the descriptor is selected before the object body is decoded; aborted reservations contribute nothing. Runtime Java bindings are not persisted, so an application reconstructs them by re-registering the identical declaration, which is the accepted `Schema Hydration Metadata` rule. The current chain head is recovered from the last commit extension (or the manifest in a database with no commits), so `HASH_CHAIN` and `SIGNED_HASH_CHAIN` commits continue correctly. Genesis-only checkpoint content keeps the ticket's tightened reconstruction scope; ticket 08 owns non-genesis capture and ticket 09 owns tail repair.

- 2026-12-09: Acceptance evidence is `ScalarGraphTracerAcceptanceTest` driving the real engine in child JVMs on a real module path through a class-path application fixture. The six new cases prove the full register/persist/read/commit/close/reopen/update/delete lifecycle, Class ID/version/root-OID preservation, rollback and close-without-commit invisibility, attached-root reuse without implicit update, deterministic `CLASS_NOT_REGISTERED`, `EMPTY_TRANSACTION`, `TRANSACTION_CLOSED`, `ENTITY_NOT_FOUND`, `TYPE_MISMATCH`, `ACTIVE_TRANSACTIONS`, and `SCHEMA_VERSION_CONFLICT` failures, multiple classes and objects across reopen, and `HASH_CHAIN`/`SIGNED_HASH_CHAIN` commits. `ModuleDescriptorContractAcceptanceTest` records the third schema export. `./gradlew acceptanceTest`, `./gradlew checkApiCompatibility` (additions `[]`), and `./gradlew qualifiedAcceptance` pass.

