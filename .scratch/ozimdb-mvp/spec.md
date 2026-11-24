# OZimDB MVP — Validated Architecture Baseline

This document records the architecture and scope confirmed during Wayfinder charting. Open design details live in the decision tickets indexed by `map.md`.

## Destination

Produce a decision-complete architecture and implementation roadmap for a modern embedded Java 17+ object database, ready for implementation handoff.

## Scope

- Embedded, in-process database backed by a local directory.
- One JVM owns a database directory at a time; offline tools open it only while the database is closed.
- SWMR concurrency with snapshot-isolated readers and serialized writers.
- ACID durability, deterministic crash recovery, and configurable cryptographic auditability.
- Standard POJOs and records without mandatory base classes or annotations.
- Complete object-graph identity, schema evolution, indexing, querying, history, export, and restore for the MVP.

## Explicit non-goals

- Client-server or network access.
- Concurrent multi-process writers.
- SQL or a text query language.
- Distributed replication.
- Encryption at rest.
- Unique constraints.
- Live datasets larger than JVM heap.
- Automatic signing-key rotation.
- Destructive mutation-log compaction.
- Arbitrary immutable-class construction beyond records and accessible no-arg POJOs.
- Lucene-level phrase search, prefix search, stemming, or accent folding.
- Java native serialization.

## Build and module baseline

- Gradle with Kotlin DSL.
- Java 17 source and runtime baseline using `--release 17`.
- JUnit 5 is the only mandatory third-party dependency.
- Small multi-module layout aligned to API, schema, storage, query, history, crypto, CLI, and test-support boundaries.
- Dependencies flow inward toward the public API contract.
- Type adapters, integrity providers, and tokenizers use explicit programmatic registries rather than implicit service discovery.

## Runtime and public API

- Core public vocabulary: `Database`, `Session`, `ReadTransaction`, `WriteTransaction`, `Oid`, and `TransactionId`.
- Reads and writes use explicit transaction objects with try-with-resources.
- `Database` is thread-safe; sessions and transactions are thread-confined.
- A second writer waits on a fair acquisition lock with a configurable timeout.
- A read transaction pins one consistent snapshot and releases it on close.
- A write transaction reads its own staged mutations through a private overlay.
- Closing a database refuses while transactions are active and releases the directory lock.

## Storage and durability

- Append-only segmented mutation log plus immutable full checkpoints.
- Live object state and indexes are memory-resident; checkpoints are authoritative durable current state.
- Indexes are derived state and are rebuilt during recovery.
- The complete append-only history is retained; checkpoints only accelerate current-state recovery.
- OIDs and transaction IDs are positive 64-bit monotonic values persisted through transactional high-water marks.
- Transactions write mutation records followed by one commit record, fsync before publishing in-memory state, and treat missing commit records as aborted.
- WAL records use a versioned, length-prefixed envelope with transaction ID, record type, payload length, and CRC32C.
- Segments rotate at a configurable size, become immutable when sealed, and may contain transactions that span segment boundaries.
- Checkpoints run on the writer thread, pause only the writer, fsync a temporary snapshot, and publish it atomically through a manifest.
- Existing readers continue on pinned snapshots during checkpointing.
- Segment creation, sealing, checkpoint publication, and metadata changes use directory fsync where required.
- Strict mode uses a qualified storage capability profile and fails closed when directory sync, atomic publication, or another required capability is unsupported or has an unknown outcome.
- Windows strict-mode support remains open pending **Windows Directory Durability Posture**.
- Recovery accepts a valid committed prefix and treats only an incomplete uncommitted trailing record as a crash tail; corruption in committed data is fatal.
- Checkpoints reuse the schema-aware binary value codec inside a checkpoint-specific envelope.

## Object graph and schema

- Custom schema-driven binary codec; no Java native serialization.
- Persisting a root traverses its reachable graph, reuses OIDs for managed objects, allocates OIDs for new objects, and rejects ambiguous cross-session attachment.
- Records hydrate through canonical constructors; POJOs hydrate through accessible no-arg constructors.
- Private POJO state requires qualified module-level `opens` to the API module, which delegates access to the hydration module.
- Direct record-only immutable cycles, final POJO fields, and constructor invariants remain explicit policy tickets before graph/schema implementation.
- Static fields are always ignored; instance fields are ignored only when transient or annotated with `@Transient`.
- Every reference identifies its concrete runtime class; inherited fields are included in that class's versioned schema.
- Built-in adapters cover primitives and wrappers, `String`, enums, `UUID`, `BigDecimal`, `BigInteger`, `Optional`, one-dimensional primitive and object arrays, `List`, `Set`, `Map`, and the agreed `java.time` types.
- Agreed `java.time` types: `Instant`, `Duration`, `Period`, `LocalDate`, `LocalDateTime`, `LocalTime`, `OffsetDateTime`, `OffsetTime`, `ZonedDateTime`, `ZoneId`, and `ZoneOffset`.
- Multidimensional arrays are represented through nested object-array adapters.
- Classes are explicitly registered before persistence to assign stable class and field IDs.
- Schema descriptors are immutable, versioned, persisted in checkpoints and schema-change log records, and referenced by stable IDs.
- Every object record references the schema version used to persist it.
- Lazy read evolution supplies Java defaults for new fields, ignores removed fields, and safely widens `int` to `long`.
- Unsafe or ambiguous changes fail with a migration-required error.
- Enum additions are compatible; renames and removals require explicit migration, while historical export retains original names.
- Explicit migrations are ordered by source and target schema version and operate on a class-independent typed intermediate representation.
- Historical classes absent from the classpath remain exportable through retained typed representations; Java hydration fails explicitly.
- Mutations are explicit persist, update, and delete operations with no implicit POJO dirty tracking.
- Deleting an object still referenced by another live object fails unless references are removed in the same transaction; there are no cascade deletes.
- Mutations serialize in deterministic OID and field order.

## Query and indexing

- Fluent type-safe API using functional field references and composable predicates and sorters.
- Predicates support logical combinators, sorting, and pagination.
- No annotation processing, generated query classes, or text query language.
- Queries materialize snapshot-consistent result lists at execution time.
- Indexes are non-unique, explicitly defined, transactionally updated before commit publication, and rebuilt from authoritative state during recovery.
- Equality and range indexes support comparable scalar values and enums.
- Composite indexes support equality on a leading key prefix followed by at most one range constraint on the next key.
- Full-text indexes are restricted to `String` fields.
- Tokenization lowercases with `Locale.ROOT` and splits on non-letter/non-number Unicode characters; no stemming or accent folding.
- Multiple full-text terms default to AND; OR is explicit; phrase and prefix search are excluded.
- The planner uses deterministic static rules and index metadata, falling back to snapshot scans.
- Ascending sorts place nulls first; descending sorts place nulls last.

## History and offline tooling

- Commit timestamps use system wall-clock time with transaction ID as tie-breaker; timestamps are not guaranteed strictly monotonic.
- A timestamp target selects the latest commit at or before that instant; a transaction ID selects exactly that transaction.
- Offline reconstruction opens source files read-only, selects the newest checkpoint at or before the target, and replays subsequent committed records.
- Export is deterministic, self-describing JSON containing format version, schema descriptors, OID-keyed objects, typed values, and source transaction metadata.
- Restore verifies integrity first, requires an empty destination, preserves OIDs, and publishes only after the destination is durable.
- CLI commands are `verify`, `export`, and `restore`, sharing the Java API.

## Cryptographic integrity

- Modes: `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN`.
- Integrity mode is fixed at database creation.
- Hash chains use canonical binary transaction metadata and ordered payload digests, beginning from a fixed domain-separated genesis hash.
- Signed mode uses Ed25519 and signs every commit in the MVP.
- Keys are supplied through a provider interface backed by explicit material or a Java KeyStore; private keys stay outside the database directory.
- Signed records include key ID and public-key fingerprint.
- One active signing key and multiple verification keys are supported; automatic signing-key rotation is deferred.
- Checkpoint manifests and snapshots carry checksums; signed mode also signs the published checkpoint manifest.
- Startup and offline verification stop at the first invalid committed record and report its location; there is no silent skip or repair.

## Reliability and delivery

- Deterministic crash injection covers writes, truncation, fsync, rename, and directory sync failures.
- Conformance suites cover graph identity and cycles, schema evolution, query/index equivalence, concurrency, and offline verification.
- Benchmark suites are established before numerical performance targets.
- Six milestone gates: foundation, durable core, graph/schema, query/index, history/audit, and hardening.
- Final completion requires the crash matrix, concurrency tests, schema conformance suite, offline verifier, examples, and benchmarks to pass from a clean build.
