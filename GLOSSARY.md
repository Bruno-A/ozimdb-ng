# OZimDB

OZimDB is an embedded object database that persists Java object graphs inside a JVM-owned local directory with durable history and snapshot-consistent reads.

## Language

**Abort Record**:
The durable terminal that marks a reserved transaction abandoned without applying its mutations.
_Avoid_: Rollback marker, cancelled commit

**Capability Probe**:
The forced-and-replaced probe-file sequence a new database runs under the Directory Lease to prove the filesystem honors the required durability operations.
_Avoid_: Filesystem test, smoke write

**Chain Head**:
The SHA-256 value that commits to an ordered prefix of committed transaction metadata.
_Avoid_: Hash head, chain digest

**Checkpoint**:
A durable full snapshot of current database state used to accelerate recovery.
_Avoid_: Backup, savepoint

**Checkpoint Generation**:
One unique immutable checkpoint in an increasing sequence; a complete valid final whose name is directory-synced remains eligible for verified Offline History even when no longer Manifest-referenced.
_Avoid_: Checkpoint version, snapshot number

**Database UUID**:
The stable random identity of one database directory.
_Avoid_: Database ID, store UUID

**Commit Record**:
The durable record that makes all preceding mutation records in one transaction visible as a single committed unit.
_Avoid_: Commit marker, transaction footer

**Transaction Reservation**:
The durable BEGIN record that consumes a transaction ID before the transaction is exposed, requiring exactly one later COMMIT or ABORT terminal.
_Avoid_: ID allocation, transaction placeholder

**Commit Timestamp**:
The engine-recorded wall-clock time associated with a committed transaction.
_Avoid_: Event time, write time

**Creation Residue**:
Recognized non-authoritative probe, temporary, or `LOCK` files left by a failed creation; retained and retryable, never authoritative.
_Avoid_: Garbage, leftovers

**Current State**:
The latest committed object graph and its derived query structures.
_Avoid_: Live state, present state

**Database Directory**:
The local filesystem directory exclusively owned by one running database instance.
_Avoid_: Database file, store folder

**Historical State**:
The committed database state reconstructed as of a selected transaction or time.
_Avoid_: Past state, old snapshot

**History Target**:
A selector that resolves to one committed point in a database's history, either an exact transaction or the latest commit at or before an instant.
_Avoid_: Point in time, time selector

**Export Document**:
A deterministic, versioned JSON representation of one Historical State, its visible Schema Catalog, and typed object values.
_Avoid_: Dump, backup

**State Restore**:
Creation of a new database from a verified Historical State, preserving OIDs and the OID high-water mark while assigning new database and transaction identities.
_Avoid_: Backup restore, history clone

**Materialized History**:
An all-or-nothing Java object view of a Historical State that preserves OID identity and supported graph topology.
_Avoid_: Hydrated snapshot, object dump

**Genesis Hash**:
The domain-separated SHA-256 value from which a database's hash chain begins.
_Avoid_: Initial hash, chain root

**Integrity Mode**:
The configured tamper-evidence policy for history: none, hash-chained, or signed hash-chained.
_Avoid_: Security mode, audit level

**Intermediate Representation**:
A class-independent typed representation used to migrate persisted values before Java object construction.
_Avoid_: DTO, raw object

**Key ID**:
An opaque externally assigned identifier that selects a trusted cryptographic key.
_Avoid_: Key name, key alias

**Manifest**:
The durable publication record that identifies the authoritative checkpoint for a database.
_Avoid_: Catalog pointer, current-state header

**Migration Path**:
An explicit ordered sequence of Upcasters that transforms a value between two Schema Versions.
_Avoid_: Converter chain, migration graph

**Mutation Log**:
The append-only history of mutation and commit records used for recovery, audit, and time travel.
_Avoid_: WAL, transaction log

**Offline History**:
A read-only, verified view of a quiescent Database Directory used for reconstruction, export, and State Restore.
_Avoid_: Backup session, audit connection

**Managed Object**:
A registered POJO or record represented in persistent state by an OID and referenced by OID edges.
_Avoid_: Embedded value, graph node without identity

**Structural Container**:
An array, `List`, `Set`, `Map`, or `Optional` value encoded by its contents rather than by a durable identity; container aliasing is not preserved.
_Avoid_: Managed collection, container entity

**Graph Identity**:
The engine's mapping from Java reference identity to a managed object's OID, independent of domain `equals` and `hashCode`.
_Avoid_: Value equality, object equality

**Graph Attachment**:
The ownership relationship between a managed Java object instance and the Session/WriteTransaction allowed to reuse or update its OID.
_Avoid_: Object equality, implicit adoption

**Object Identifier (OID)**:
A stable engine-assigned identity for a persisted object, independent of its Java fields or equality methods.
_Avoid_: Primary key, object handle

**Supported Cycle**:
A reference cycle in which every actual directed cycle contains at least one POJO shell that can be constructed before its persisted fields are populated; structural containers are transparent but are not themselves shells.
_Avoid_: Mixed cycle, safe cycle

**Record-Only Cycle**:
A reference cycle composed entirely of immutable records or immutable wrappers, with no POJO shell to break canonical-constructor dependency.
_Avoid_: Immutable cycle, recursive record graph

**Read Snapshot**:
A consistent view of committed state pinned for the lifetime of one read transaction.
_Avoid_: Read view, snapshot isolation unit

**Public-Key Fingerprint**:
A domain-separated SHA-256 digest of a raw public key and its algorithm identifier, used to detect key substitution.
_Avoid_: Key hash, thumbprint

**Query**:
An immutable description of object selection, ordering, and pagination bound to one Read Snapshot.
_Avoid_: Live cursor, statement

**Query Predicate**:
A typed condition used to select objects from one Read Snapshot.
_Avoid_: Stringly typed condition, ad hoc filter

**Predicate Truth Value**:
The three-valued result of a Query Predicate: true, false, or unknown; only true rows satisfy a query.
_Avoid_: Match flag, boolean result

**Residual Filter**:
The exact predicate evaluation applied to index candidates before result sorting and pagination.
_Avoid_: Post-filter, candidate check

**Query Plan**:
A deterministic, snapshot-pinned description of candidate narrowing, residual filtering, ordering, pagination, and page materialization for a Query.
_Avoid_: Execution trace, cost estimate

**Null-Aware Index**:
An index whose logical key model distinguishes a null field value from an absent row or unused sentinel.
_Avoid_: Optional index, nullable key

**Materialized Query Result**:
A fixed list of objects produced by evaluating a Query against one Read Snapshot, unaffected by later commits.
_Avoid_: Live result set, cursor

**Class ID**:
The stable engine-assigned identity of a persisted class across renames and Schema Versions.
_Avoid_: Class name, type ID

**Field ID**:
The stable engine-assigned identity of a persisted field within a class across renames and Schema Versions.
_Avoid_: Property ID, column ID

**Final POJO Field**:
An instance field declared final on an ordinary POJO; persisted final POJO fields are unsupported because hydration does not reconstruct them reflectively.
_Avoid_: Immutable field, constant field

**Transient Field**:
A POJO member excluded from persistence by Java `transient`, OZimDB `@Transient`, or explicit programmatic omission.
_Avoid_: Optional field, ignored column

**Record Omission**:
Excluding a record component from the persisted field set; unsupported in the MVP because canonical construction requires every component and no omission-default SPI exists.
_Avoid_: Transient record component, defaulted component

**Constructor Invariant**:
A validity or normalization rule enforced by a domain constructor; hydration runs the exact constructor and fails closed when a record constructor rejects or observably changes persisted values.
_Avoid_: Object invariant, validation hook

**Accessor Capture**:
API-owned recovery of raw method identity from a JVM-generated serializable lambda before exact schema binding.
_Avoid_: Durable accessor identity, lambda persistence

**Field Reference**:
A typed reference that binds a current Java accessor to stable Class ID and Field ID metadata within a pinned schema snapshot, without using textual names as durable identity.
_Avoid_: Property name, stringly typed field

**Durable Schema Descriptor**:
The immutable, class-independent description of a persisted class version, including stable field identities, logical types, reference targets, and direct superclass identity.
_Avoid_: Java schema, runtime binding

**Durable Catalog Binding**:
The snapshot-pinned catalog association of a Class ID with its target Schema Version and informational current Java binary name.
_Avoid_: Accessor map, runtime binding

**Runtime Java Binding**:
The explicitly reconstructed association of retained Class/Field IDs with exact Java classes, modules, classloaders, accessors, construction strategy, and hydration capabilities.
_Avoid_: Durable schema, name-based mapping

**Reference Target**:
The stable Class ID that a managed-reference schema leaf requires its referenced object to belong to.
_Avoid_: Java type name, polymorphic target

**Adapter Identity**:
The durable pair of adapter ID and version that defines a custom value codec's persisted semantics.
_Avoid_: Adapter class name, executable instance

**Canonical Value Encoding**:
The unique tagged binary representation of a persisted IR value, independent of Java container implementation or encounter order where order is not semantic.
_Avoid_: Java serialization, physical index layout

**Schema Catalog**:
The retained collection of class identities, field identities, types, and schema versions used to interpret persisted objects.
_Avoid_: Metadata registry, class map

**Persisted Comparator**:
The fixed durable equality/order relation for an index-eligible persisted type, independent of Java natural ordering and codec byte order.
_Avoid_: Custom comparator, physical sort key

**Ordered Index Key**:
A persisted value whose SchemaType has a fixed total comparator and can participate in equality/range index probes.
_Avoid_: Any comparable Java value, codec sort key

**Index Definition Identity**:
The stable structural identity of an index: owner Class ID, kind, ordered Field IDs, and tokenizer identity.
_Avoid_: Index name, physical index layout

**Index Rebuild**:
All-or-nothing reconstruction of derived index state from authoritative snapshot-target values.
_Avoid_: Index repair, incremental maintenance

**Pending Index**:
A structurally valid retained index definition whose derived state is temporarily unusable because executable semantics are unavailable.
_Avoid_: Broken index, corrupt catalog

**Index Catalog**:
The retained index definitions that belong to a database state, independent of their rebuilt data structures.
_Avoid_: Index metadata, index snapshot

**Schema Version**:
A specific version of a class's persisted structure.
_Avoid_: Class version, revision

**Acceptance Gate**:
A milestone boundary that requires all prior and current executable evidence to pass before implementation proceeds.
_Avoid_: Checklist suggestion, optional review

**Clean Build**:
A reproducible build and acceptance execution from committed source, pinned tools, isolated fixtures, and no reused local outputs or configuration.
_Avoid_: Developer-local build, incremental success

**Qualified Platform**:
A recorded runtime, filesystem, and device combination with separate real-storage evidence supporting a strict durability claim.
_Avoid_: Supported operating system, assumed filesystem

**Session**:
The owner of object attachment and transaction creation for one database user.
_Avoid_: Connection, context

**Signature Envelope**:
Versioned metadata and a raw signature that bind a signed artifact to an externally trusted key identity.
_Avoid_: Signature blob, key envelope

**Upcaster**:
An explicit transformation that converts a value from one schema version to another through the intermediate representation.
_Avoid_: Converter, migration hook

**Upcaster ID**:
The stable identity of a versioned Upcaster step recorded in a Migration Path.
_Avoid_: Converter ID, migration hook ID

**Verification Report**:
A deterministic, versioned account of database integrity checks and the first failure encountered, if any.
_Avoid_: Audit report, verification result

**Write Overlay**:
A transaction-private view of staged mutations that is invisible to readers until commit.
_Avoid_: Dirty set, pending state

**Crash Tail**:
Incomplete uncommitted bytes after a durable Transaction Reservation or its complete mutation frames, before a valid COMMIT or ABORT terminal.
_Avoid_: Broken tail, partial transaction

**Directory Lease**:
The exclusive ownership grant held by one live JVM over a database directory.
_Avoid_: Database lock, ownership token

**Durability Profile**:
A qualified platform and filesystem configuration under which OZimDB supports its strict durability guarantees.
_Avoid_: Storage mode, compatibility level

**Unknown Publication Outcome**:
A state in which a durability operation may have taken effect but the engine cannot determine the result.
_Avoid_: Uncertain commit, maybe state

**Recovery Confirmation**:
The post-recovery barrier pass that re-establishes durability of the authoritative recovery path before writes resume.
_Avoid_: Readback check, reconciliation scan
