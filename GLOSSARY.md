# OZimDB

OZimDB is an embedded object database that persists Java object graphs inside a JVM-owned local directory with durable history and snapshot-consistent reads.

## Language

**Abort Record**:
A durable boundary that marks a transaction abandoned without applying its mutations.
_Avoid_: Rollback marker, cancelled commit

**Chain Head**:
The SHA-256 value that commits to an ordered prefix of committed transaction metadata.
_Avoid_: Hash head, chain digest

**Checkpoint**:
A durable full snapshot of current database state used to accelerate recovery.
_Avoid_: Backup, savepoint

**Checkpoint Generation**:
One unique immutable checkpoint in a sequence of published snapshots.
_Avoid_: Checkpoint version, snapshot number

**Database UUID**:
The stable random identity of one database directory.
_Avoid_: Database ID, store UUID

**Commit Record**:
The durable record that makes all preceding mutation records in one transaction visible as a single committed unit.
_Avoid_: Commit marker, transaction footer

**Commit Timestamp**:
The engine-recorded wall-clock time associated with a committed transaction.
_Avoid_: Event time, write time

**Current State**:
The latest committed object graph and its derived query structures.
_Avoid_: Live state, present state

**Database Directory**:
The local filesystem directory exclusively owned by one running database instance.
_Avoid_: Database file, store folder

**Historical State**:
The committed database state reconstructed as of a selected transaction or time.
_Avoid_: Past state, old snapshot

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

**Object Identifier (OID)**:
A stable engine-assigned identity for a persisted object, independent of its Java fields or equality methods.
_Avoid_: Primary key, object handle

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

**Materialized Query Result**:
A fixed list of objects produced by evaluating a Query against one Read Snapshot, unaffected by later commits.
_Avoid_: Live result set, cursor

**Class ID**:
The stable engine-assigned identity of a persisted class across renames and Schema Versions.
_Avoid_: Class name, type ID

**Field ID**:
The stable engine-assigned identity of a persisted field within a class across renames and Schema Versions.
_Avoid_: Property ID, column ID

**Field Reference**:
A typed reference to a persisted field that does not depend on its textual name.
_Avoid_: Property name, stringly typed field

**Schema Catalog**:
The retained collection of class identities, field identities, types, and schema versions used to interpret persisted objects.
_Avoid_: Metadata registry, class map

**Schema Version**:
A specific version of a class's persisted structure.
_Avoid_: Class version, revision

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
Incomplete uncommitted records after the last valid committed prefix of the mutation log.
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
