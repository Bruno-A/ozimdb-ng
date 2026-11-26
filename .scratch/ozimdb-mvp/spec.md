# OZimDB MVP Implementation Specification

Status: ready-for-agent

## Problem Statement

Java applications need to persist rich object graphs without flattening them into relational tables, implementing custom serialization, or accepting weak recovery and audit guarantees. Domain models increasingly use records, immutable values, inheritance, collections, and cyclic references, while operational requirements demand ACID transactions, snapshot-consistent reads, schema evolution, point-in-time recovery, and tamper-evident history.

The project currently has no implementation. The validated architecture defines the required boundaries and invariants, but an implementation agent needs one consolidated specification covering behavior, API contracts, storage semantics, migration rules, query behavior, offline tooling, cryptographic integrity, and acceptance tests.

## Solution

Build OZimDB as an embedded Java 17+ object database that runs inside the application JVM and owns a local database directory. The MVP will provide SWMR transactions with snapshot isolation, engine-managed object identity, schema-aware graph persistence, versioned schema evolution, type-safe queries and indexes, durable mutation history, checkpoints, offline time travel, deterministic export and restore, and configurable cryptographic integrity.

The implementation will use a Gradle multi-module Java 17 codebase with explicit architectural boundaries. Reliability and deterministic recovery take priority over premature optimization. The public API will remain non-intrusive: domain classes will not need base classes, mandatory interfaces, or mandatory annotations.

The specification is ready for implementation by milestone. All Wayfinder decision tickets are resolved; work must follow the executable gates in [Milestone Acceptance Gates](issues/14-milestone-acceptance-gates.md) and the [implementation handoff](../../docs/delivery/implementation-handoff.md).

## User Stories

1. As an application developer, I want to open an embedded database from a local directory, so that I can persist domain objects without running a separate server.
2. As an application developer, I want a fluent database builder, so that I can configure storage, indexes, adapters, and integrity mode before opening the database.
3. As an application developer, I want the database to implement `AutoCloseable`, so that resource cleanup fits normal Java lifecycle patterns.
4. As an application developer, I want clear errors when another JVM owns the database directory, so that I do not accidentally run competing writers.
5. As an application developer, I want clear errors when required durability capabilities are unavailable, so that the database never silently weakens its guarantees.
6. As an application developer, I want the public API to use Java 17 features without requiring a newer runtime, so that I can integrate OZimDB into existing Java 17 applications.
7. As a library integrator, I want a JPMS module descriptor, so that I can use OZimDB from a modular application.
8. As a library integrator, I want implementation modules to remain hidden behind the API module, so that storage and schema internals do not become accidental public contracts.
9. As a library integrator, I want explicit registries for adapters and providers, so that configuration is visible and deterministic.
10. As a library integrator, I want no mandatory third-party runtime dependency, so that adding OZimDB does not introduce a framework or dependency tree.
11. As an application developer, I want to create a session, so that object attachment and transaction creation have an explicit owner.
12. As an application developer, I want sessions and transactions to be thread-confined, so that misuse is detected rather than producing race conditions.
13. As an application developer, I want the database object to be thread-safe, so that multiple sessions can read concurrently.
14. As an application developer, I want explicit read transactions with try-with-resources, so that snapshot lifetime is visible and deterministic.
15. As an application developer, I want explicit write transactions with try-with-resources, so that commit and rollback boundaries are clear.
16. As a reader, I want every read transaction to observe one consistent committed snapshot, so that queries never mix states from different commits.
17. As a reader, I want reads to run concurrently without blocking one another, so that read-heavy workloads scale naturally within one JVM.
18. As a reader, I want reads not to block the writer, so that long-running queries do not stop commits.
19. As a reader, I want a pinned snapshot to remain valid while checkpoints occur, so that checkpointing does not invalidate active reads.
20. As a reader, I want closing a read transaction to release its snapshot resources, so that long-lived processes do not leak retained state.
21. As a writer, I want write transactions to execute serially, so that commit order and mutation logs remain deterministic.
22. As a writer, I want a configurable timeout while waiting for another writer, so that contention has bounded and predictable behavior.
23. As a writer, I want to read my own staged mutations before commit, so that validation and dependent writes behave intuitively.
24. As a reader, I want not to see another transaction's uncommitted mutations, so that partial writes never leak.
25. As a writer, I want rollback to discard the entire write overlay, so that failed transactions leave no visible effects.
26. As a writer, I want commit to publish all staged changes atomically, so that readers see either the old state or the complete new state.
27. As a writer, I want commit to return only after durable records are forced, so that a successful commit survives abrupt JVM termination.
28. As a writer, I want ambiguous durability failures to poison further writes until recovery reconciles the outcome, so that transaction IDs and history are not reused blindly.
29. As an operator, I want database close to refuse while transactions are active, so that resources are not released underneath live work.
30. As an operator, I want database close to release the directory lease without deleting the lock file, so that crash recovery and POSIX locking remain safe.
31. As a domain model author, I want to persist standard POJOs without inheritance or annotations, so that my domain model stays independent of OZimDB.
32. As a domain model author, I want to persist Java records through their canonical constructors, so that immutable values remain immutable.
33. As a domain model author, I want engine-managed OIDs, so that identity does not require synthetic fields in my classes.
34. As a domain model author, I want OIDs to be stable, immutable, and never recycled, so that references and audit records remain meaningful.
35. As a domain model author, I want OID allocation to be transactional, so that rolled-back writes do not create visible identity gaps that were exposed to callers.
36. As a domain model author, I want persisting a root object to traverse its reachable graph, so that I do not have to persist every nested object manually.
37. As a domain model author, I want shared managed-object references to resolve to the same instance within a read transaction, so that graph topology is preserved; container aliasing is not part of that guarantee.
38. As a domain model author, I want supported cyclic graphs to round-trip without infinite recursion, so that bidirectional relationships remain representable.
39. As a domain model author, I want unsupported cycle shapes to fail explicitly, so that the engine never returns a silently incomplete graph.
40. As a domain model author, I want inheritance and polymorphic references to preserve concrete runtime types, so that subtype behavior survives persistence.
41. As a domain model author, I want static fields to be ignored automatically, so that runtime caches and constants are not persisted.
42. As a domain model author, I want `transient` and `@Transient` fields to be omitted, so that sensitive or derived state stays out of storage.
43. As a domain model author, I want optional annotations for indexes and transient fields, so that configuration can be concise when annotations are acceptable.
44. As a domain model author, I want programmatic configuration to remain the primary API, so that annotation-free models are first-class.
45. As a domain model author, I want built-in adapters for common JDK values, so that UUIDs, enums, arrays, collections, optional values, numbers, and time types work without custom code.
46. As a domain model author, I want custom type adapters, so that project-specific value types can be persisted explicitly.
47. As a modular application author, I want records and public POJOs to hydrate without JVM flags, so that deployment remains secure and portable.
48. As a modular application author, I want private POJO fields to work through qualified `opens`, so that encapsulation is intentional rather than bypassed.
49. As a modular application author, I want actionable errors when required module opening is missing, so that I can correct configuration without guessing.
50. As a modular application author, I want OZimDB to avoid `sun.misc.Unsafe` and `--add-opens`, so that the library respects strong encapsulation.
51. As a schema maintainer, I want classes to be explicitly registered before persistence, so that class and field identities are assigned deliberately.
52. As a schema maintainer, I want a versioned schema catalog retained inside the database, so that historical records remain interpretable.
53. As a schema maintainer, I want stable internal field IDs, so that renames do not silently look like remove-and-add operations.
54. As a schema maintainer, I want every object record to reference its persisted schema version, so that hydration uses the correct structure.
55. As a schema maintainer, I want newly added fields to receive Java default values on read, so that compatible schema changes require no immediate migration.
56. As a schema maintainer, I want removed fields to be ignored on current reads while remaining available in historical records, so that old data is not destroyed.
57. As a schema maintainer, I want safe `int` to `long` widening on read, so that compatible numeric evolution is transparent.
58. As a schema maintainer, I want upgraded objects to use the latest schema on their next write, so that lazy evolution converges over time.
59. As a schema maintainer, I want unsafe or ambiguous changes to require explicit migration, so that data is never coerced silently.
60. As a schema maintainer, I want class and field rename rules, so that semantic identity survives structural change.
61. As a migration author, I want ordered upcasters over a typed intermediate representation, so that complex migrations do not depend on current domain classes.
62. As a migration author, I want migrations to compose across multiple schema versions, so that records can move deterministically from old to current structures.
63. As a schema maintainer, I want enum additions to be compatible, so that harmless vocabulary growth does not break old records.
64. As a schema maintainer, I want enum renames and removals to require migration, so that historical meaning is preserved.
65. As an auditor, I want historical schemas to remain available after classes change, so that old transactions can still be reconstructed.
66. As an auditor, I want export to work when historical domain classes are absent, so that audit data is not trapped on one classpath.
67. As an auditor, I want Java hydration to fail clearly when a required class is absent, so that the engine does not pretend it can instantiate unknown types.
68. As an application developer, I want updates to be explicit and OID-based, so that the engine does not guess which detached objects changed.
69. As an application developer, I want deletes to be explicit and non-cascading, so that graph removal is intentional.
70. As an application developer, I want deletion of a still-referenced object to fail, so that live graphs do not acquire dangling references.
71. As an application developer, I want graph mutations to serialize deterministically, so that equivalent writes produce stable history and signatures.
72. As a query author, I want a fluent type-safe query API, so that predicates and sorts are checked by the Java compiler.
73. As a query author, I want functional field references, so that queries do not rely on stringly typed property names.
74. As a query author, I want equality and range predicates, so that I can retrieve objects by scalar values.
75. As a query author, I want `AND`, `OR`, and `NOT`, so that I can express compound selection rules.
76. As a query author, I want sorting and pagination, so that result sets fit application workflows.
77. As a query author, I want deterministic null ordering, so that paginated results do not shift unpredictably.
78. As a query author, I want queries to execute against one read snapshot, so that all results are transaction-consistent.
79. As a query author, I want materialized result lists, so that results do not depend on later transaction state.
80. As an index administrator, I want programmatic single-field indexes, so that equality and range queries can avoid full scans.
81. As an index administrator, I want composite indexes with leading equality and one following range, so that common multi-field predicates are accelerated.
82. As an index administrator, I want full-text indexes on string fields, so that applications can perform case-insensitive term search.
83. As an index administrator, I want full-text terms to combine with AND by default and OR explicitly, so that query intent is clear.
84. As an index administrator, I want deterministic Unicode-aware tokenization, so that search behavior is stable across locales.
85. As an index administrator, I want indexes to be non-unique in the MVP, so that index scope remains focused on retrieval rather than constraint enforcement.
86. As an index administrator, I want index mutations to be transactionally consistent with object mutations, so that queries never observe partially updated indexes.
87. As an index administrator, I want indexes to be rebuilt from authoritative current state on recovery, so that derived structures cannot become a second source of truth.
88. As a query author, I want the planner to use deterministic index-selection rules, so that query behavior is predictable and testable.
89. As a query author, I want scan fallback when no index applies, so that every supported predicate remains executable.
90. As a performance engineer, I want query/index equivalence tests, so that optimized plans return the same results as scans.
91. As an operator, I want an append-only mutation log, so that committed changes remain available for recovery and audit.
92. As an operator, I want segmented logs, so that files remain manageable without imposing a transaction-size limit.
93. As an operator, I want checksummed versioned records, so that corruption and incompatible formats are detected precisely.
94. As an operator, I want a commit record to bind all preceding mutations, so that missing or reordered records are detected.
95. As an operator, I want periodic checkpoints, so that current-state recovery does not replay from genesis.
96. As an operator, I want checkpoints to publish atomically, so that a crash cannot expose a partially written current-state snapshot.
97. As an operator, I want complete history retention, so that time travel is not limited by checkpointing or log rotation.
98. As an operator, I want crash recovery to accept a valid committed prefix, so that unfinished trailing writes do not prevent startup.
99. As an operator, I want corruption in committed data to remain fatal, so that recovery never silently skips damaged history.
100. As an operator, I want aborted crash tails to be removed durably before new writes, so that invalid open transactions do not become interior corruption.
101. As a test author, I want deterministic filesystem fault injection, so that every write, force, rename, and directory-sync boundary can be tested.
102. As a test author, I want crash tests to assert both operation ordering and recovered state, so that durability bugs are reproducible.
103. As an auditor, I want to reconstruct state by transaction ID, so that I can inspect an exact committed point.
104. As an auditor, I want to reconstruct state by timestamp, so that I can inspect the latest commit at or before a chosen instant.
105. As an auditor, I want offline reconstruction to be read-only, so that analysis cannot modify source history.
106. As an auditor, I want export to deterministic self-describing JSON, so that historical data is portable and diffable.
107. As an auditor, I want exported schemas and typed values, so that the export remains meaningful without the original Java classes.
108. As an operator, I want restore into an empty isolated directory, so that historical state can be recovered without overwriting live data.
109. As an operator, I want restore to verify integrity before writing, so that corrupted source history is not propagated.
110. As an operator, I want restore to preserve OIDs, so that graph and audit references remain faithful.
111. As a CLI user, I want a `verify` command, so that I can check log and checkpoint integrity offline.
112. As a CLI user, I want an `export` command, so that I can produce a portable historical representation.
113. As a CLI user, I want a `restore` command, so that I can materialize historical state in a separate directory.
114. As a CLI user, I want stable reports and nonzero failure exit codes, so that verification can be automated.
115. As a security administrator, I want an integrity mode of `NONE`, so that I can choose maximum raw throughput where tamper evidence is unnecessary.
116. As a security administrator, I want `HASH_CHAIN`, so that localized edits and corruption can be detected with SHA-256.
117. As a security administrator, I want `SIGNED_HASH_CHAIN`, so that an attacker cannot silently rewrite and re-hash history.
118. As a security administrator, I want Ed25519 signatures per commit, so that signed mode provides precise authenticity for each transaction.
119. As a security administrator, I want private keys stored outside the database directory, so that database write access does not imply signing-key access.
120. As a security administrator, I want key IDs and public-key fingerprints in signed records, so that verification can select trusted keys and detect substitution.
121. As a security administrator, I want one active signing key and multiple verification keys, so that verification can survive external key changes without automatic rotation complexity.
122. As a security administrator, I want signed checkpoints, so that durable current-state snapshots are covered as well as mutation history.
123. As a security administrator, I want verification to identify the first invalid entry precisely, so that investigations can start at the failure point.
124. As a security administrator, I want unsupported crypto configurations to fail closed, so that signed mode never silently degrades.
125. As a release maintainer, I want six milestone gates with executable acceptance tests, so that implementation progress is measurable.
126. As a release maintainer, I want a clean-build definition of done, so that completeness does not depend on developer-local state.

## Implementation Decisions

### Build and module architecture

- Use Gradle with Kotlin DSL and Java 17 `--release 17` compilation.
- Keep JUnit 5 as the only mandatory third-party dependency.
- Separate API, schema, storage, query, history, crypto, CLI, and test-support modules.
- Keep dependencies flowing toward the public API contract.
- Register adapters, integrity providers, and tokenizers programmatically through explicit registries.
- Treat the public API module as the stable modular boundary; hydration delegates qualified module openings to internal implementation modules.
- Use the exact package, module, bootstrap, and compatibility contract in [OZimDB Public API and JPMS Contract](../../docs/api/public-api-contract.md). Named-module callsites using inline accessors must open their package to `ozimdb.api`; applications require only `ozimdb` and never use JVM opening workarounds.

### Public API and lifecycle

- Use the exact signatures and extension points in [OZimDB Public API and JPMS Contract](../../docs/api/public-api-contract.md).
- Use `Database`, `Session`, `ReadTransaction`, `WriteTransaction`, `Oid`, and `TransactionId` as core public types.
- Use explicit transaction objects with try-with-resources.
- Make `Database` thread-safe and sessions/transactions thread-confined.
- Refuse database close while transactions are active.
- Acquire one dedicated directory lease using an in-process fair lock and an OS file lock with a configurable timeout.
- Treat the live lease, not lock-file existence, as ownership.
- Create only a missing final database directory under an existing real parent, reject final-path symlinks and unrelated files, and synchronize the parent before genesis publication.
- Make Database close idempotent and resource-state-based, with active transactions and in-flight checkpoints blocking release, poisoned close performing no durable writes, and `CLOSE_FAILED` for unproven cleanup.

### Concurrency and transactions

- Implement SWMR with serialized writers and concurrent snapshot readers.
- Make writers wait on a fair acquisition lock with bounded timeout.
- Pin one read snapshot per read transaction and release it on close.
- Give each write transaction a private write overlay with read-your-writes semantics.
- Publish a transaction to current state only after its commit record is durable.
- Serialize mutations in deterministic OID and field order.
- Enter a poisoned or unknown-outcome state after ambiguous force or publication failures; refuse new writes until reconciliation.
- Roll back the complete write overlay without publishing partial state.

### Storage and durability

- Use positive 64-bit monotonic OIDs and transaction IDs backed by transactionally persisted high-water marks; durably reserve each transaction ID with a forced `TRANSACTION_BEGIN` before exposing it.
- Store durable state as an append-only segmented mutation log plus immutable full checkpoints.
- Keep live objects and indexes memory-resident; treat checkpoints as authoritative durable current state.
- Retain complete mutation history and every published checkpoint generation without destructive compaction.
- Use a deterministic big-endian version-1 format with fixed magic, packed structures, strict UTF-8, network-order UUIDs, and explicit reserved fields.
- Use a random 128-bit database UUID across lock metadata, manifests, segment headers, checkpoints, chain genesis, and signed preimages.
- Use 32-bit framed mutation records with stable type IDs, 64-bit transaction IDs, and CRC32C coverage through the payload.
- Bind every commit to an ordered mutation count and SHA-256 digest, regardless of integrity mode.
- Log one net mutation per OID, with deterministic metadata ordering, ascending object OIDs, and the commit last.
- Require exactly one durable terminal `COMMIT` or `ABORT` for every `TRANSACTION_BEGIN`; consume aborted transaction IDs while allowing reuse of unexposed aborted OIDs.
- Reject empty commits and resolve their existing reservation with a forced explicit `ABORT`; all recovery aborts use durable `ABORT` records that do not advance the integrity chain.
- Allow transactions to span segments while keeping individual records within one segment.
- Force every file containing transaction writes, write and force the commit record last, then publish current state.
- Make new segment contents and directory entries durable before commits depend on them.
- Publish checkpoints with force-file, durable-name, force-manifest, atomic-replace, and directory-sync ordering.
- Capture checkpoints under a brief serialized writer cut, then release the writer during file I/O; use single-flight publication with at most one coalesced follow-up and an internal default cadence of 10,000 committed transactions.
- Freeze checkpoint bytes, timestamp, generation, high-water marks, and signer identity at capture; allow increasing generation gaps and never reuse a final generation name.
- Update the manifest only at creation and checkpoint publication; derive active segment and high-water state by scanning the checkpoint plus mutation log, including `TRANSACTION_BEGIN` reservations.
- Keep checkpoint committed `transaction_id` separate from allocator `transaction_high_water`, which may be greater because of durable aborted reservations.
- Persist a committed `index_high_water` so dropped IndexIds are never reused; the version-1 checkpoint header is 112 bytes and signed prefix length includes that field.
- Fail closed when atomic replacement, directory synchronization, sequence overflow, or another strict durability capability is unsupported or ambiguous.
- Treat a fully present bad-CRC record as fatal, including at the tail.
- Treat only a short incomplete uncommitted record at the final active EOF as a recoverable crash tail; retain `TRANSACTION_BEGIN` and complete mutation frames while truncating only partial mutation/COMMIT/ABORT bytes.
- Append and force one recovery `ABORT` for every unresolved reservation before new appends, including simple and spanning transactions.
- Poison the current handle after ambiguous durable outcomes; allow existing snapshots/read-only inspection to finish, then require close/reopen validation, eligible repair, and durability confirmation before writes resume.
- Keep platform mechanics behind a narrow durable-storage abstraction with explicit file force, directory sync, atomic move, and lease operations.
- Use a qualified durability profile rather than optimistic filesystem capability guesses.
- Reuse the exact tagged schema/value/index/object codec inside checkpoint-specific envelopes and deterministically chunked ordered checkpoint blocks; enforce PV1, canonical scalar/temporal forms, strict type matching, and bounded all-or-nothing decoding.
- Reject unknown major formats and unknown core records; permit only explicitly skippable same-major optional records.

### Object graph and hydration

- Use a custom schema-driven binary codec and reject Java native serialization.
- Traverse only descriptor-selected persisted fields through registered POJO getters or record component accessors; reuse managed OIDs, allocate new OIDs, and reject ambiguous cross-session attachment.
- Require managed-reference fields to resolve to one registered concrete model type; reject interface, wildcard, and polymorphic reference declarations. Persisting an already attached root returns its existing OID without implicitly updating it.
- Use Java reference identity plus OIDs for managed graph identity, never domain `equals`/`hashCode`; preserve managed identity within a read transaction through a transaction-scoped identity map.
- Treat arrays, `List`, `Set`, `Map`, and `Optional` as structural values without durable container identity or alias preservation; preserve list/array order and duplicates, canonically order logical sets/maps, and hydrate collections through `ArrayList`, `LinkedHashSet`, and `LinkedHashMap`.
- Traverse map keys and values equally for references, cycles, and deletion integrity; reject concrete declared collection field types while allowing compatible runtime implementations.
- Preserve concrete runtime class identity and include inherited fields in versioned schemas.
- Hydrate records through exact canonical constructors and POJOs through no-arg construction followed by field writes.
- Require public model types and constructors as the normal contract.
- Require qualified `opens` for private POJO state, delegated from the API module to `ozimdb.internal.schema`, which owns hydration.
- Avoid `Unsafe`, `--add-opens`, and implicit service discovery.
- Ignore static and synthetic fields always; omit Java-`transient`, `org.ozim.db.api.schema.Transient`, and programmatically transient POJO members. Registration is opt-in, POJO getters require explicit exact backing-`Field` bindings, and contradictory omission/persistence declarations fail closed.
- Support records and POJOs first; defer arbitrary immutable-class construction.
- Guarantee acyclic graphs, shared managed-object references, POJO cycles, and mixed POJO/record cycles only when every actual directed cycle contains a supported POJO shell; reject all-record and container-only cycles atomically at persist/hydration with `UNSUPPORTED_GRAPH_CYCLE`.
- Validate the final post-migration graph before Java materialization, preallocate all reachable supported POJO shells, then construct records lazily; raw reconstruction and export remain class-independent.
- Reject persisted final instance fields on ordinary POJOs at registration with `FINAL_POJO_FIELD_UNSUPPORTED`; records remain canonical-constructor-only, and static/transient/synthetic finals remain non-persisted.
- Always run exact record canonical or POJO no-arg constructors; fail constructor rejection, observable record normalization, and adapter round-trip mismatch after post-Upcaster whole-graph validation, while limiting POJO guarantees to shell-first persisted-field restoration.
- Require every current record component to be persisted; reject non-selection, `transientField`, or `@Transient` on record components rather than inventing constructor defaults. Added components in later schema versions retain the existing Java-default evolution rule.
- Support explicit persist, update, and delete operations without implicit dirty tracking or cascade deletion; update preserves the root OID/ClassId and validates the complete replacement graph. Deterministic type, attachment, and referential failures permit repair; accessor, container-value, and cycle failures make the transaction rollback-only.
- Reject deletion of an object that remains referenced through direct fields, arrays, containers, map keys/values, or present Optional values unless references are removed in the same transaction; allow mutually deleted cycles.
- Reject record-only and container-only cycles before commit/materialization; represent POJO-broken container cycles through OID back-references and duplicated structural containers without changing the version-1 value grammar.

### Built-in type adapters

- Cover primitives and wrappers, `String`, enums, `UUID`, `BigDecimal`, `BigInteger`, and `Optional`.
- Cover one-dimensional primitive and object arrays; represent multidimensional arrays through nested object arrays.
- Cover logical `List`, `Set`, and `Map` contents while preserving list encounter order.
- Cover `Instant`, `Duration`, `Period`, `LocalDate`, `LocalDateTime`, `LocalTime`, `OffsetDateTime`, `OffsetTime`, `ZonedDateTime`, `ZoneId`, and `ZoneOffset`.
- Require explicit custom adapters for other JDK or application types. Adapter identity is `(AdapterId, version)`; adapters statically declare their persisted SchemaType/enum vocabulary, and descriptor/opaque/export metadata retains the exact pair.
- Treat adapter-tagged opaque bytes as scalar leaves; adapters must not emit OID references or hide managed objects, and every graph edge must use an explicit registered reference field or supported container. Adapter ID/version changes require schema migration; missing executable adapters never blocks raw recovery/export/restore.

### Schema catalog and evolution

- Require explicit class registration before persistence.
- Assign stable class and field IDs and retain immutable versioned schema descriptors with recursive `ReferenceType(ClassId)` leaves and registered direct application-superclass identity; `null` means direct `Object` or `java.lang.Record`.
- Separate Durable Schema Descriptors and Durable Catalog Bindings from Runtime Java Bindings; persist/export only class-independent schema facts and current ClassId/version/informational binary name, never accessor mappings or hydration capability.
- Persist schema descriptors in checkpoints and schema-change mutation records.
- Reference the persisted schema version from every object record.
- Apply lazy read evolution for added fields, removed fields, and safe `int` to `long` widening.
- Upgrade evolved records to the latest schema on their next write.
- Fail unsafe or ambiguous changes with migration-required errors.
- Support ordered class and field rename rules; pure renames update current binding metadata atomically without new Schema Versions or historical rewrites.
- Require explicit idempotent re-registration of current Java schema bindings on open; runtime accessor mappings, record/POJO strategy, finality, and constructor capability are reconstructed without persisting method names. Capability-only rebinds do not create Schema Versions, while reference-target or hierarchy changes require migration.
- Require complete offline `SchemaBindings` with explicit `FieldId`/accessor mappings and the target version visible at the selected Historical State; snapshots pin one runtime binding generation per ClassId.
- Run explicit migrations through a class-independent typed intermediate representation.
- Treat enum additions as compatible and enum renames/removals as explicit migrations.
- Preserve historical schema and raw enum names for export even when classes or constants disappear.
- Allow historical export without domain classes; fail Java hydration explicitly when a class is unavailable.

### Query and indexing

- Use functional field references and composable predicates and sorters; direct instance method references bind eagerly to snapshot-pinned ClassId/FieldId metadata, never to textual names.
- Plan queries deterministically without statistics over exact registered ClassId roots and pinned schema/index/tokenizer catalogs, including staged write-overlay changes.
- Use SQL three-valued logic for comparisons and `AND`/`OR`/`NOT`; `WHERE` retains only `TRUE`, null comparison operands are rejected, and `isNull`/`isNotNull` are total.
- Support equality, range, `AND`, `OR`, `NOT`, sorting, and pagination.
- Materialize snapshot-consistent result lists.
- Define non-unique single-field, composite, and full-text indexes programmatically.
- Apply index changes transactionally before commit publication; derive durable records from the final schema/index overlay in canonical schema→drop→define→object order.
- Treat IndexId as structural definition identity. Pure renames retain it; valid retypes rebuild fully; structurally invalid indexes are dropped whole automatically and never shrunk or name-rebound.
- Retain old derived-index generations for pinned snapshots/plans; keep semantically unavailable indexes internally pending/unusable with safe scan fallback without blocking raw recovery.
- Rebuild indexes from authoritative current state during recovery when executable semantics are available, and retain pending definitions otherwise.
- Support only the fixed ordered-key SchemaType set and comparators from Index Key Type and Comparator Contract; codec canonical bytes are not query order, no custom comparator SPI exists, and v1 comparator semantics are immutable.
- Use numeric BigDecimal equality/order, unsigned UUID/byte-array order, UTF-8 string/enum order, total Float/Double order with canonical NaN and distinct signed zero, and the fixed temporal comparators; excluded types remain equality-only.
- Require 2..32 distinct ordered-eligible FieldIds in declared composite order; use composite indexes only for a contiguous leading equality prefix followed by at most one range constraint on the next key, with all other predicates residual.
- Restrict full-text indexes to strings; null full-text fields are `UNKNOWN`, invalid/zero-token terms fail query construction, and scan fallback tokenizes non-null strings without requiring an index.
- Lowercase with `Locale.ROOT` and split on non-letter/non-number Unicode characters.
- Default multiple full-text terms to AND, support explicit OR, and exclude phrase/prefix search.
- Intersect all usable index candidates for `AND`; union `OR` candidates only when every branch is complete, otherwise scan; use safe null-test/double-negation normalization but no general index complements for `NOT`.
- Use deterministic static planner rules with snapshot-scan fallback; index candidates must be a superset of `TRUE` rows, and exact 3VL residual filtering runs before sorting, offset, and limit.
- Represent null as a first-class logical index key state without sentinels; full-text indexes match the query tokenizer by `TokenizerId`.
- Place nulls first ascending and last descending, and append implicit `Oid ASC` as the final sort key for stable pagination.
- Hydrate only the selected page after filtering, sorting, and pagination; a hydration failure returns no partial list and off-page roots are not constructed.

### History and offline tooling

- Use engine-assigned wall-clock commit timestamps with transaction ID as tie-breaker.
- Resolve timestamp targets to the latest commit at or before the target; resolve transaction IDs exactly.
- Reconstruct offline state read-only from the newest eligible valid final Checkpoint Generation plus subsequent committed records; valid directory-synced finals remain eligible even when a newer Manifest no longer references them.
- Export deterministic JSON containing format version, schema descriptors, target-visible index definitions, OID-keyed objects, typed values, and transaction metadata; offline reconstruction/export remains independent of executable index semantics.
- State Restore preserves target-visible IndexIds and index high-water internally, rebuilds semantically available indexes, and retains custom-tokenizer or migration-dependent definitions as pending rather than substituting semantics.
- Verify source integrity before restore, require an empty destination, preserve OIDs, and publish only after durable completion.
- Provide `verify`, `export`, and `restore` CLI commands over the shared Java API.

### Cryptographic integrity

- Fix integrity mode at database creation.
- Support `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN`.
- Use SHA-256 and canonical binary transaction metadata with ordered payload digests.
- Begin the chain from a fixed domain-separated genesis hash.
- Sign every commit with pure Ed25519 in signed mode.
- Require `jdk.crypto.ec` or equivalent Ed25519 capability and fail closed when unavailable.
- Persist algorithm IDs and raw cryptographic values rather than provider or KeyStore implementation details.
- Keep private keys outside the database directory and accept explicit key material or a Java KeyStore through a provider interface.
- Include key ID and public-key fingerprint in signed records and resolve them against externally trusted public keys.
- Support one active signing key and multiple verification keys; defer automatic signing-key rotation.
- Checksum checkpoint snapshots and manifests and sign published manifests in signed mode.
- Use the canonical chain, key-identity, signature-placement, and verification-report contract defined by [Integrity Format and Keys](issues/09-integrity-format-and-keys.md).
- Stop verification at the first invalid committed record and report its exact location without silent repair.

### Delivery structure

- Organize implementation into foundation, durable core, graph/schema, query/index, history/audit, and hardening milestones.
- Require executable acceptance tests at every milestone gate and rerun all prior gates from a clean build.
- Run benchmark Smoke from every clean acceptance build; run the Full benchmark bundle explicitly for release/baseline evidence.
- Establish three credible Full benchmark baseline runs before choosing numerical performance targets; slowness alone is not a gate before thresholds exist.
- Require the full crash matrix, concurrency suite, schema conformance suite, offline verifier, examples, API compatibility, platform qualification, and benchmark evidence before final completion.

## Testing Decisions

### What makes a good test

- Test externally visible behavior and contractual outcomes rather than private implementation details.
- Assert transaction visibility, durability, recovery, identity, schema compatibility, query equivalence, integrity verification, and API errors.
- Prefer deterministic scenarios with explicit preconditions and observable postconditions.
- Avoid tests that merely mirror internal method calls or assert specific data structures without a behavioral reason.
- Make failure tests prove both the operation order and the recovered state.

### Test seams

- Use the public Java API as the primary conformance seam: open a database, create sessions, execute transactions, persist and query graphs, close, reopen, and verify behavior.
- Use one narrow durable-storage seam only for deterministic write, truncation, force, rename, directory-sync, lease, and publication failures.
- Exercise offline behavior through the shared offline Java API; add thin CLI smoke tests for command routing, reports, and exit codes.
- Do not expose storage internals through the public API merely to make tests convenient.

### Modules and suites

- API module: builder, lifecycle, session and transaction contracts, exception taxonomy, and thread-confinement behavior.
- Storage module: record framing, commit binding, segment rotation, force ordering, checkpoint publication, crash-tail handling, corruption detection, and recovery.
- Schema module: registration, stable IDs, record/POJO hydration, adapters, graph identity, cycles, schema retention, lazy evolution, and upcasters.
- Query module: predicate semantics, sorting, pagination, null ordering, scan fallback, planner selection, and index equivalence.
- History module: transaction and timestamp reconstruction, deterministic export, OID-preserving restore, and missing-class behavior.
- Crypto module: known SHA-256 and Ed25519 vectors, canonical signing bytes, key lookup, checkpoint signatures, tamper localization, and fail-closed configuration.
- CLI module: `verify`, `export`, and `restore` routing, stable reports, explicit destinations, and nonzero failure exits.
- Test-support module: deterministic durable-storage fault driver and reusable conformance fixtures.

### Required test classes

- Crash matrix at every write, truncation, file-force, rename, directory-sync, checkpoint, and lock-release boundary, including BEGIN reservation/force/rotation, partial BEGIN/COMMIT/ABORT, empty reserved transactions, crash-after-truncate-before-ABORT, read-only classification, and durability-confirmation barriers.
- Multi-segment transactions, including aborted transactions spanning sealed segments.
- Full-length bad-CRC records and incomplete trailing records.
- Concurrent readers and serialized writers with snapshot assertions.
- Graph identity, shared managed-object references, container alias loss, acyclic record DAGs, null-terminated recursive records, POJO self/multi-node cycles, mixed cycles, internal record-only subcycles, container/array/Optional edges, inheritance, deletion integrity, migration-introduced cycles, and all-or-nothing hydration failure.
- Public `@Transient` targets/retention; opt-in POJO selection; exact backing-Field/accessor binding; static/transient/synthetic exclusions; omission conflicts; inheritance/overrides/bridges; strict record-component persistence; atomic diagnostics; historical raw access; live/offline failure; rebinding; and constructor interaction.
- Passive, validating, normalizing, and rejecting record/POJO constructors; post-Upcaster whole-graph fidelity; adapter round trips; reference mutation by OID; derived POJO state; no retry; and offline adapter provisioning.
- FieldAccessor binding for records, POJO getters, inheritance, overrides, generics/bridges, renames, classloaders/module layers, reusable FieldRefs, eager failure, startup re-registration, and named-module callsite opens; safe synthetic/hidden lambda capture; custom-implementation rejection; API raw-token capture; engine-mediated schema normalization; exact registered-class resolution; and capturing-class-independent equality.
- Durable descriptor/catalog-binding/runtime-binding separation; recursive reference targets; registered superclass chains; exact and capability-only rebinds; snapshot-pinned binding generations; complete offline SchemaBindings; classloader replacement/conflict; and raw-only behavior when Java capability is unavailable.
- Complete 3VL truth tables; null operand rejection; full-text null/zero-token handling; indexed/residual/scan equivalence; OR/NOT candidate safety; composite nulls; and residual-before-pagination behavior.
- Deterministic no-statistics plans; exact-ClassId roots; duplicate indexes; contradictory ranges; custom tokenizer matching; OID tie-breaking; page-only hydration; staged catalog capture; and internal plan inspection without constructor execution.
- Schema addition, removal, rename, widening, unsafe rejection, enum evolution, missing classes, and multi-version migration composition.
- Golden binary vectors for every SchemaType/IRValue/temporal form; catalog/index/object payloads; deterministic checkpoint chunking; canonical binary versus JSON ordering; adapter ID/version migration; malformed tags/lengths/reserved/trailing data; type/adapter mismatch; overflow/nesting limits; and all-or-nothing decode.
- Query/index equivalence for every supported predicate, composite prefix, sort direction, null ordering, and full-text combination.
- Comparator vectors for every eligible/ineligible SchemaType, NaN/signed zero, BigDecimal scale, UUID high bits, byte arrays, Unicode/enum order, temporal offsets, composite arity/duplicates, adapter-declared types, and schema-evolution eligibility transitions.
- Index evolution across rename/removal/transient/retype/enum/adapter/hierarchy changes; whole-index drops; full null-aware rebuilds; final-overlay net diffs; pending/unusable fallback; old snapshot retention; IndexId non-reuse/high-water; crash recovery; and offline/restore behavior.
- Offline reconstruction by transaction ID and timestamp, deterministic export, integrity-first restore, and OID preservation.
- JPMS tests for exported and opened model packages, API-mediated opening, correct/missing/wrong-target callsite opens, non-exported open callsites, custom accessor rejection, classloader/module-layer isolation, sole-EngineProvider behavior, security-cause preservation, and absence of unsafe or JVM opening workarounds.
- Clean-build verification on each qualified runtime and filesystem profile.
- Creation path classification, parent synchronization, under-lease capability probing, partial-genesis fail-closed behavior, close-time ABORT failure, poisoned checkpoint joining, concurrent/idempotent close, and ambiguous lease/channel cleanup.

### Prior art

- No implementation or test suite exists yet; this specification establishes the initial conformance and fault-injection prior art.
- Research/prototype branches contain validated Java 17 probes for durability, JPMS hydration, cryptographic primitives, query shape, and named-module accessor extraction, but those probes are evidence rather than production test code.

## Out of Scope

- Client-server or network access.
- Concurrent multi-process writers.
- SQL or a text query language.
- Distributed replication.
- Encryption at rest.
- Unique constraints.
- Live datasets larger than JVM heap.
- Disk-backed current-state pages or persistent secondary-index files.
- Automatic signing-key rotation.
- Destructive mutation-log compaction.
- Arbitrary immutable-class construction beyond records and accessible no-arg POJOs.
- Phrase search, prefix search, stemming, and accent folding.
- Java native serialization.
- `sun.misc.Unsafe`, deprecated JVM internals, and `--add-opens` workarounds.
- Hardware security modules, PKCS#11, FIPS-specific provider qualification, and non-exportable-key guarantees until separately validated.
- Network, FUSE, tmpfs, removable, and unqualified virtual-storage durability claims.
- Strict Windows durable open, export, and State Restore until a separate qualified NTFS/native effort meets the re-entry criteria in Windows Directory Durability Posture; read-only offline verification, reconstruction, and materialization remain allowed without durability claims.
- Record-only object-graph cycles until a future safe explicit construction mechanism is introduced; every guaranteed MVP cycle must contain a supported POJO shell.
- Reflective reconstruction of persisted final POJO fields until a future JVM/platform contract proves safe pre-publication writes without `Unsafe`, `--add-opens`, constant-folding hazards, or constructor escape.
- Constructor bypass, alternate-constructor selection, and a general graph-aware object-factory SPI until a future explicit construction contract is introduced.
- Name-based field inference, global binary-name binding caches, arbitrary accessor lambdas, and automatic rebinding of removed Java symbols.

## Further Notes

- The authoritative domain vocabulary is in `GLOSSARY.md`; architectural decisions are in the ADR series.
- Research is complete for JDK crypto primitives, JPMS hydration, and Java 17 durability semantics. The research branches remain local because no Git remote is configured.
- All architecture decision gates are resolved. Implementation must follow [Milestone Acceptance Gates](issues/14-milestone-acceptance-gates.md) and must not silently choose policy.
- Foundation work may begin immediately from the [implementation handoff](../../docs/delivery/implementation-handoff.md); later milestones require prior-gate evidence.
- Strict durability is a qualified capability claim, not a promise that every Java 17 filesystem or storage device honors power-loss barriers.
- Strict Windows durable open, export, and State Restore fail fast with `DURABILITY_UNSUPPORTED` before filesystem side effects; read-only offline verification, reconstruction, and materialization remain available without a durability claim.
- The final implementation is complete only when every milestone acceptance gate passes, the full evidence bundle is retained, and every claimed strict-local platform is separately qualified.
