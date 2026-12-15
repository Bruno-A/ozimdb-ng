# OZimDB Public API and JPMS Contract

Status: accepted
Date: 2026-11-25
Ticket: [Public API and Modules](../../.scratch/ozimdb-mvp/issues/12-public-api-and-modules.md)
Vocabulary: [GLOSSARY.md](../../GLOSSARY.md)
Foundation signatures: [Foundation Signature Addendum](foundation-signature-addendum.md)

## 1. Scope and compatibility

This contract defines the Java 17 public library surface for OZimDB 1.x. It covers package names, JPMS descriptors, public types, builders, extension points, exceptions, offline history, API-mediated module opening, and required examples.

Compatibility rules:

- Public API packages listed in section 2 are source- and binary-compatible within 1.x minor releases.
- Changes are additive and compatible. Removal or incompatible change requires a new major version.
- Public interfaces grow only through default methods or new subordinate interfaces.
- Public enum constants may be added; callers must not assume exhaustive switches are permanent.
- `org.ozim.db.api.internal`, all `org.ozim.db.internal.*` packages, implementation modules, and `ozimdb.test-support` are not compatibility API.
- CLI commands, reports, and exit codes have a separate compatibility contract.

The API uses:

- Interfaces for capabilities and extension points.
- Final immutable classes or records for values, descriptors, results, and configuration.
- Immutable builders for construction.
- No null unless explicitly documented.
- `Optional` only for optional return values or lookups, never parameters or collections.
- No third-party runtime dependency in the public API.

## 2. Packages and modules

### 2.1 Public packages

`ozimdb.api` exports exactly:

| Package | Contents |
|---|---|
| `org.ozim.db.api` | `Database`, `DatabaseBuilder`, `Session`, `ReadTransaction`, `WriteTransaction`, `Oid`, `TransactionId` |
| `org.ozim.db.api.config` | `DurabilityProfile`, `DurabilityUnsupportedReason`, `ModuleOpeningPolicy` |
| `org.ozim.db.api.query` | `Query`, `Predicate`, `FieldRef`, `FieldAccessor`, `Sort` |
| `org.ozim.db.api.schema` | Schema definitions/catalogs, IDs, `IRObject`, `IRValue`, `Upcaster`, `MigrationPath`, `SchemaBindings`, `@Transient` |
| `org.ozim.db.api.adapter` | `TypeAdapter`, `AdapterId` |
| `org.ozim.db.api.index` | Index definitions/registries/catalogs, `IndexId`, `IndexKind`, `Tokenizer`, `TokenizerId` |
| `org.ozim.db.api.integrity` | Integrity configuration, keys/providers, `VerificationReport` and report enums |
| `org.ozim.db.api.history` | `OfflineHistory`, history targets/options/results |
| `org.ozim.db.api.exception` | `OzimdbException`, category exceptions, `ErrorCode`, `OfflineHistoryException`, `OfflineErrorCode` |

`org.ozim.db.api.internal` is qualified-exported only to `ozimdb.internal.engine`. It contains `EngineProvider` and bootstrap support and is not public compatibility API.

### 2.2 Module descriptors

```java
module ozimdb.api {
    exports org.ozim.db.api;
    exports org.ozim.db.api.config;
    exports org.ozim.db.api.query;
    exports org.ozim.db.api.schema;
    exports org.ozim.db.api.adapter;
    exports org.ozim.db.api.index;
    exports org.ozim.db.api.integrity;
    exports org.ozim.db.api.history;
    exports org.ozim.db.api.exception;

    exports org.ozim.db.api.internal to ozimdb.internal.engine;
    uses org.ozim.db.api.internal.EngineProvider;
}
```

`ozimdb.api` requires only `java.base`.

```java
module ozimdb.internal.schema {
    requires ozimdb.api;
    exports org.ozim.db.internal.schema.accessor to ozimdb.internal.engine;
}
module ozimdb.internal.storage { requires ozimdb.api; }
module ozimdb.internal.query   { requires ozimdb.api; }
module ozimdb.internal.history { requires ozimdb.api; }
module ozimdb.internal.crypto  { requires ozimdb.api; }
```

> **Superseded in part.** The Durable Core import added qualified exports to `ozimdb.internal.storage` (`org.ozim.db.internal.storage.seam` to the engine and the test-side fault driver, `org.ozim.db.internal.storage.log` to the engine, and `org.ozim.db.internal.storage.publication` to the engine) and to `ozimdb.internal.crypto` (`org.ozim.db.internal.crypto.integrity` to the engine), and made `ozimdb.test.support` require `ozimdb.internal.storage`. The seam package also carries the test-side decoration registry the engine applies, so the engine exports nothing. The Foundation signature addendum §9 is the controlling text; this block remains as the Foundation baseline.

```java
module ozimdb.internal.engine {
    requires ozimdb.api;
    requires ozimdb.internal.schema;
    requires ozimdb.internal.storage;
    requires ozimdb.internal.query;
    requires ozimdb.internal.history;
    requires ozimdb.internal.crypto;

    provides org.ozim.db.api.internal.EngineProvider
        with org.ozim.db.internal.engine.EngineProviderImpl;
}
```

```java
module ozimdb {
    requires transitive ozimdb.api;
    requires ozimdb.internal.engine;
}
```

`ozimdb` exports nothing. Applications require `ozimdb`; it resolves the API and engine while keeping implementation packages hidden.

```java
module ozimdb.cli {
    requires ozimdb;
}
```

`ozimdb.test-support` is non-public test infrastructure. It may qualified-export fixtures and fault-driver packages to test modules, but has no consumer compatibility guarantee.

### 2.3 Engine bootstrap

`EngineProvider` is the sole explicit `ServiceLoader` service:

```java
public interface EngineProvider {
    Database create(DatabaseBuilder builder);
}
```

The API loads exactly one provider. Zero or multiple providers produce `ConfigurationException` with `INVALID_CONFIGURATION` and an actionable message. Requiring only `ozimdb.api` without resolving the engine is unsupported; consumers require `ozimdb`. Accessor normalization is an internal engine-to-schema collaboration carried through this bootstrap, not a second service.

User adapters, tokenizers, Upcasters, integrity providers, and schema/index definitions never use implicit service discovery.

## 3. Core lifecycle

### 3.1 Database and builder

```java
public interface Database extends AutoCloseable {
    static DatabaseBuilder builder(Path directory);
    static Database open(Path directory);

    Session session();

    @Override
    void close();
}
```

`Database` is thread-safe. `close()` is idempotent, refuses with `ACTIVE_TRANSACTIONS` while any transaction is active, invalidates idle Sessions, and joins in-flight checkpoint publication before releasing the lease. Poisoned close performs no durable write. `CLOSED` requires proven channel/lease/fair-lock cleanup; ambiguous cleanup fails with `CLOSE_FAILED` and may be retried only as idempotent resource cleanup. See [Database Creation and Close Failure Semantics](../../.scratch/ozimdb-mvp/issues/24-creation-and-close-failure-semantics.md).

```java
public final class DatabaseBuilder {
    public DatabaseBuilder leaseTimeout(Duration timeout);       // default 10 seconds
    public DatabaseBuilder writerTimeout(Duration timeout);      // default 30 seconds
    public DatabaseBuilder durabilityProfile(DurabilityProfile profile);
    public DatabaseBuilder adapter(TypeAdapter<?> adapter);
    public DatabaseBuilder tokenizer(Tokenizer tokenizer);
    public DatabaseBuilder moduleOpening(ModuleOpeningPolicy policy);
    public DatabaseBuilder integrity(IntegrityConfig config);
    public DatabaseBuilder schema(SchemaDefinition definition);

    public Database open();
}
```

Every builder method returns a new immutable builder. Negative durations and null arguments are rejected. Duplicate adapter or tokenizer IDs are rejected rather than overridden. `open()` validates complete configuration and required capabilities before authoritative storage changes.

`schema(...)` accumulates startup schema definitions. At open, after replay, each definition is resolved against the retained catalog: it must already have a retained descriptor and must reproduce that descriptor exactly. A successful startup registration publishes only the in-memory Runtime Java Binding — no accessor name is persisted and no transaction is consumed — so a read transaction of the reopened handle can hydrate durable state directly. A startup definition may also carry a `MigrationPath` to bind that path's executable upcasters for the reopened handle, provided it matches a retained durable path exactly, steps included. Drift (`SCHEMA_VERSION_CONFLICT`), a missing retained descriptor or conflicting classloader/module binding (`INVALID_SCHEMA_DEFINITION` / `MODULE_NOT_OPEN`), a startup migration path that does not match a retained path, or duplicate startup definitions fail the open atomically; no handle is returned and the Directory Lease is released. First registration of a new class is not a startup operation: it remains a write-transaction registration that durably publishes the descriptor. A startup batch may bind a subset of retained classes.

`Database.open(Path)` is equivalent to a default builder with:

- `DurabilityProfile.strictLocal()`.
- `IntegrityConfig.none()`.
- 10-second lease timeout.
- 30-second writer timeout.
- Engine-registered built-in adapters and Unicode tokenizer.
- Empty module-opening policy.

`Database.open` requires an existing real parent and creates only a missing final directory, synchronizing the parent before genesis publication. Existing empty directories initialize; valid databases reopen. Final-path symlinks, non-directories, and unrelated non-OZimDB files fail with `INVALID_DATABASE_DIRECTORY`. Partial genesis fails with `CREATION_INCOMPLETE`; retry is allowed only when no authoritative genesis artifact exists and only empty or recognized probe/`LOCK` residue remains.

The capability probe runs under the Directory Lease before the genesis pair. A probe write, force, move, or directory synchronization that fails before its effect is proved reports `IO_ERROR`; a probe that completes but cannot be verified afterwards reports `PUBLICATION_FAILED`. Both outcomes fail closed and leave only recognized probe/`LOCK` residue.

#### Platform support

`DurabilityProfile` exposes only `strictLocal()` in the MVP. It has no public constructor and no Windows, administrative, or best-effort variant.

```java
public enum DurabilityUnsupportedReason {
    WINDOWS_DIRECTORY_SYNC_UNAVAILABLE
}
```

On Windows, normal `Database.open` fails before directory creation, Directory Lease acquisition, capability probing, or authoritative writes. It throws `DurabilityException` with `DURABILITY_UNSUPPORTED` and structured context containing the profile, path, OS name, and `DurabilityUnsupportedReason.WINDOWS_DIRECTORY_SYNC_UNAVAILABLE`.

OZimDB never requests elevation and never uses volume-wide `FlushFileBuffers` as a workaround. See [Windows Directory Durability Posture](../../.scratch/ozimdb-mvp/issues/15-windows-directory-durability.md).

### 3.2 Session

```java
public interface Session extends AutoCloseable {
    ReadTransaction read();
    WriteTransaction write();

    @Override
    void close();
}
```

`Session` is thread-confined. `write()` may perform durable I/O: it appends and forces `TRANSACTION_BEGIN` before returning a `WriteTransaction`, so the returned ID and provisional OIDs are crash-durable. `close()` is idempotent, refuses while any transaction is active, and releases attachment ownership only after transactions close. There are no public attach/detach methods; object ownership is tracked by the engine. `write()` is non-reentrant: a thread that already holds the serialized writer position and starts another write transaction fails immediately with `IllegalStateException`, which is a programming error rather than bounded contention. Thread confinement is checked before lifecycle state, so a call from a thread other than the owner fails with `THREAD_CONFINEMENT_VIOLATION` even after the session or transaction closed.

### 3.3 Read transaction

```java
public interface ReadTransaction extends AutoCloseable {
    TransactionId snapshotTransactionId();

    <T> T get(Oid oid, Class<T> type);
    <T> Query<T> query(Class<T> type);
    SchemaCatalog schemas();
    IndexCatalog indexes();

    @Override
    void close();
}
```

`ReadTransaction` is thread-confined. `close()` is idempotent and releases its pinned Read Snapshot. `get` throws `EntityNotFoundException` with `ENTITY_NOT_FOUND`, or `TYPE_MISMATCH` when the OID does not identify the requested type. Queries are pinned to this transaction's snapshot.

Runtime Java Bindings are not persisted. A reopened handle starts with no binding unless startup schema definitions were supplied through `DatabaseBuilder.schema(...)`, which reconstructs the bindings of retained classes at open without persisting accessor names or consuming a transaction; a read transaction can then hydrate those classes from the snapshot it pinned. Without startup definitions, a write transaction registers the identical declaration (an idempotent rebind) before it hydrates or persists, and a read transaction hydrates only classes bound in the snapshot it pinned.

### 3.4 Write transaction

```java
public interface WriteTransaction extends AutoCloseable {
    TransactionId id();

    <T> T get(Oid oid, Class<T> type);
    <T> Query<T> query(Class<T> type);

    <T> Oid persist(T root);
    void update(Oid oid, Object replacement);
    void delete(Oid oid);

    SchemaRegistry schemas();
    IndexRegistry indexes();

    void commit();
    void rollback();

    @Override
    void close();
}
```

`WriteTransaction` is thread-confined. `get` and `query` include the private Write Overlay. `persist` traverses only descriptor-selected fields through registered getters/component accessors and returns the root OID; persisting an already attached root returns its existing OID without implicitly updating it. Managed identity uses Java reference identity plus OIDs, never domain equality. Arrays and `List`/`Set`/`Map`/`Optional` are structural values without container identity or alias preservation; map keys and values are both graph edges. Updates preserve the root OID/ClassId and validate the complete replacement graph, including cycles through already-attached objects. Deletes are explicit, non-cascading, and staged; commit validates the final overlay before appending any durable record, so a live reference from any surviving object — direct or inherited field, array element, list/set element, map key or value, or present `Optional` value — fails the commit attempt with `REFERENTIAL_INTEGRITY_VIOLATION` without appending or aborting, leaving the transaction active for repair, while a mutually referenced cycle deleted as a unit commits. Attachment ownership is session-scoped: an exact instance owned by an earlier transaction or another session fails `persist` (directly or as a reachable object) with `AMBIGUOUS_ATTACHMENT` and is reattached only through an explicit `update(OID, instance)` in its owning session; closing the owning session releases ownership. Type, attachment, and referential-integrity failures are deterministic operation failures that permit repair; graph-capture failures (`FIELD_ACCESS_FAILED`, `UNSUPPORTED_CONTAINER_VALUE`, `UNSUPPORTED_GRAPH_CYCLE`) make the transaction rollback-only and retain the original failure as the cause of later `TRANSACTION_POISONED` reports.

`commit()` returns `void`; the transaction ID is available through `id()` only after durable BEGIN. Empty commits are rejected and resolved with a forced explicit ABORT. `rollback()` discards the overlay and forces ABORT reason `1`; it is forbidden once COMMIT append begins. `close()` is idempotent; closing an uncommitted transaction durably aborts its reservation and may fail. Ambiguous BEGIN/COMMIT/ABORT outcomes poison writes until reconciliation.

A definitive failure reports the code that names its cause: `COMMIT_FAILED` for a commit that definitively cannot be written, `ROLLBACK_FAILED` for an abort that provably had no effect, and `UNKNOWN_PUBLICATION_OUTCOME` for any outcome whose durable effect cannot be proved. A handle that failed definitively re-reports that same definitive cause and never reports `DATABASE_CLOSED`, which is reserved for a known successful close.

### 3.5 Unknown outcome and recovery

An ambiguous durable outcome terminally poisons the current Database handle. Existing ReadTransactions and read-only inspection of an already-open WriteTransaction may finish; all new sessions/transactions, mutations, catalog changes, commit/rollback, and checkpoints fail with `TRANSACTION_POISONED` carrying the original failure context.

The Directory Lease remains held until close. Close while poisoned performs no durable write; resolution occurs only on the next `Database.open`, which performs read-only validation/classification, eligible repair, and a durability-confirmation pass before returning a handle. No public reconcile/status/report API is added. See [Unknown Outcome and Recovery Protocol](../../.scratch/ozimdb-mvp/issues/22-unknown-outcome-recovery-protocol.md).

### 3.6 Checkpoint behavior

Checkpoint triggering is internal/automatic with an initial cadence of 10,000 committed transactions; benchmark/test-support controls may request checkpoints, but no public checkpoint method or cadence option is added. Capture briefly takes the writer position between transaction terminals, freezes state/high-water/timestamp/sequence/signer, and releases it before file I/O. Publication is single-flight with at most one dirty follow-up, immutable generation retry, and close joining in-flight publication. See [Checkpoint Publication Concurrency and Retry](../../.scratch/ozimdb-mvp/issues/23-checkpoint-concurrency-and-retry.md).

## 4. Identifiers

`Oid`, `TransactionId`, `ClassId`, `FieldId`, and `IndexId` are final immutable `Comparable` values:

```java
public final class Oid implements Comparable<Oid> {
    public static Oid of(long value);
    public static Oid parse(String decimal);
    public long value();
}
```

- Constructors are private.
- `Oid`, `ClassId`, `FieldId`, and `IndexId` require positive values. Committed `IndexId`s are never reused; aborted uncommitted definitions may reuse their provisional IDs, and exhaustion fails with `INDEX_ID_EXHAUSTED`.
- `TransactionId` permits `0` only through `TransactionId.genesis()`.
- `toString()` emits canonical decimal text.
- `parse(String)` rejects null, blank, signed, overflowing, or otherwise invalid decimal input.

`UpcasterId`, `AdapterId`, `TokenizerId`, and `KeyId` are final immutable opaque String values with `of(String)` and `value()`. They reject null/blank values. `KeyId` additionally enforces the resolved 1–128 byte strict UTF-8 limit.

## 5. Query API

### 5.1 Field references and predicates

```java
@FunctionalInterface
public interface FieldAccessor<T, V> extends Function<T, V>, Serializable {
}

public interface FieldRef<T, V> {
    static <T, V> FieldRef<T, V> field(FieldAccessor<T, V> accessor);

    Predicate<T> eq(V expected);
    Predicate<T> ne(V expected);
    Predicate<T> gt(V expected);
    Predicate<T> ge(V expected);
    Predicate<T> lt(V expected);
    Predicate<T> le(V expected);
    Predicate<T> isNull();
    Predicate<T> isNotNull();

    Sort<T> asc();
    Sort<T> desc();
}

public interface Predicate<T> {
    default Predicate<T> and(Predicate<? super T> other);
    default Predicate<T> or(Predicate<? super T> other);

    static <T> Predicate<T> not(Predicate<? super T> predicate);
    static <T> Predicate<T> fullText(FieldRef<T, String> field, String... terms);
    static <T> Predicate<T> fullTextAny(FieldRef<T, String> field, String... terms);
    static <T> Predicate<T> fullText(FieldRef<T, String> field, Tokenizer tokenizer, String... terms);
    static <T> Predicate<T> fullTextAny(FieldRef<T, String> field, Tokenizer tokenizer, String... terms);
}
```

`FieldAccessor` is serializable only so the engine can recover normalized method identity for direct instance method references; queries and domain objects are not persisted through Java serialization. API-owned capture accepts only synthetic, hidden JVM-generated serializable lambda classes before invoking `writeReplace`, then passes an internal raw token through the existing engine bootstrap. Capturing class is diagnostic-only. Equality uses implementation class/method/signature, invocation kind, instantiated type including return type, and capture count—not lambda or capturing-class identity.

`FieldRef` remains immutable, reusable, and unbound. Schema registration maps accessors to exact flattened fields; `query(Class<T>)` captures the SchemaCatalog; `where` (including full-text predicates), `orderBy`, and `IndexRegistry.define` bind eagerly to that snapshot's `ClassId`/`FieldId`. Lambdas, static/constructor references, captures, synthetic methods, unregistered derived getters, and ambiguous bridge identities fail with `UNSUPPORTED_FIELD_ACCESSOR` or `AMBIGUOUS_FIELD_BINDING`. Durable identity never uses method/property names. See [Field Reference Binding](../../.scratch/ozimdb-mvp/issues/19-field-reference-binding.md).

`FieldRef.field(...)` performs the API-owned capture and structural validation eagerly: unsupported accessor forms fail there, before any query exists, with `QueryException` carrying `UNSUPPORTED_FIELD_ACCESSOR`, and a callsite package that is not open to `ozimdb.api` fails there with `QueryException` carrying `MODULE_NOT_OPEN` (naming the required `opens <package> to ozimdb.api` directive). The captured raw token rides on the immutable handle; no binding result is cached on it, so one handle rebinds against every snapshot it is used with.

Range and sort operations require an ordered-eligible persisted type and fail query construction with `INCOMPATIBLE_FIELD_TYPE` otherwise. Equality-only values remain ergonomic and scan-capable. Reference equality operands must resolve to one exact attached OID; detached/foreign/ambiguous operands fail `AMBIGUOUS_ATTACHMENT`. Exact eligibility and comparator semantics are fixed by [Index Key Type and Comparator Contract](../../.scratch/ozimdb-mvp/issues/31-index-key-type-and-comparator-contract.md).

`Predicate` does not expose `test`, `describe`, or `Serializable`. Full-text methods reject null or empty term arrays, null terms, and terms that tokenize to zero tokens with `QueryException`/`INVALID_QUERY`. Phrase and prefix search are not represented.

### 5.2 Sorting and queries

```java
public final class Sort<T> {
    public enum Direction { ASC, DESC }

    public FieldRef<T, ?> field();
    public Direction direction();
}

public interface Query<T> {
    Query<T> where(Predicate<? super T> predicate);
    Query<T> orderBy(Sort<T>... sorts);
    Query<T> offset(long offset);
    Query<T> limit(long limit);

    List<T> list();
}
```

`Query` is immutable and snapshot-bound. It targets the exact registered `ClassId` and captures schema, index, and tokenizer catalogs, including staged write-overlay changes. Repeated `where` calls combine with AND; repeated `orderBy` calls append lexicographic keys. Nulls sort first ascending and last descending, with implicit `Oid ASC` appended as the final tie-breaker.

`offset` and `limit` reject negative values with `IllegalArgumentException`. Zero is valid; `limit(0)` returns an empty immutable list and constructs no objects, as does an offset at or beyond the result set. `list()` evaluates the exact residual predicate over persisted values first — filtered-out rows never consume offset or limit slots, so candidate pagination is forbidden — then sorts lexicographically with the fixed persisted comparators of [Index Key Type and Comparator Contract](../../.scratch/ozimdb-mvp/issues/31-index-key-type-and-comparator-contract.md) and the implicit `Oid ASC` final key (appended also when no user sort is supplied, which keeps deep page walks repeat- and gap-free, including across tie groups split by a page boundary), then paginates, and only then hydrates the selected page. Off-page constructor, cycle, and adapter failures therefore do not fail the query (a failure to migrate a row that predicate or sort evaluation must read can, per §9.20); a hydration failure inside the selected page returns no partial list, does not retry the failed construction within that execution, and leaves the transaction usable for unaffected rows. Filtering and sorting read persisted values by Field ID at the pinned current version: a field absent from a row's stored version reads as null under automatic evolution, and a row stored below the pinned current version whose migration chain involves an executable upcaster is migrated at the intermediate level for predicate and sort evaluation — so an upcaster that rewrites a surviving field changes which rows match and how they order, index probing over stored values falls back to a scan in that case (recorded `migration`), and a missing chain or unbound executor fails the affected query with `MIGRATION_REQUIRED`/`UPCASTER_MISSING` (foundation addendum §9.20, superseding the §9.11/§9.12 stored-value boundary for executable chains). Purely automatic evolution never rewrites a surviving value, so stored evaluation and probing remain exact there. Evaluation migration constructs no Java object: only the selected page is hydrated, and off-page construction failures still cannot fail the query. It returns an unmodifiable list that remains valid after later commits and transaction close. Every query operation (`where`, `orderBy`, `offset`, `limit`, `list`) is confined to the creating transaction's owning thread with `THREAD_CONFINEMENT_VIOLATION` checked before lifecycle state, after which a closed creating transaction reports `TRANSACTION_CLOSED`.

### 5.3 Null predicate semantics

Ordinary comparisons and full-text predicates use SQL three-valued logic (`TRUE`, `FALSE`, `UNKNOWN`). A null field yields `UNKNOWN`; `WHERE` keeps only `TRUE`. `AND`, `OR`, and `NOT` preserve standard 3VL truth tables. `isNull`/`isNotNull` are total.

`eq`, `ne`, and range methods reject null operands immediately with `QueryException`/`INVALID_QUERY`. Full-text null fields are `UNKNOWN` and are never passed to the tokenizer. Full-text scan fallback tokenizes non-null strings when no index applies; `FULL_TEXT_INDEX_REQUIRED` is not part of the MVP error enum.

Index candidates must be a superset of `TRUE` rows. The exact residual predicate runs before sorting, offset, and limit, and scan fallback must return identical rows. See [Null Predicate Semantics](../../.scratch/ozimdb-mvp/issues/20-null-predicate-semantics.md).

### 5.4 Deterministic planner

Planning uses no statistics. `AND` intersects all usable index candidates; `OR` unions only when every branch has complete coverage, otherwise it scans; `NOT` uses only double-negation and null-test normalization or scans. Contradictory ranges and predicates produce an empty candidate set.

Composite indexes require a contiguous leading equality prefix plus an optional next-field range. Null is a first-class logical key state without sentinels. Full-text indexes are applicable only when their `TokenizerId` matches the query tokenizer; explicit tokenizer overloads use the supplied tokenizer, while existing overloads use the built-in tokenizer. Ticket 20 implements the single-field slice and ticket 21 completes the algebra (foundation addendum §9.14): `AND` intersects single-field, composite leading-prefix, and full-text probes (duplicates of the chosen shape included); `OR` unions only when every branch is complete, otherwise it scans; safe normalization (double negation and null-test inversion) is planner-owned for candidate generation while the original predicate remains the exact residual; proven contradictions produce the empty candidate set; and every other shape — `ne`, general `NOT`, unsupported composite shapes, tokenizer mismatch, and pending or stale descriptors — contributes the full row set as a recorded scan fallback before sorting and pagination. Deterministic plan inspection records the operation, every used Index ID in ascending order, and each fallback reason through the internal test-support seam (foundation addendum §9.13/§9.14). Ticket 22 lands index evolution (foundation addendum §9.15): a schema commit automatically drops, whole, every index that is structurally invalid against the final target descriptor of its concrete owner and retains the Index IDs of valid definitions through a full rebuild in the new catalog generation, so a new snapshot never probes a stale definition; a definition whose executable semantics are unavailable in a generation (an unregistered custom tokenizer, or a migration-required key change with no bound executable) stays internally pending for that generation, is skipped by the planner with the recorded `pending-index` fallback, and scans only where the predicate remains exactly evaluable at the pinned current version — semantics are never substituted; where evaluation would need an unbound migration executor it fails the query instead (§9.20). Existing read transactions and immutable queries retain the catalog and derived generation they pinned.

Indexes narrow candidates only. Sorting is explicit, residual filtering precedes pagination, and only the selected page is hydrated. Deterministic plan inspection is an internal test-support seam, not public API. See [Query Planner Contract](../../.scratch/ozimdb-mvp/issues/08-query-planner-contract.md).

## 6. Schema and migration API

### 6.1 Definitions and registration

```java
import java.lang.reflect.Field;

public interface SchemaRegistry {
    SchemaRegistration register(SchemaDefinition... definitions);
}

public final class SchemaDefinition {
    public static <T> Builder<T> builder(Class<T> type);

    public static final class Builder<T> {
        public Builder<T> classId(ClassId classId);                 // optional existing identity
        public Builder<T> field(FieldAccessor<T, ?> accessor);
        public Builder<T> field(Field field, FieldAccessor<T, ?> accessor);
        public Builder<T> field(FieldId fieldId, FieldAccessor<T, ?> accessor);
        public Builder<T> field(FieldId fieldId, Field field, FieldAccessor<T, ?> accessor);
        public Builder<T> transientField(FieldAccessor<T, ?> accessor);
        public Builder<T> transientField(Field field, FieldAccessor<T, ?> accessor);
        public Builder<T> adapter(FieldAccessor<T, ?> accessor, TypeAdapter<?> adapter);
        public Builder<T> rename(FieldId fieldId, FieldAccessor<T, ?> accessor);
        public Builder<T> rename(FieldId fieldId, Field field, FieldAccessor<T, ?> accessor);
        public Builder<T> migration(MigrationPath path);
        public SchemaDefinition build();
    }
}
```

The schema package also defines:

```java
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT})
public @interface Transient {}
```

`SchemaRegistration` is an immutable map from registered Java classes to `ClassId`. Multi-class registration is atomic. Exact re-registration is idempotent; identity or structural drift under the same version is rejected.

Registering an already-registered Class ID evolves it. Compatible changes — field addition (Java defaults on read), field removal (ignored on current reads, retained historically), field reordering, top-level `int` to `long` widening, and enum-constant appendices — publish the next contiguous schema version atomically with the current binding. Pure field renames require explicit Field IDs (`rename(...)` or an explicit-ID `field(...)`) and rebind runtime mappings only, at the same version; pure class or package renames rebind the same Class ID and update only the durable catalog binding's informational name, leaving historical descriptors untouched. Field IDs are never reused: a field that keeps its name keeps its Field ID, a genuinely new field allocates a fresh one, and explicit reuse of a retired Field ID is rejected. One write transaction mints at most one new version per Class ID (the final registered shape against the pre-transaction catalog). Migration-required changes — hierarchy, adapter identity or version, reference-target, collection-kind or component-type changes, and enum removals or renames — fail registration with `MIGRATION_REQUIRED` unless the declaration supplies a `MigrationPath` covering the current version to the new version; supplied paths are validated and published durably. Historical objects needing a non-automatic path are migrated lazily at hydration when the retained path's executables are bound in the reading snapshot — by the evolving registration itself, by an exact re-registration carrying the retained path, or by a startup definition carrying it exactly — and fail hydration explicitly when they are not (`UPCASTER_MISSING`), when no chain connects the versions (`MIGRATION_REQUIRED`), or when a bound step throws or returns output that does not exactly match its target schema (`MIGRATION_FAILED`), in every case without affecting raw recovery or unaffected reads. Stored objects remain at their stored version; reads evolve lazily to the snapshot-pinned current version, and an evolved object is persisted at the latest version only on its next explicit write.

OZimDB exposes the optional marker `org.ozim.db.api.schema.Transient` with runtime retention and targets `FIELD`, `METHOD`, and `RECORD_COMPONENT`. Third-party annotations have no omission effect.

Registration is opt-in. `field(...)` selects persisted members; unselected POJO members are omitted, and `transientField(...)` is an explicit omission/conflict marker. POJO declarations must pair the registered getter with its exact `java.lang.reflect.Field` through the `Field`-aware overloads; accessor-only `field`/`rename` declarations are for record components; accessor-only `transientField` is likewise matched to a record component (and then rejected as record omission, naming the component) and remains invalid for POJOs, which must declare the exact backing `Field`. OZimDB never infers backing fields by name, convention, bytecode, or order. Record components may be declared through the `Field`-aware overloads with their exact component backing field, or through accessor-only selections matched to components by normalized accessor identity recovered from a direct method reference. An accessor-only selection that is not a direct method reference fails with `UNSUPPORTED_FIELD_ACCESSOR`; one that resolves to no component fails with `INVALID_SCHEMA_DEFINITION`, and an ambiguous resolution fails with `AMBIGUOUS_FIELD_BINDING`. The same normalized identity resolves the exact accessor method for `@Transient(METHOD)` omission checks on `Field`-aware declarations and matches `adapter(...)` declarations to selections, so distinct method-reference instances for the same accessor are equivalent; when identity cannot be captured for a `Field`-aware declaration, field-level omission markers are still enforced; once captured, an unresolvable or ambiguous resolution fails registration. Every current record component must be selected exactly once for canonical construction, and a registration failure for a record names every omitted component with its index and reason.

Static and synthetic fields are always omitted. Java `transient`, `@Transient`, and programmatic-transient markers omit POJO members. Contradictory explicit persistence, rename, or adapter configuration fails atomically with `INVALID_SCHEMA_DEFINITION`, reporting every conflict in one failure before any descriptor is built; multiple consistent omission markers simply omit the member. A backing field whose type is incompatible with the resolved accessor's return type fails registration with `INCOMPATIBLE_FIELD_TYPE`. Omitted members are never traversed and their accessors are never invoked.

Inheritance is flattened automatically, and omission is evaluated against the exact concrete declaring field and registered accessor. Field markers remain with the field; accessor annotations are local to the exact override. Hidden, ambiguous, bridge, and covariant mappings fail closed.

Every current record component must be persisted. Non-selection, `transientField(...)`, or `@Transient` on a record component, backing field, or accessor is rejected with `INVALID_SCHEMA_DEFINITION`; no record-omission default SPI exists. Added components in later Schema Versions retain the ordinary Java-default evolution rule. See [Transient Annotation and Record Omission](../../.scratch/ozimdb-mvp/issues/27-transient-annotation-record-omission.md).

### 6.2 Migration paths and Upcasters

```java
public interface Upcaster {
    UpcasterId id();
    ClassId classId();
    int fromVersion();
    int toVersion();
    IRObject upgrade(IRObject source);
}

public final class MigrationPath {
    public static Builder builder(ClassId classId, int fromVersion, int toVersion);

    public static final class Builder {
        public Builder step(Upcaster upcaster);
        public MigrationPath build();
    }
}
```

Upcasters are pure and deterministic. Published Migration Path identities are immutable. Registration rejects missing executable steps and invalid adjacent version/output contracts before commit.

Executable upcasters are bound per catalog generation, keyed by durable step identity, and are never persisted. At hydration the engine resolves one deterministic chain from the stored version to the snapshot target — retained paths plus built-in automatic segments, a direct path to the target preferred over a composed alternative, several viable chains failing as ambiguous before any step executes — preflights every executable for the chain, and validates each step's output exactly against its intermediate descriptor (Class ID, target version, exact fields, value types including enum vocabulary and opaque adapter pairs, canonical form) before the next step. The error mapping is fixed: no connecting chain is `MIGRATION_REQUIRED`, a missing bound executable is `UPCASTER_MISSING`, and a throwing or inexact step — as well as an ambiguous chain — is `MIGRATION_FAILED`; each carries the OID when known, Class ID, source and target versions, and the Upcaster ID when a step is named. See foundation addendum §9.10 for the binding lifecycle, including exact-re-registration and startup re-supply rules.

### 6.3 Catalogs and bindings

```java
public final class SchemaCatalog {
    public ClassId classId(Class<?> type);
    public int currentVersion(ClassId classId);
    public SchemaDescriptor descriptor(ClassId classId, int version);
    public Set<ClassId> classes();
}

public final class SchemaBindings {
    public static Builder builder();
    public static final class Builder {
        public Builder bind(Class<?> type, ClassId classId, int targetVersion);
        public Builder field(FieldId fieldId, FieldAccessor<?, ?> accessor);
        public SchemaBindings build();
    }
}
```

`SchemaCatalog` is an immutable snapshot. `classId(Class<?>)` resolves only against a Runtime Java Binding pinned by a live catalog generation and throws `SchemaException` with `CLASS_NOT_REGISTERED` when absent. A class-independent `HistoricalState` catalog has no Runtime Java Binding, so the same call throws `CLASS_NOT_REGISTERED`; offline materialization uses explicit `SchemaBindings` instead.

`SchemaDescriptor` and `FieldDescriptor` are immutable durable values. Descriptors expose Class ID, version, direct superclass Class ID, informational Java binary name, and ordered field descriptors. Field descriptors expose Field ID, name, `SchemaType`, adapter identity, adapter version, and enum names. `adapterVersion()` is positive for a custom adapter and `0` when adapter identity is absent. A direct application superclass must be registered and retained; `null` means no persisted application superclass (`Object` for ordinary classes or `java.lang.Record` for records). Record/POJO strategy, finality, constructor capability, accessors, modules, and classloaders are Runtime Java Binding facts and are not descriptor fields.

The Durable Catalog Binding separately retains `ClassId`, target Schema Version, and informational current Java binary name. It is snapshot-pinned and exported, but contains no accessor or hydration-capability metadata.

`SchemaBindings` is runtime-only offline hydration input. After each `bind(...)`, `field(...)` maps one stable Field ID to its current accessor; every persisted field must be mapped exactly once. `targetVersion` must equal the Durable Catalog Binding version visible at the selected Historical State, and every reachable class requires an explicit binding. See [Schema Hydration Metadata](../../.scratch/ozimdb-mvp/issues/26-schema-hydration-metadata.md).

### 6.4 Closed schema type model

```java
public sealed interface SchemaType permits
        SchemaType.PrimitiveType,
        SchemaType.BoxedType,
        SchemaType.SimpleType,
        SchemaType.ReferenceType,
        SchemaType.ArrayType,
        SchemaType.ListType,
        SchemaType.SetType,
        SchemaType.MapType,
        SchemaType.OptionalType {

    enum PrimitiveType implements SchemaType { BOOLEAN, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, CHAR }
    enum BoxedType implements SchemaType { BOOLEAN, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, CHARACTER }
    enum SimpleType implements SchemaType {
        STRING, BIG_DECIMAL, BIG_INTEGER, UUID, BYTE_ARRAY, ENUM,
        OID_REFERENCE, // deprecated targetless compatibility token; not emitted in durable descriptors
        INSTANT, DURATION, PERIOD, LOCAL_DATE, LOCAL_DATE_TIME, LOCAL_TIME,
        OFFSET_DATE_TIME, OFFSET_TIME, ZONED_DATE_TIME, ZONE_ID, ZONE_OFFSET, OPAQUE
    }

    record ReferenceType(ClassId targetClassId) {}
    record ArrayType(SchemaType element) {}
    record ListType(SchemaType element) {}
    record SetType(SchemaType element) {}
    record MapType(SchemaType key, SchemaType value) {}
    record OptionalType(SchemaType value) {}
}
```

Persisted collection fields must declare `List`, `Set`, or `Map` with resolved component types; concrete declared collection types and raw collections are rejected. Runtime values may use any conforming implementation. `Optional` means `java.util.Optional<T>` only. Arrays use resolved component types, with multidimensional arrays represented by nested object arrays. A managed-reference field must resolve to one registered concrete model type and is represented by `ReferenceType(targetClassId)`, recursively through containers. Interface, wildcard, and abstract polymorphic reference declarations are rejected because version 1 has no `ANY_REGISTERED_SUBTYPE` reference kind. Changing the target ClassId is a structural migration; a target class rename with the same ClassId is a runtime rebind. `OPAQUE` is restricted to top-level custom-adapted fields, and each field has at most one shared enum vocabulary for all enum leaves.

### 6.5 Intermediate representation

`IRObject` is an immutable value containing `ClassId`, positive schema version, and an unmodifiable `Map<FieldId, IRValue>`.

`IRValue` is closed and immutable:

```java
public sealed interface IRValue permits
        IRValue.NullValue,
        IRValue.BooleanValue,
        IRValue.IntegralValue,
        IRValue.FloatingValue,
        IRValue.DecimalValue,
        IRValue.StringValue,
        IRValue.EnumValue,
        IRValue.UuidValue,
        IRValue.BytesValue,
        IRValue.ArrayValue,
        IRValue.ListValue,
        IRValue.SetValue,
        IRValue.MapValue,
        IRValue.OptionalValue,
        IRValue.TemporalValue,
        IRValue.OidReference,
        IRValue.OpaqueValue {
    // Immutable record variants mirror the resolved schema/export value grammar.
}
```

The variants cover null, booleans, integral widths, floating-point values, `BigDecimal`/`BigInteger`, strings, named enums, UUIDs, byte blobs, one-dimensional arrays, logical lists/sets/maps, `Optional`, supported temporal values, OID references, and adapter-tagged versioned opaque bytes. Collection implementations and container identities are not represented. Arrays and containers are structural values: shared container aliasing is not preserved, while managed objects inside them retain OID identity. Object fields are ordered by numeric Field ID. Lists/arrays preserve encounter order and duplicates; sets/maps use canonical encoded ordering and hydrate as `LinkedHashSet`/`LinkedHashMap`. Null elements, map keys, and map values are representable. See [Graph Traversal and Container Semantics](../../.scratch/ozimdb-mvp/issues/25-graph-traversal-container-semantics.md).

### 6.6 Graph cycle policy

Every guaranteed actual directed cycle must contain at least one supported POJO shell with no persisted final fields. A POJO elsewhere in a strongly connected component does not make an internal record-only or container-only subcycle supported. Structural containers are transparent graph nodes but are not construction shells.

Acyclic record DAGs, shared managed references, and null-terminated recursive records are supported. Hydration validates the complete post-migration OID graph, preallocates all reachable supported POJO shells, then constructs records lazily. POJO-broken cycles through arrays, collections, maps, or present `Optional` values are represented by OID back-references, with structural containers duplicated as needed. All-record cycles and container-only cycles fail with `UNSUPPORTED_GRAPH_CYCLE`. Actual null and `Optional.empty()` remove edges. Shared containers off the active cycle path are encoded independently and do not preserve aliasing after hydration.

Persist/update validates before commit and makes the WriteTransaction rollback-only on failure. Hydration, query materialization, offline materialization, and post-migration validation repeat the check before returning Java objects. Raw reconstruction and export remain available. See [Record-Only Cycle Policy](../../.scratch/ozimdb-mvp/issues/16-record-only-cycle-policy.md).

### 6.7 Final POJO field policy

Persisted final instance fields on ordinary POJOs are rejected at schema registration with `FINAL_POJO_FIELD_UNSUPPORTED`. Record components remain canonical-constructor-only. Static final, transient final, `@Transient` final, programmatically transient final, and synthetic fields are non-persisted and allowed. Field adapters do not exempt a final owning field. Omission is resolved before finality inspection, and every offending persisted final field is reported in one failure: the message names each field with its declaring class and inherited path, and the structured context carries the full `finalFields` list.

Historical raw reconstruction and export remain available. Live hydration, query materialization, and offline materialization fail without partial results when a current binding has persisted final POJO fields; rebinding to a compatible mutable field restores hydration without rewriting history. Finality is inspected on the Runtime Java Binding after omission rules, not retained as durable schema identity. See [Final POJO Field Policy](../../.scratch/ozimdb-mvp/issues/17-final-pojo-field-policy.md).

### 6.8 Constructor invariant policy

Hydration always runs the exact record canonical constructor or POJO no-arg constructor. Constructor rejection fails with `CONSTRUCTOR_REJECTED`; observable record normalization fails with `CONSTRUCTOR_NORMALIZATION_UNSUPPORTED` unless an explicit Upcaster transforms the final post-migration values first.

Construction strategy and constructor shape/accessibility are Runtime Java Binding capabilities, not durable descriptor fields. Every current record component must be persisted; omitted-component constructor defaults are not supported. POJO/record capability rebinds do not create Schema Versions by themselves and rerun cycle validation. Fidelity is checked after complete graph population for graphs containing a freshly constructed record: the materialized graph is re-encoded cycle-aware through its registered accessors (the same reads capture performs) and compared by canonical IR bytes with references compared by OID, so a constructor that transforms a component, substitutes a reference with an instance outside the stored graph, or mutates a child POJO fails with `CONSTRUCTOR_NORMALIZATION_UNSUPPORTED`. Adapter round-trip fidelity is established at decode before construction runs and keeps its own `ADAPTER_ROUNDTRIP_MISMATCH` attribution. Instances reused from the transaction cache are not re-verified, and POJO-only graphs are not re-encoded because direct field writes after the no-arg constructor cannot normalize persisted values. POJOs guarantee restored persisted fields only, not derived/transient state or arbitrary post-population invariants. Constructors must not mutate graph arguments, publish `this`, or perform external side effects. Persist/update does not rerun hydration constructors, and schema registration never executes constructors as probes. No general object-factory SPI is provided. See [Constructor Invariant Policy](../../.scratch/ozimdb-mvp/issues/18-constructor-invariant-policy.md).

## 7. Adapter SPI

```java
public interface TypeAdapter<T> {
    AdapterId id();
    int version();
    IRValue encode(T value);
    T decode(IRValue value);

    default SchemaType schemaType() {
        return SchemaType.SimpleType.OPAQUE;
    }

    default List<String> enumNames() {
        return List.of();
    }
}
```

- `version()` is positive. Adapter identity is the exact `(AdapterId, version)` pair retained in descriptors and opaque values.
- `schemaType()` defaults to `OPAQUE`; non-opaque adapters declare their persisted type and shared enum vocabulary without adapter execution at registration. Declared types must be non-reference and contain no nested opaque leaves.
- The engine handles null before invoking an adapter.
- Encode/decode must be deterministic and must not perform database, session, clock, randomness, or I/O operations.
- Hydration requires canonical round trips (`encode(decode(ir))` equals `ir`); mismatch fails with `ADAPTER_ROUNDTRIP_MISMATCH` before constructor normalization is attributed.
- Opaque values carry `AdapterId` and adapter version in `IRValue.OpaqueValue` and are scalar leaves; the engine does not traverse adapter-owned Java objects. Adapters must not return `IRValue.OidReference`, embed managed objects, or hide graph edges. Every graph edge uses an explicit registered reference field or supported container. Adapter ID/version changes require schema migration, and missing executable adapters never blocks raw recovery/export/restore. See [Schema Value Binary Codec and Adapter Metadata](../../.scratch/ozimdb-mvp/issues/30-schema-value-binary-codec-and-adapter-metadata.md).
- One executable version per `AdapterId` is registered; duplicate `AdapterId` registration is rejected with `DUPLICATE_ADAPTER`. Historical version changes use schema migration and Upcaster transformation before target decoding.
- Built-in adapters cover the resolved primitive, wrapper, scalar, enum, UUID, decimal, array, collection, Optional, and temporal type set.

## 8. Index and tokenizer API

### 8.1 Runtime definitions

```java
public interface IndexRegistry {
    IndexId define(IndexDefinition definition);
    void drop(IndexId indexId);
}

public enum IndexKind { SINGLE_FIELD, COMPOSITE, FULL_TEXT }

public final class IndexDefinition {
    public static <T> Builder<T> builder(Class<T> type);

    public static final class Builder<T> {
        public Builder<T> singleField(FieldAccessor<T, ?> field);
        public Builder<T> composite(FieldAccessor<T, ?>... fields);
        public Builder<T> fullText(FieldAccessor<T, String> field);
        public Builder<T> fullText(FieldAccessor<T, String> field, Tokenizer tokenizer);
        public IndexDefinition build();
    }
}
```

Index definitions bind to registered Class IDs and Field IDs inside the defining write transaction. Index changes are transactional. There is no unique option. Binding is eager and validate-then-stage: the whole definition is validated against the transaction's staged schema generation before any Index ID is allocated or anything is staged, so a rejected definition publishes nothing — ineligible ordered key types, duplicate composite fields, a non-`STRING` full-text field, and an unregistered full-text tokenizer fail with `SchemaException` / `INVALID_INDEX_DEFINITION`, an accessor with no persisted field fails with `FIELD_NOT_PERSISTED`, and an unregistered owner with `CLASS_NOT_REGISTERED`. Publications are one net catalog diff in canonical schema→drop→define→object order: a definition staged and dropped in one transaction emits no record and does not commit its provisional Index ID (a later transaction may reuse it), while a dropped committed ID is never reused. All three kinds bind and persist under the same rules and probe the planner's candidate sets (single-field from ticket 20, composite leading-prefix and matching-tokenizer full-text from ticket 21; foundation addendum §9.13/§9.14).

`IndexId` is structural definition identity: owner ClassId, kind, ordered FieldIds, and TokenizerId. Pure class/field renames retain it. Structurally unchanged valid definitions retain it through retypes and full target-state rebuilds. A schema commit automatically drops the whole index when a key FieldId disappears/moves, a composite part becomes invalid, or full-text is no longer String; indexes are never shrunk, reordered, or name-rebound. Registry operations produce a final net diff in canonical schema→drop→define→object order. Ticket 22 implements that evolution (foundation addendum §9.15): at commit, every live index — committed or staged in the same transaction — is evaluated against the final net descriptor of its concrete owner, so removal, persisted-to-transient, retype to an ineligible type, and full-text-off-`STRING` stage one net whole-index `INDEX_DROP` in the schema transaction (collapsing with an explicit drop of the same ID), a re-added field under a fresh Field ID never revives or rebinds by name, each duplicate is evaluated independently, and a definition staged before the schema change on a since-removed field vanishes net with its provisional ID uncommitted; valid retypes, enum changes, adapter changes, and migration changes retain the Index ID and rebuild fully in the new generation from the final overlay.

Composite query probes require a contiguous leading equality prefix followed by at most one range on the next key; the index definition itself contains only ordered fields. Composite definitions require 2..32 distinct ordered-eligible FieldIds in declared order. Full-text indexes accept persisted `STRING` values only, including adapter-declared `STRING` when the public accessor is `String`; tokenization consumes persisted `StringValue`. Omitting the tokenizer selects the built-in Unicode tokenizer. Ordered-key eligibility and fixed comparators—including numeric BigDecimal, unsigned UUID/byte-array, UTF-8 string/enum, total Float/Double, and temporal rules—are defined by [Index Key Type and Comparator Contract](../../.scratch/ozimdb-mvp/issues/31-index-key-type-and-comparator-contract.md); codec bytes are not query order and no custom comparator SPI exists. Comparator semantics are immutable for storage major version 1.

### 8.2 Catalog inspection

```java
public final class IndexCatalog {
    public List<IndexDescriptor> all();
    public List<IndexDescriptor> forClass(ClassId classId);
    public Optional<IndexDescriptor> find(IndexId indexId);
}
```

`IndexDescriptor` is class-independent and immutable. It contains `IndexId`, `ClassId`, `IndexKind`, ordered `FieldId`s, and `TokenizerId`. It contains no `unique` property because unique constraints are out of scope. Pending/unusable derived state is internal and does not alter the descriptor. Rebuild is all-or-nothing from final snapshot-target values, including complete null/full-text document state; old snapshots retain their pinned derived generation. Live build failures roll back the transaction, while unavailable executable semantics during recovery/offline work leave the definition pending and durable corruption remains fatal. Ticket 22 pins pending status per catalog generation (foundation addendum §9.15): it is recomputed at recovery from authoritative state and at every commit from the applied executables, is never persisted, and completes synchronously for later snapshots when a registration binds the missing executables or a reopen registers the tokenizer or startup migration path; pending definitions are never probed and never have their semantics substituted. See [Index Evolution Under Field Removal or Rename](../../.scratch/ozimdb-mvp/issues/28-index-evolution-field-removal-rename.md).

### 8.3 Tokenizer SPI

```java
public interface Tokenizer {
    TokenizerId id();
    List<String> tokenize(String text);
}
```

`tokenize` rejects null and returns an immutable list. Implementations must be deterministic. The built-in tokenizer lowercases with `Locale.ROOT` and splits on non-letter/non-number Unicode characters; its stable identity is `TokenizerId.of("unicode")`. Duplicate tokenizer IDs are rejected with `DUPLICATE_TOKENIZER`.

## 9. Integrity API

### 9.1 Configuration and keys

```java
public enum IntegrityMode { NONE, HASH_CHAIN, SIGNED_HASH_CHAIN }

public interface SigningKeyProvider {
    SigningKey activeKey();
}

public interface VerificationKeyProvider {
    Collection<VerificationKey> trustedKeys();
}

public record SigningKey(KeyId id, PrivateKey privateKey, PublicKey publicKey) {}
public record VerificationKey(KeyId id, PublicKey publicKey) {}

public final class IntegrityConfig {
    public static IntegrityConfig none();
    public static Builder builder();
    public static final class Builder {
        public Builder mode(IntegrityMode mode);                 // default NONE
        public Builder signer(SigningKeyProvider signer);
        public Builder verifier(VerificationKeyProvider verifier);
        public IntegrityConfig build();
    }
}
```

Signed write access requires exactly one active signer. Signed open requires at least one trusted verification key. Full-history verification requires every historical verification key. Private keys remain outside the Database Directory.

The engine computes Public-Key Fingerprints and enforces Key ID/fingerprint binding. Providers may load explicit key material or a Java KeyStore.

### 9.2 Verification report

`VerificationReport` is immutable and mirrors the resolved report schema:

- `int schemaVersion()`.
- `VerificationStatus status()`.
- `Authenticity authenticity()`.
- `IntegrityMode integrityMode()`.
- `UUID databaseUuid()`.
- `Long checkpointSequence()` (nullable before the manifest is readable).
- `TransactionId verifiedThroughTransactionId()` (nullable before genesis is established).
- `byte[] chainHead()` with defensive copying.
- `Counts counts()`.
- `List<VerificationIssue> warnings()`.
- `List<String> ignoredUnpublishedCheckpoints()` (sorted database-relative paths).
- `Optional<VerificationIssue> firstFailure()`.

Enums:

- `VerificationStatus`: `VALID`, `INVALID`, `UNVERIFIABLE`.
- `Authenticity`: `NOT_PROVIDED`, `VERIFIED`.
- `VerificationPhase`: `CONFIGURATION`, `MANIFEST`, `CHECKPOINT`, `SEGMENT`, `RECORD`, `COMMIT`, `CHAIN`, `KEY`.
- `VerificationIssueCode`: the closed version-1 code set from [Integrity Format and Keys](../../.scratch/ozimdb-mvp/issues/09-integrity-format-and-keys.md).

`VerificationIssue` is immutable and contains code, phase, artifact, byte offset, segment sequence, record type ID, transaction ID, checkpoint sequence, Key ID, expected value, and actual value as applicable.

## 10. Offline history API

The resolved facade is unchanged:

```java
public interface OfflineHistory extends AutoCloseable {
    static OfflineHistory open(Path source, OfflineOptions options);

    VerificationReport verificationReport();
    HistoricalState reconstruct(HistoryTarget target);
    MaterializedHistory materialize(HistoryTarget target, HydrationOptions options);
    void export(Path output, HistoryTarget target);
    RestoreResult restore(Path destination, HistoryTarget target, RestoreOptions options);

    @Override
    void close();
}
```

`OfflineHistory` is thread-confined. `close()` is idempotent and inherits Database lease/channel cleanup and `CLOSE_FAILED` semantics; immutable result values remain usable after close.

`OfflineHistory.open` performs complete full-history verification of the quiescent source without modifying it. A valid source returns a facade whose `verificationReport()` is the immutable report; an invalid or unverifiable source throws `OfflineHistoryException` with `VERIFICATION_FAILED` whose context carries that report, localized to the first failure in deterministic traversal order. `NONE` and `HASH_CHAIN` reports always carry `NOT_PROVIDED` authenticity; only a valid `SIGNED_HASH_CHAIN` report carries `VERIFIED`. `OfflineHistory.open` first acquires the normal exclusive Directory Lease without creating or modifying any source file: contention fails with `OfflineHistoryException` / `SOURCE_BUSY`; any other lease-acquisition failure (a non-contention `LifecycleException`/`DurabilityException` such as `IO_ERROR`, or any other runtime failure) propagates unchanged and the open fails closed — verification never proceeds lease-less while a `LOCK` artifact exists; the lease is held until `close()`, and a failed lease release reports `CLOSE_FAILED` with the facade left open for a retry. The facade is confined to its opening thread (`THREAD_CONFINEMENT_VIOLATION`); `verificationReport()` and immutable result values remain usable after close, while the other operations throw `IllegalStateException` after a proven close. Transaction and timestamp targets resolve exactly against verified commit metadata (genesis, aborted/unknown/beyond-head `TARGET_NOT_FOUND`, greatest `(commit timestamp, transaction ID)` pair, non-monotonic clocks included), and reconstruction selects the newest eligible final checkpoint generation at or before the target — final-named, bound to this database at a committed transaction — validates its signature, content replay, and header high-water marks (which must cover the greatest committed OID and Index ID at the checkpoint transaction and may exceed them as State Restore allocator floors, in which case the resolved OID high-water is the floor's next allocator value), and fails a defective eligible generation with `ELIGIBLE_CHECKPOINT_INVALID` instead of falling back; committed mutations are then replayed through the target and aborted transactions are never applied. Export writes the canonical version-1 document to a unique sibling temporary file, forces it, and publishes it atomically onto a non-existent path (`OUTPUT_EXISTS`, `OUTPUT_IO_ERROR`; on Windows `DurabilityException` / `DURABILITY_UNSUPPORTED` before any file is created), leaving no partial document on a pre-move failure; a parent-synchronization failure after the atomic move is instead `PUBLICATION_FAILED` with an ambiguous outcome — the document was published and the best-effort cleanup delete may leave it in place, so no no-effect claim is made. Materialization is all-or-nothing over the explicit `HydrationOptions` bindings, adapters, upcasters, and module-opening policy, preserving identity and supported cycles. Foundation addendum §9.16 records the full rule set for those operations, and §9.17 records State Restore.

State Restore installs the verified selected state into a new database: normal creation publishes the empty genesis pair under a new Database UUID and the resolved integrity mode, then one atomic initial import transaction — transaction `1`, or no transaction at all when the target is the empty genesis state, which no empty commit may record — installs every retained schema descriptor in ascending `(Class ID, schema version)` order with the current binding and Migration Paths on the current-version define, the complete Index Catalog visible at the target, and every live object at its preserved OID and stored schema version; a post-import checkpoint anchors the target-visible OID and index high-water marks as header allocator floors above the identities the import log itself committed, so gaps from deleted objects and dropped indexes are never reused. Source transaction IDs, signatures, and chain head are not transplanted. The destination must be absent or a completely empty real directory (otherwise `DESTINATION_NOT_EMPTY`), its parent must exist, the source must be an existing real directory, and source and destination must be distinct with neither containing the other (otherwise `DESTINATION_IO_ERROR`, as for staging build or validation failures and for a signed target without a valid signer in `RestoreOptions`); the database is built in a unique sibling staging directory, verified in full, destination occupancy rechecked, and published by one atomic move plus a parent-directory force through the durable-storage seam (a move the platform cannot make atomic is the definitive `DESTINATION_IO_ERROR`, leaving an existing empty destination unchanged; a parent-force failure after the move is instead the ambiguous `PUBLICATION_FAILED`, because the destination was already published and the best-effort cleanup may leave it in place). Every staging failure removes the staging artifacts, and no failure modifies the source.

On Windows, `OfflineHistory.open`, verification, raw reconstruction, and Java materialization are allowed because they do not publish durable namespace changes. `export` and `restore` fail with `DurabilityException` / `DURABILITY_UNSUPPORTED` before creating temporary or destination files. This read-only exception makes no Windows durability claim.

Offline reconstruction/export do not load executable index semantics. State Restore rebuilds semantically available indexes and retains custom-tokenizer or migration-dependent definitions as internally pending; it never substitutes the built-in tokenizer. See [Index Evolution Under Field Removal or Rename](../../.scratch/ozimdb-mvp/issues/28-index-evolution-field-removal-rename.md).

### 10.1 Targets and resolved targets

```java
public sealed interface HistoryTarget permits HistoryTarget.AtTransaction, HistoryTarget.AtOrBefore {
    static HistoryTarget atTransaction(TransactionId transactionId);
    static HistoryTarget atOrBefore(Instant instant);

    record AtTransaction(TransactionId transactionId) implements HistoryTarget {}
    record AtOrBefore(Instant instant) implements HistoryTarget {}
}
```

`ResolvedHistoryTarget` is an immutable value containing the requested selector, resolved TransactionId, optional Commit Timestamp, mutation count, mutation digest, Chain Head, optional signing Key ID, and source OID high-water mark. Genesis uses the resolved null/zero semantics from the Offline History Contract.

### 10.2 Options

```java
public final class OfflineOptions {
    public static Builder builder();
    public static final class Builder {
        public Builder expectDatabaseUuid(UUID databaseUuid);
        public Builder verificationKeys(VerificationKeyProvider provider);
        public OfflineOptions build();
    }
}

public final class HydrationOptions {
    public static Builder builder();
    public static final class Builder {
        public Builder classLoader(ClassLoader classLoader);
        public Builder schemaBindings(SchemaBindings bindings);
        public Builder upcasters(Collection<Upcaster> upcasters);
        public Builder adapters(Collection<TypeAdapter<?>> adapters);
        public Builder moduleOpening(ModuleOpeningPolicy policy);
        public HydrationOptions build();
    }
}

```

`HydrationOptions.classLoader` is retained for compatibility but locates no classes and has no effect on materialization: `SchemaBindings` carry exact `Class` objects already loaded by the caller's loader, and no class is loaded by name (maintainer decision 2026-12-15, foundation addendum §9.20: keep inert and documented; revisit only if name-based resolution is introduced).

```java
public final class RestoreOptions {
    public static Builder builder();
    public static final class Builder {
        public Builder integrityMode(IntegrityMode mode);
        public Builder signer(SigningKeyProvider signer);
        public RestoreOptions build();
    }
}
```

### 10.3 Result values

`HistoricalState` is immutable and exposes:

- `ResolvedHistoryTarget target()`.
- `VerificationReport verificationReport()`.
- `SchemaCatalog schemas()`.
- `IndexCatalog indexes()`.
- `Map<Oid, IRObject> objects()`.
- `Oid oidHighWater()`.

The `HistoricalState` schema catalog is class-independent and carries no Runtime Java Binding: `SchemaCatalog.classId(Class)` on it throws `CLASS_NOT_REGISTERED`, and offline materialization uses the explicit `SchemaBindings` of `HydrationOptions` instead (foundation addendum §9.16).

`MaterializedHistory` exposes its source `HistoricalState` and an immutable `Map<Oid, Object>`.

`RestoreResult` exposes source Database UUID, requested/resolved targets, source/target Integrity Modes, destination path, schema/index/object counts, restored OID high-water mark, and source VerificationReport. It contains no timestamps or durations.

All collections are immutable or defensive copies. Construction is private to the engine.

### 10.4 CLI

The `ozimdb.cli` module (`org.ozim.db.cli.Main`) is a thin subprocess over the shared Java API above; it owns no storage, verification, or publication logic of its own. The grammar is the Offline History Contract's, with options as separate space-delimited tokens in any order after the command:

```text
ozimdb verify <source> [--expect-uuid <uuid>] [--verification-key <key-id>=<path>]...
ozimdb export <source> (--transaction-id <n> | --at <instant>) --output <path>
    [--expect-uuid <uuid>] [--verification-key <key-id>=<path>]...
ozimdb restore <source> <destination> (--transaction-id <n> | --at <instant>)
    [--expect-uuid <uuid>] [--verification-key <key-id>=<path>]...
    [--integrity-mode NONE|HASH_CHAIN|SIGNED_HASH_CHAIN] [--signing-key <key-id>=<path>]
```

Option validation is exact: unknown options, an option the command does not allow, a missing option value, a repeated single-valued option, both or neither of `--transaction-id`/`--at` on `export`/`restore`, a missing `--output` on `export`, and wrong positional counts are usage errors. `--transaction-id` is a decimal non-negative integer (`0` is genesis); `--at` accepts only RFC3339 UTC text `YYYY-MM-DDTHH:MM:SS[.fraction]Z` with 0-9 fractional digits; `--expect-uuid` is canonical hyphenated hex; `--integrity-mode` is an exact enum name.

Stream discipline is fixed. `verify` writes the Verification Report JSON (byte-identical to the report object embedded in an Export Document) followed by one LF to stdout; `export` keeps stdout empty in every outcome and publishes only through the API's atomic file publication; `restore` writes the Restore Result JSON described below followed by one LF to stdout on success and nothing to stdout on failure. Every diagnostic is exactly one LF-terminated line on stderr: `ozimdb: usage error: <detail>` for usage errors, `ozimdb <command>: invalid key configuration: <detail>` for key-file failures, `ozimdb <command>: <CODE>: <phrase>` for operational failures, and `ozimdb <command>: internal failure: <exception simple name>` for unexpected failures.

Exit codes are the contracted `0` success (for `verify`, a `VALID` report), `1` unexpected internal failure, `2` usage error, `3` source, integrity, or target failure, and `4` output, destination, or publication failure. The mapping is fixed: `OUTPUT_EXISTS`, `OUTPUT_IO_ERROR`, `DESTINATION_NOT_EMPTY`, `DESTINATION_IO_ERROR`, and `PUBLICATION_FAILED` exit `4`; every other `OfflineErrorCode` exits `3`; a `DurabilityException` exits `4`; any other failure exits `1`. A failed `verify` still emits its report when verification produced one (the `VERIFICATION_FAILED` failure carries it); failures before a report exists — usage errors, key-configuration failures, and `SOURCE_BUSY` — emit no stdout document. Failed `export` and `restore` emit no success document and leave no partial output, destination, or staging residue beyond what the API guarantees.

Key files are loaded eagerly, before the source is opened, and fail closed with exit `3`: an unreadable file, malformed PEM, a non-Ed25519 key, or a duplicate verification Key ID. A syntactically malformed `<key-id>=<path>` value is a usage error instead. Verification files are PEM-wrapped X.509 SubjectPublicKeyInfo holding one Ed25519 public key; the signing file is unencrypted PEM-wrapped PKCS#8 holding one Ed25519 private key, whose public half is derived from its seed and self-checked before use. Encrypted keys, passwords, and KeyStores remain unsupported.

The Restore Result JSON is compact UTF-8 with fixed field order `schemaVersion` (integer `1`), `kind` (`OZimDB.RestoreResult`), `sourceDatabaseUuid`, `requestedTarget` (the selection object), `resolvedTarget` (the export target object shape), `sourceIntegrityMode`, `targetIntegrityMode`, `destination`, `counts` (`schemas`, `indexes`, `objects`), `oidHighWater`, and `verification` (the embedded Verification Report). It contains no timestamps or durations beyond the resolved target's own commit timestamp.

On Windows the CLI follows the same posture as the API: `verify` is read-only and allowed, while `export` and `restore` fail with `DurabilityException` / `DURABILITY_UNSUPPORTED` (exit `4`) before any temporary or destination file is created. The acceptance evidence for the Windows paths runs under a faked `os.name` on a Linux host; no real Windows execution is claimed (foundation addendum §9.18).

## 11. Exceptions and error codes

### 11.1 Hierarchy

```java
public class OzimdbException extends RuntimeException {
    public ErrorCode code();
    public String operation();
}
```

Category subclasses:

- `ConfigurationException`.
- `LifecycleException`.
- `TransactionException` for deterministic attachment, update-type, and referential-integrity failures that permit repair.
- `EntityNotFoundException`.
- `SchemaException` for graph-capture failures, including unsupported cycles, accessor failures, and unrepresentable container values.
- `QueryException`.
- `IntegrityException`.
- `DurabilityException`.
- `OfflineHistoryException extends RuntimeException` with the separate `OfflineErrorCode` taxonomy.

Exceptions expose immutable typed context where applicable:

- Lifecycle/transaction: Database/Session/Transaction identity and state.
- Entity: OID and requested type.
- Schema: OID, Class ID/Java name, source/target version, Upcaster ID, construction strategy/phase, component/field and adapter IDs, expected/actual SchemaType, declared/actual reference-target ClassId, exact bound type/module/classloader, accessor/container path, cycle/final-field details when applicable, and original cause.
- Query/index: requested type and field information, callsite module/package and qualified-open targets, runtime accessor and implementation class/method/signature/kind, instantiated type, capture count, exact owner/module/classloader, IndexId, index kind, ordered FieldIds, TokenizerId, schema/snapshot versions, and rebuild/drop reason when applicable.
- Integrity: Key ID and artifact.
- Durability: `DurabilityProfile`, path, OS name, `DurabilityUnsupportedReason`, byte offset, expected value, and actual value as applicable.
- Offline: the exact structured fields from the Offline History Contract.

Messages are derived for humans and are not machine-contract data.

The code-to-category mapping is fixed by the Foundation signature addendum §7.1.

### 11.2 Core `ErrorCode`

The stable additive core enum contains:

```text
INVALID_CONFIGURATION
INVALID_DATABASE_DIRECTORY
CREATION_INCOMPLETE
CLOSE_FAILED
DUPLICATE_ADAPTER
ADAPTER_UNAVAILABLE
ADAPTER_VERSION_MISMATCH
DUPLICATE_TOKENIZER
MODULE_NOT_OPEN
INVALID_INTEGRITY_CONFIGURATION

DATABASE_BUSY
DATABASE_CLOSED
SESSION_CLOSED
TRANSACTION_CLOSED
ACTIVE_TRANSACTIONS
WRITER_TIMEOUT
THREAD_CONFINEMENT_VIOLATION

TRANSACTION_POISONED
TRANSACTION_ID_EXHAUSTED
COMMIT_FAILED
ROLLBACK_FAILED
UNKNOWN_PUBLICATION_OUTCOME
EMPTY_TRANSACTION

ENTITY_NOT_FOUND
TYPE_MISMATCH
REFERENTIAL_INTEGRITY_VIOLATION
AMBIGUOUS_ATTACHMENT

CLASS_NOT_REGISTERED
INVALID_SCHEMA_DEFINITION
SCHEMA_VERSION_CONFLICT
MIGRATION_REQUIRED
MIGRATION_FAILED
CLASS_UNAVAILABLE
UPCASTER_MISSING
UNSUPPORTED_GRAPH_CYCLE
FIELD_ACCESS_FAILED
UNSUPPORTED_CONTAINER_VALUE
FINAL_POJO_FIELD_UNSUPPORTED
CONSTRUCTOR_REJECTED
CONSTRUCTOR_NORMALIZATION_UNSUPPORTED
ADAPTER_ROUNDTRIP_MISMATCH

INVALID_QUERY
INVALID_INDEX_DEFINITION
INDEX_ID_EXHAUSTED
FIELD_NOT_PERSISTED
UNSUPPORTED_FIELD_ACCESSOR
AMBIGUOUS_FIELD_BINDING
INCOMPATIBLE_FIELD_TYPE

CRYPTO_UNAVAILABLE
KEY_CONFIGURATION_INVALID
SIGNING_FAILED
VERIFICATION_FAILED

DURABILITY_UNSUPPORTED
IO_ERROR
CORRUPTION_DETECTED
PUBLICATION_FAILED
```

`OfflineErrorCode` remains a closed enum and includes `ADAPTER_UNAVAILABLE`, `ADAPTER_VERSION_MISMATCH`, `CLASS_UNAVAILABLE`, `CLASS_NOT_REGISTERED`, `INVALID_SCHEMA_DEFINITION`, `SCHEMA_VERSION_CONFLICT`, `MIGRATION_REQUIRED`, `UPCASTER_MISSING`, `MIGRATION_FAILED`, `MODULE_NOT_OPEN`, `AMBIGUOUS_FIELD_BINDING`, `INCOMPATIBLE_FIELD_TYPE`, `UNSUPPORTED_GRAPH_CYCLE`, `FIELD_ACCESS_FAILED`, `UNSUPPORTED_CONTAINER_VALUE`, `FINAL_POJO_FIELD_UNSUPPORTED`, `CONSTRUCTOR_REJECTED`, `CONSTRUCTOR_NORMALIZATION_UNSUPPORTED`, and `ADAPTER_ROUNDTRIP_MISMATCH` for all-or-nothing Java materialization failures. `VerificationIssueCode` remains versioned with the VerificationReport schema. The three code sets are intentionally separate.

## 12. API-mediated module opening

```java
public final class ModuleOpeningPolicy {
    public static Builder builder();
    public static final class Builder {
        public Builder open(Module module, String packageName);
        public ModuleOpeningPolicy build();
    }
}
```

The policy is immutable and supplied per database through `DatabaseBuilder.moduleOpening(...)`.

Behavior:

- Unnamed modules require no opening and are accepted as a no-op.
- At schema registration, OZimDB validates that each persisted member needing deep reflective access is reachable; public members in exported packages do not require blanket opening.
- Missing qualified opens fail with `SchemaException`/`MODULE_NOT_OPEN` and an actionable `opens <package> to ozimdb.api` diagnostic.
- Named-module query callsite packages containing inline `FieldAccessor` code must be qualified-open to `ozimdb.api`. The package need not be exported; opening to another module is insufficient. Applications require `ozimdb` and use no `--add-opens`, `--add-exports`, or `--add-reads`.
- The API performs safe lambda capture in that callsite opening and passes a raw internal token through `EngineProvider`; schema normalizes against the exact registered class hierarchy without callsite access.
- Model/private-state hydration opening remains separate: applications open model state to `ozimdb.api`, and the API delegates `Module.addOpens` to the internal schema module once.
- Applications never require or name internal implementation modules.
- JPMS opens are JVM-global and irreversible. This limitation is documented even though policy selection is per database.
- No `Unsafe`, `--add-opens`, implicit package scanning, or global configuration object is used; the sole global effect is the explicitly documented JPMS `Module.addOpens` call.

## 13. SecurityManager posture

OZimDB makes no SecurityManager compatibility guarantee and does not call deprecated SecurityManager APIs. Security failures surface through the normal structured exception hierarchy. A security-permission denial during accessor capture preserves `SecurityException` as cause and uses `UNSUPPORTED_FIELD_ACCESSOR`; JPMS encapsulation failure remains `MODULE_NOT_OPEN`. Process, container, or operating-system isolation is the supported sandboxing approach.

## 14. Documentation and examples

Every public package includes `package-info.java` documenting:

- Package scope and compatibility status, including `@Transient` omission semantics in the schema package.
- Null policy.
- Thread ownership.
- Relevant lifecycle or extension rules.

A separate compile-tested examples module/source set contains:

1. Basic CRUD with explicit transactions.
2. Query and index use.
3. Schema evolution with an Upcaster.
4. Supported cyclic graph persistence, managed OID identity, and structural-container alias semantics.
5. Signed integrity configuration and verification.
6. Offline verify, reconstruct, export, and State Restore.
7. A modular application using `requires ozimdb`, callsite `opens ... to ozimdb.api`, model `opens`/`ModuleOpeningPolicy`, and no internal-module or JVM opening workarounds.

Examples are not shipped in `ozimdb.api`.

### 14.1 Hardening evidence

Ticket 27 adds no public member and changes no durable byte; it records the integrated hardening invariants the completed surface already carries (foundation addendum §9.19). Deterministic seeded fuzz over encoded values, schema types, payloads, publication artifacts, and segment files may decode completely (byte-identical on re-encoding) or fail with the typed codec, publication, or log failure — never an unchecked exception and never a partial result. Hostile counts and lengths fail `LENGTH_OUT_OF_RANGE` before allocation from the untrusted value, the nesting-depth limit of 256 binds encode and decode at every layer, and the read-only log scan never modifies the segment it examines. At the public seam, a rejected schema batch, an adapter refusal, and an aborted index change each publish nothing: no class, object, catalog entry, or Java result graph appears from a failed transaction, and an aborted provisional OID may be allocated again. The clean acceptance gate retains the machine-readable results, the crash coverage ledger, correctness digests, and the environment manifest for this evidence.

## 15. Dependencies and non-goals

Behavioral decisions are resolved by the linked contracts:

- [Field Reference Binding](../../.scratch/ozimdb-mvp/issues/19-field-reference-binding.md) fixes accessor-to-schema identity and eager failure; [Named-Module Accessor Extraction](../../.scratch/ozimdb-mvp/issues/29-named-module-accessor-extraction.md) fixes safe JPMS capture, module directives, raw-token delegation, and diagnostics; [Null Predicate Semantics](../../.scratch/ozimdb-mvp/issues/20-null-predicate-semantics.md) fixes 3VL truth and residual safety; [Query Planner Contract](../../.scratch/ozimdb-mvp/issues/08-query-planner-contract.md) fixes deterministic candidate algebra, null-aware logical indexes, tokenizer matching, and page-only hydration.
- [Record-Only Cycle Policy](../../.scratch/ozimdb-mvp/issues/16-record-only-cycle-policy.md) fixes the supported-cycle boundary; [Final POJO Field Policy](../../.scratch/ozimdb-mvp/issues/17-final-pojo-field-policy.md) rejects persisted final POJO fields; [Constructor Invariant Policy](../../.scratch/ozimdb-mvp/issues/18-constructor-invariant-policy.md) requires exact constructors and fail-closed fidelity without a factory SPI. [Graph Traversal and Container Semantics](../../.scratch/ozimdb-mvp/issues/25-graph-traversal-container-semantics.md) fixes descriptor-driven traversal, managed identity, structural containers, adapters, mutation validation, and cycle representation without changing version 1. [Schema Hydration Metadata](../../.scratch/ozimdb-mvp/issues/26-schema-hydration-metadata.md) fixes durable reference targets, superclass identity, metadata layers, offline mappings, and capability rebinds. [Transient Annotation and Record Omission](../../.scratch/ozimdb-mvp/issues/27-transient-annotation-record-omission.md) fixes annotation, explicit POJO field binding, conflict, inheritance, and strict record-component rules. [Index Evolution Under Field Removal or Rename](../../.scratch/ozimdb-mvp/issues/28-index-evolution-field-removal-rename.md) fixes structural identity, drop/rebuild, pending state, snapshots, and durable IndexId lifecycle. [Schema Value Binary Codec and Adapter Metadata](../../.scratch/ozimdb-mvp/issues/30-schema-value-binary-codec-and-adapter-metadata.md) fixes the tagged binary codec, catalog payloads, adapter metadata, and validation. [Index Key Type and Comparator Contract](../../.scratch/ozimdb-mvp/issues/31-index-key-type-and-comparator-contract.md) fixes ordered-key eligibility, persisted equality/order, composite arity, and codec/comparator separation.
- [Aborted Transaction ID Durability](../../.scratch/ozimdb-mvp/issues/21-aborted-transaction-id-durability.md), [Unknown Outcome and Recovery Protocol](../../.scratch/ozimdb-mvp/issues/22-unknown-outcome-recovery-protocol.md), [Checkpoint Publication Concurrency and Retry](../../.scratch/ozimdb-mvp/issues/23-checkpoint-concurrency-and-retry.md), and [Database Creation and Close Failure Semantics](../../.scratch/ozimdb-mvp/issues/24-creation-and-close-failure-semantics.md) refine lifecycle and failure behavior without changing the accepted type shape.
- [Windows Directory Durability Posture](../../.scratch/ozimdb-mvp/issues/15-windows-directory-durability.md) excludes strict Windows durable open/export/restore for the MVP, permits read-only offline audit, and requires a separate qualified native effort before any future Windows `DurabilityProfile` is added.

No SQL/text query language, network access, multi-process writers, unique constraints, Java native serialization, or mandatory domain annotations are introduced.
