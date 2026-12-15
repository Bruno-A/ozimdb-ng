# OZimDB Foundation Signature Addendum

Status: accepted
Date: 2026-11-27
Ticket: [02 — Exact public API, immutable values, builders, and errors](../../.scratch/ozimdb-implementation/issues/02-public-api-immutable-values-builders-errors.md)
Parent contract: [OZimDB Public API and JPMS Contract](public-api-contract.md)

This addendum completes Java declarations that the parent contract specifies only semantically. It also records the corrections accepted while implementing issue 02. If the two documents disagree, this addendum controls the affected Foundation signature.

## 1. Common declarations

All identifiers are final, immutable, serializable-independent values with private constructors, value equality, canonical decimal or opaque-string `toString()`, and natural ordering. Numeric identifiers reject null, blank, signed, overflowing, zero, and negative input except `TransactionId.genesis()`.

```java
public final class TransactionId implements Comparable<TransactionId> {
    public static TransactionId genesis();
    public static TransactionId of(long value);
    public static TransactionId parse(String decimal);
    public long value();
}

public final class ClassId implements Comparable<ClassId> {
    public static ClassId of(long value);
    public static ClassId parse(String decimal);
    public long value();
}

public final class FieldId implements Comparable<FieldId> {
    public static FieldId of(long value);
    public static FieldId parse(String decimal);
    public long value();
}

public final class IndexId implements Comparable<IndexId> {
    public static IndexId of(long value);
    public static IndexId parse(String decimal);
    public long value();
}

public final class UpcasterId implements Comparable<UpcasterId> {
    public static UpcasterId of(String value);
    public String value();
}

public final class AdapterId implements Comparable<AdapterId> {
    public static AdapterId of(String value);
    public String value();
}

public final class TokenizerId implements Comparable<TokenizerId> {
    public static TokenizerId of(String value);
    public String value();
}

public final class KeyId implements Comparable<KeyId> {
    public static KeyId of(String value);
    public String value();
}
```

`UpcasterId`, `AdapterId`, and `TokenizerId` reject null or blank strings without trimming or normalization. `KeyId` additionally rejects malformed UTF-16 and values whose strict UTF-8 encoding is outside 1–128 bytes.

## 2. Schema values

```java
public final class SchemaRegistration {
    public ClassId classId(Class<?> type);
    public Set<Class<?>> classes();
    public Map<Class<?>, ClassId> bindings();
}

public record SchemaDescriptor(
        ClassId classId,
        int schemaVersion,
        ClassId superclassClassId,
        String javaBinaryName,
        List<FieldDescriptor> fields) {}

public record FieldDescriptor(
        FieldId fieldId,
        String name,
        SchemaType type,
        AdapterId adapterId,
        int adapterVersion,
        List<String> enumNames) {}

public record IRObject(
        ClassId classId,
        int schemaVersion,
        Map<FieldId, IRValue> fields) {}
```

`superclassClassId` and `javaBinaryName` are nullable when the parent contract says the durable value is absent. `adapterId` is nullable exactly when `adapterVersion == 0`; otherwise the version is positive. `enumNames` is non-null, immutable, unique, and sorted by strict UTF-8 bytes. Descriptor fields are immutable and ordered by ascending numeric Field ID. `IRObject.fields` is immutable, null-free, and ordered by ascending numeric Field ID.

`SchemaType.PrimitiveType`, `SchemaType.BoxedType`, and `SchemaType.SimpleType` explicitly implement `SchemaType`; Java requires this for nested enums named in a sealed interface's `permits` clause.

`SchemaCatalog` has no public constructor. Issue 03 introduces API-internal factories for engine construction. Its public methods remain exactly those in the parent contract.

### 2.1 IRValue record components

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

    record NullValue() implements IRValue {
        NullValue INSTANCE = new NullValue();
    }

    record BooleanValue(boolean value) implements IRValue {}

    enum IntegralWidth { BYTE, SHORT, INT, LONG, CHAR }
    enum FloatingWidth { FLOAT, DOUBLE }
    enum DecimalKind { BIG_DECIMAL, BIG_INTEGER }
    enum TemporalKind {
        INSTANT, DURATION, PERIOD, LOCAL_DATE, LOCAL_DATE_TIME, LOCAL_TIME,
        OFFSET_DATE_TIME, OFFSET_TIME, ZONED_DATE_TIME, ZONE_ID, ZONE_OFFSET
    }

    record IntegralValue(IntegralWidth width, long value) implements IRValue {}
    record FloatingValue(FloatingWidth width, double value) implements IRValue {}
    record DecimalValue(DecimalKind kind, Number value) implements IRValue {}
    record StringValue(String value) implements IRValue {}
    record EnumValue(String value) implements IRValue {}
    record UuidValue(UUID value) implements IRValue {}
    record BytesValue(byte[] value) implements IRValue {}
    record ArrayValue(List<IRValue> values) implements IRValue {}
    record ListValue(List<IRValue> values) implements IRValue {}
    record SetValue(Set<IRValue> values) implements IRValue {}
    record MapValue(Map<IRValue, IRValue> values) implements IRValue {}
    record OptionalValue(IRValue value) implements IRValue {}
    record TemporalValue(TemporalKind kind, Object value) implements IRValue {}
    record OidReference(Oid oid) implements IRValue {}
    record OpaqueValue(AdapterId adapterId, int adapterVersion, byte[] value) implements IRValue {}
}
```

`OptionalValue` uses `NullValue.INSTANCE` for `Optional.empty()`; a present value must be non-null and not `NullValue`. `DecimalValue` accepts exactly `BigDecimal` for `BIG_DECIMAL` and `BigInteger` for `BIG_INTEGER`. `TemporalValue` accepts exactly the Java 17 temporal type corresponding to its kind. Byte arrays and all collections are defensively copied. Array-backed records implement array-value equality and hashing.

## 3. Index values

```java
public record IndexDescriptor(
        IndexId indexId,
        ClassId classId,
        IndexKind kind,
        List<FieldId> fieldIds,
        TokenizerId tokenizerId) {}
```

`fieldIds` is immutable and ordered. `tokenizerId` is non-null for `FULL_TEXT` and null for other kinds. There is no `unique` component. `IndexCatalog` has no public constructor; issue 03 introduces API-internal factories.

## 4. Integrity values

The report follows the accepted JSON schema, including nullable pre-manifest metadata:

```java
public final class VerificationReport {
    public int schemaVersion();
    public VerificationStatus status();
    public Authenticity authenticity();
    public IntegrityMode integrityMode();          // nullable before manifest
    public UUID databaseUuid();                    // nullable before manifest
    public Long checkpointSequence();              // nullable before manifest
    public TransactionId verifiedThroughTransactionId(); // nullable before genesis
    public byte[] chainHead();                     // nullable; defensive copy
    public Counts counts();
    public List<VerificationIssue> warnings();
    public List<String> ignoredUnpublishedCheckpoints();
    public Optional<VerificationIssue> firstFailure();

    public record Counts(
            long transactions,
            long mutationRecords,
            long segments,
            long checkpoints) {}
}

public record VerificationIssue(
        VerificationIssueCode code,
        VerificationPhase phase,
        String artifact,
        Long byteOffset,
        Long segmentSequence,
        Long recordTypeId,
        TransactionId transactionId,
        Long checkpointSequence,
        KeyId keyId,
        String expected,
        String actual) {}
```

`schemaVersion()` is always `1`. Numeric issue fields are nullable when inapplicable. `warnings()`, `ignoredUnpublishedCheckpoints()`, and descriptor collections are immutable. `VerificationReport` has no public constructor; issue 03 introduces API-internal factories.

`OfflineErrorCode` and `VerificationIssueCode` are closed for their respective schema versions. Core `ErrorCode` remains additive within 1.x.

## 5. History values

```java
public record ResolvedHistoryTarget(
        HistoryTarget requestedTarget,
        TransactionId resolvedTransactionId,
        Instant commitTimestamp,
        Long mutationCount,
        byte[] mutationDigest,
        byte[] chainHead,
        KeyId signingKeyId,
        Oid oidHighWater) {}
```

Genesis has null commit timestamp, mutation count, mutation digest, and signing Key ID. Its Chain Head follows the parent contract. OID high-water is the next allocator value and is therefore positive, including genesis value `1`.

`HistoricalState`, `MaterializedHistory`, and `RestoreResult` have no public constructors. Their accessors are:

```java
public final class MaterializedHistory {
    public HistoricalState source();
    public Map<Oid, Object> objects();
}

public final class RestoreResult {
    public UUID sourceDatabaseUuid();
    public HistoryTarget requestedTarget();
    public ResolvedHistoryTarget resolvedTarget();
    public IntegrityMode sourceIntegrityMode();
    public IntegrityMode targetIntegrityMode();
    public Path destination();
    public Counts counts();
    public Oid oidHighWater();
    public VerificationReport verificationReport();

    public record Counts(int schemas, int indexes, int objects) {}
}
```

Issue 03 introduces API-internal factories for engine construction. Returned maps and byte arrays are immutable or defensive copies.

## 6. Exceptions

`OfflineHistoryException` is deliberately independent of the core enum hierarchy:

```java
public class OfflineHistoryException extends RuntimeException {
    public OfflineErrorCode code();
    public String operation();
    public Context context();

    public record Context(
            Path source,
            HistoryTarget requestedTarget,
            ResolvedHistoryTarget resolvedTarget,
            Path output,
            Path destination,
            VerificationReport verificationReport,
            Oid oid,
            ClassId classId,
            FieldId fieldId,
            SchemaType expectedSchemaType,
            SchemaType actualSchemaType,
            ClassId referenceTargetClassId,
            String bindingJavaBinaryName,
            List<Oid> cyclePath,
            Integer sourceSchemaVersion,
            Integer targetSchemaVersion,
            UpcasterId upcasterId) {}
}
```

Core exceptions retain the parent contract:

```java
public class OzimdbException extends RuntimeException {
    public ErrorCode code();
    public String operation();
}
```

Category exceptions expose immutable nested `Context` records for their applicable structured fields. Constructors accept `(ErrorCode, String operation, Context, String message, Throwable cause)` and a message-only overload. Context fields are nullable only when the parent contract marks them inapplicable. Human messages remain non-contract data.

## 7. Validation mapping

- `IllegalArgumentException`: null arguments, negative durations, negative query offset/limit, malformed decimal identifiers, blank opaque identifiers, invalid Key ID encoding/length, and invalid builder arguments.
- `ConfigurationException`:
  - `DUPLICATE_ADAPTER`
  - `DUPLICATE_TOKENIZER`
  - `INVALID_INTEGRITY_CONFIGURATION`
  - `INVALID_CONFIGURATION` when no engine provider or several engine providers are resolvable, or when the resolved provider exposes no reflective target module for the declared module-opening policy. The message names the resolved providers and states that a consumer must require the `ozimdb` aggregate module.
- `QueryException` / `INVALID_QUERY`: null comparison operands, null/empty full-text terms, invalid predicate composition, and invalid query construction.
- Schema/index definition validation that requires reflection, registration, or a live catalog belongs to its behavioral milestone. Issue 02 performs only pure builder/value validation and defensive copying.

### 7.1 Error-code category mapping

The parent contract lists the category subclasses without a code-to-category table. The engine applies this mapping; the schema, query, entity, and integrity codes keep the categories their names imply.

| Category | Codes |
|---|---|
| `ConfigurationException` | `INVALID_CONFIGURATION`, `INVALID_DATABASE_DIRECTORY`, `CREATION_INCOMPLETE`, `INVALID_INTEGRITY_CONFIGURATION`, `DUPLICATE_ADAPTER`, `DUPLICATE_TOKENIZER`, `ADAPTER_UNAVAILABLE`, `ADAPTER_VERSION_MISMATCH` |
| `LifecycleException` | `DATABASE_BUSY`, `DATABASE_CLOSED`, `SESSION_CLOSED`, `TRANSACTION_CLOSED`, `ACTIVE_TRANSACTIONS`, `CLOSE_FAILED`, `WRITER_TIMEOUT`, `THREAD_CONFINEMENT_VIOLATION` |
| `TransactionException` | `TRANSACTION_POISONED`, `COMMIT_FAILED`, `ROLLBACK_FAILED`, `EMPTY_TRANSACTION` |
| `DurabilityException` | `UNKNOWN_PUBLICATION_OUTCOME`, `IO_ERROR`, `CORRUPTION_DETECTED`, `PUBLICATION_FAILED`, `DURABILITY_UNSUPPORTED` |
| `IntegrityException` | `CRYPTO_UNAVAILABLE`, `KEY_CONFIGURATION_INVALID`, `SIGNING_FAILED`, `VERIFICATION_FAILED` |

`UNKNOWN_PUBLICATION_OUTCOME` is a `DurabilityException` because ticket 05 raises it for an ambiguous durable genesis publication before any transaction exists; the transaction milestone may narrow the mapping for a transaction-level ambiguity.

`IntegrityConfig.Builder.build()` validates mode/provider consistency without invoking providers. Provider results are snapshotted and validated when the owning open/verification operation executes.

Foundation configuration/options values expose only the accepted static factories and builders. `IntegrityConfig`, `OfflineOptions`, `HydrationOptions`, and `RestoreOptions` have no public accessors in this baseline; issue 03 introduces API-internal factories or bridges for engine use.

## 8. Runtime boundary

Issue 03 installs the sole engine provider and the module policy of the parent contract.

`DatabaseBuilder.open()` runs these steps in order:

1. Validate the configuration. Duplicate adapters, duplicate tokenizers, and invalid extension metadata fail before anything else.
2. Run the static platform preflight. On Windows the strict local durability profile fails with `DurabilityException` / `DURABILITY_UNSUPPORTED`, structured context `(profile, path, OS name, WINDOWS_DIRECTORY_SYNC_UNAVAILABLE)`, before the database directory is created, before the Directory Lease is acquired, before any durability capability probe, and before any authoritative write.
3. Resolve exactly one engine provider. Zero or several providers fail with `ConfigurationException` / `INVALID_CONFIGURATION`. The provider is located with the single explicit `ServiceLoader` lookup of `ozimdb.api`, which declares `uses org.ozim.db.api.internal.EngineProvider`. No second service bootstrap exists.
4. Apply the declared module-opening policy. Unnamed modules are a no-op. A declared package that is not open to `ozimdb.api`, whether the opening is missing or aimed at another module, fails with `SchemaException` / `MODULE_NOT_OPEN` and an actionable `opens <package> to ozimdb.api` diagnostic. A valid opening is delegated once to the internal schema module with `Module.addOpens`.
5. Delegate to the engine provider.

The engine provider owns the durable work. It performs the signed-mode integrity preflight before any side effect, classifies and creates the final directory, acquires the in-process fair lock and the live OS Directory Lease, runs the capability probe under that lease, publishes the genesis checkpoint and the initial `MANIFEST` with the accepted force/move/directory-sync ordering, confirms the pair durable, and returns a handle. An existing valid database is reopened through authoritative-pair validation; later recovery stays with its own milestone. `OfflineHistory.open(...)` performs complete full-history verification (ticket 23): a valid source returns a facade over its `VerificationReport`, and an invalid or unverifiable source throws `OfflineHistoryException` with `VERIFICATION_FAILED` carrying that report. Ticket 24 completes the facade's read-only half (foundation addendum §9.16): open acquires the source lease without modifying source files (`SOURCE_BUSY` on contention, held until an idempotent close), and reconstruction, materialization, and export run over the verified, committed prefix without loading domain classes on the raw path. Ticket 25 completes State Restore (foundation addendum §9.17): the verified selected state is imported into a fresh database identity in sibling staging and published atomically, with the target-visible OID and index allocator floors anchored in the import checkpoint header. Ticket 26 completes the CLI over the same facade (foundation addendum §9.18, public contract §10.4): `verify` emits the deterministic report even on failure, `export` keeps stdout empty, `restore` emits the deterministic Restore Result, and exit codes 0-4 are fixed. Ticket 27 adds no semantics; it proves the integrated hardening invariants of §9.19 over the completed surface.

The engine reads the configuration accessors and creates the engine-owned values through the internal bridge `org.ozim.db.api.internal.ApiInternals`, which lives in the same module as the values it reaches. The public values keep their accepted surface: their constructors and configuration accessors stay non-public, no public member is added, and the access needs no `opens` directive, no JVM opening flag, and no unsafe memory access.

The undefined “timeout configuration types” phrase is removed from the parent package table; `DatabaseBuilder` retains its direct `Duration` methods.

## 9. Durable Core descriptor amendment

Status: accepted. Date: 2026-12-07, amended 2026-12-10 and 2026-12-11. Tickets: [04 — Version-1 mutation log transactions, segments, and integrity extensions](../../.scratch/ozimdb-implementation/issues/04-version1-mutation-log-transactions-segments-integrity-extensions.md), [05 — Safe database creation, genesis, directory lease, and basic close](../../.scratch/ozimdb-implementation/issues/05-safe-database-creation-genesis-directory-lease-close.md), [08 — Non-genesis checkpoint capture, publication policy, and signed anchors](../../.scratch/ozimdb-implementation/issues/08-checkpoint-manifest-publication-signed-anchors.md), [09 — Recovery, crash-tail repair, poison, and close failure semantics](../../.scratch/ozimdb-implementation/issues/09-recovery-crash-tail-poison-close-failure.md), and [10d — The verification path reports an environmental failure](../../.scratch/ozimdb-implementation/issues/10d-environmental-verification-failure.md).

[ADR 0014](../adr/0014-durable-storage-seam-ownership.md) assigns the narrow durable-storage seam to `ozimdb.internal.storage` and names the decorating fault driver as a second reader. Implementing the Durable Core needs the descriptor changes below. No public package, public type, public member, `uses`, or `provides` changes.

```java
module ozimdb.internal.storage {
    requires ozimdb.api;

    exports org.ozim.db.internal.storage.seam to ozimdb.internal.engine, ozimdb.test.support;
    exports org.ozim.db.internal.storage.log to ozimdb.internal.engine;
    exports org.ozim.db.internal.storage.publication to ozimdb.internal.engine;
}

module ozimdb.internal.crypto {
    requires ozimdb.api;

    exports org.ozim.db.internal.crypto.integrity to ozimdb.internal.engine;
}

module ozimdb.test.support {
    requires ozimdb.api;
    requires ozimdb.internal.storage;
}
```

- `org.ozim.db.internal.storage.seam` declares exactly the seven durable operations the crash matrix injects at: write, truncate, force, atomic move, directory synchronization, commit publication, and lease release. Ticket 10d adds an eighth operation, `read`, which is not durable (see below). The Foundation copy of this contract in `org.ozim.db.test.support.storage` is deleted; `DurableStorageFaultDriver` now implements the production seam, so the driver decorates the interface the engine actually uses.
- `org.ozim.db.internal.storage.log` declares the version-1 mutation log: segment header and record framing, the reservation and terminal sequence, canonical mutation ordering, rotation, the three integrity-mode carriage rules, the high-water allocators, and a strictly read-only validating scan.
- **Ticket 09 adds the eligible crash-tail repair to the same package.** `org.ozim.db.internal.storage.log` now also owns the one repair *Unknown Outcome and Recovery Protocol* allows: `MutationLog.openRecovering` truncates the short incomplete final frame to the last complete boundary, forces that truncation, and appends exactly one forced reason-2 `ABORT` for a complete reservation that has no terminal, then rescans the repaired boundary before returning the handle. The strictly read-only scan stays the classification step and is unchanged, and `MutationLog.open` still refuses every non-clean tail; only the explicitly named repairing entry point writes. This is a signature change to an internal, engine-only exported package, not to the public API: the qualified export stays `to ozimdb.internal.engine`, and no public type, member, `uses`, or `provides` changes. The repair is idempotent because it derives its whole plan from the read-only scan and appends at most one terminal for one reserved identity.
- **Ticket 10d adds the verification read to the seam.** `DurableStorage.read` returns the exact bytes of an artifact and changes nothing, so the strictly read-only verification path — `LogScanner` segment reads, `PublishedAuthority` manifest and checkpoint reads, the identical-final checkpoint adoption read, and the capability probe's read-back — goes through the seam instead of `Files` directly. A read failure is definitive and environmental: the scan reports `MutationLogFailure.IO_ERROR` and the authority load reports `PublicationFailure.IO_ERROR`, never a corruption finding, a valid result, or a silent skip (crash-matrix CO-16). The read is not a durable operation for ordering purposes: the recording seam never logs a successful read and the fault driver records only its injected `BEFORE_READ` failure, so every durable-operation ordering assertion is unchanged. An implementation that owns a dedicated channel for an artifact reads it through that channel — `LeaseAwareStorage` routes the `LOCK` artifact to the lease's own channel, as it already did for write, truncate, and force. This is a signature change to an internal, qualified-exported package, not to the public API: the exports stay `to ozimdb.internal.engine, ozimdb.test.support`, and no public type, member, `uses`, or `provides` changes. ADR 0014 records the amended seam ownership.
- `org.ozim.db.internal.storage.publication` declares the version-1 checkpoint and Manifest envelopes, the recognized artifact names, the genesis publication sequence, the deterministic greedy checkpoint chunking, and the identical-final adoption rule of *Checkpoint Publication Concurrency and Retry*. Storage carries the signature envelope opaquely; `ozimdb.internal.crypto.integrity` gains the checkpoint and Manifest signature preimages and remains the only place the envelope is interpreted.
- `org.ozim.db.internal.crypto.integrity` declares the SHA-256 chain, the public-key fingerprint, pure Ed25519, the signature envelope, the commit preimage, and the commit integrity extension. Storage frames the extension opaquely; the chain state machine lives here, not in storage.
- `ozimdb.test.support` reading `ozimdb.internal.storage` is one-way and does not put a test type in the production graph. `TestSupportIsolationAcceptanceTest` asserts both directions.
- **The big-endian codec is deliberately duplicated.** `ozimdb.internal.crypto` and `ozimdb.internal.storage` each carry a small strict reader and writer for version-1 structures, and storage carries one per envelope package (`log` and `publication`) because each reader is bound to its package's failure vocabulary: the log reports `MutationLogFailure`, the publication envelopes report `PublicationFailure`, and neither package may depend on the other's exception. The accepted module contract also requires every internal module to require only `ozimdb.api`, so storage cannot read a crypto codec and crypto cannot implement a storage interface. The copies are a direct consequence of those boundaries, not an oversight; if the rules change, they collapse.

Two scope decisions are recorded rather than implied:

- **The injection point landed with ticket 05 in the seam package.** ADR 0014 authorises one narrow test-side injection point for the seam the engine builds. It is `org.ozim.db.internal.storage.seam.DurableStorageInjection`, not a package in the engine. Ticket 05 first placed it in the engine, and the module graph rejected that: the mutation-log fixture deliberately takes the module name `ozimdb.internal.engine`, so a `ozimdb.test.support` dependency on the engine closes a module cycle. The registry belongs next to the seam contract, which both real consumers already read, and `ozimdb.test.support` keeps requiring only `ozimdb.api` and `ozimdb.internal.storage`. The decorator vocabulary still lives in test-support, and no production module reads it.
- **The checkpoint control landed with ticket 08 in the same seam package.** *Checkpoint Publication Concurrency and Retry* grants deterministic benchmark and test-support controls that request checkpoints without becoming consumer API. The control is `org.ozim.db.internal.storage.seam.CheckpointControlInjection`, beside the decorator registry and for the same reason: a hook in `ozimdb.internal.engine` would make `ozimdb.test.support` depend on the engine and close the module cycle the mutation-log fixture creates. It introduces no new qualified export, the exception stays bounded to `org.ozim.db.internal.storage.seam`, and it does not widen the durable-storage contract: the seam still declared exactly the seven durable operations at that point.
- **Mutation payload bodies are opaque here.** Storage writes the payload version prefix and the identity prefix it orders by — Class ID and schema version, Index ID, or OID, Class ID, schema version, and field count — and treats the remainder as opaque bytes. The descriptor, field-value, index-catalog, and reserved-field validation of those bodies belongs to the schema/value codec ticket. Storage still enforces the envelope-level reserved fields, the payload version prefix, every length bound, and the record flags.
- **The handle guard is local, not the public poison state.** A durable operation whose outcome cannot be proved stops the log handle from appending again, because continuing could write at an offset the log no longer owns. That guard is internal and deliberately narrow; the public `TRANSACTION_POISONED` state, the read-only classification pass, the durable repair, and the durability-confirmation barrier belong to the unknown-outcome and recovery contract.

### 9.1 Segment header correction

The Storage Format Contract declared a 54-byte segment header while listing fields that sum to 56:

```text
magic[8] major u8 minor u8 flags u16 header_length u32 database_uuid[16]
integrity_mode u8 reserved[3] segment_sequence u64 previous_segment_sequence u64
header_crc32c u32
= 8 + 1 + 1 + 2 + 4 + 16 + 1 + 3 + 8 + 8 + 4 = 56
```

The checkpoint header (112) and manifest header (152) use the same `integrity_mode u8` plus `reserved[3]` block and both sum exactly, so the declared segment total was the defect. Version 1 fixes the header length at 56, and `header_length` is 56 everywhere it appears.

### 9.2 Abort payload correction

The Storage Format Contract listed the abort payload as `payload_major`, `payload_minor`, `reason u8`, `reserved u8`, `mutation_count u32`, `mutation_digest[32]`, which totals 40 bytes and yields a 60-byte frame. That contradicts two other accepted statements: the global encoding rule that "every typed payload begins with exact PV1" — payload major, payload minor, and `reserved u16` — and the Milestone Acceptance Gates' 42-byte payload and 62-byte frame cost. The `reserved u16 = 0` line of `PV1` is restored, giving `PV1 || reason u8 || reserved u8 || mutation_count u32 || mutation_digest[32]` = 42 bytes and a 62-byte frame. The Aborted Transaction ID Durability contract carries the same correction. This is the same class of defect as the 54-to-56 segment header total: the declared prose, not the implementation, was wrong.

### 9.3 Scalar schema and value codec ownership

Status: accepted. Date: 2026-12-08. Ticket: [12a — Scalar schema and value codec](../../.scratch/ozimdb-implementation/issues/12a-scalar-value-codec.md).

Ticket 12a needs the scalar `SchemaType` and `IRValue` grammar and the `SCHEMA_DEFINE`, `OBJECT_PUT`, and `OBJECT_DELETE` bodies that ticket 04 deliberately left opaque. The codec lands in `org.ozim.db.internal.schema.codec`, qualified-exported to `ozimdb.internal.engine` only:

```java
module ozimdb.internal.schema {
    requires ozimdb.api;

    exports org.ozim.db.internal.schema.accessor to ozimdb.internal.engine;
    exports org.ozim.db.internal.schema.codec to ozimdb.internal.engine;
}
```

- Storage keeps owning framing, the payload version prefix, the identity prefix it orders by, lengths, and checksums, exactly as §9 records. The codec owns the body a `MutationRecord` carries and, on decode, validates the complete payload: the exact `PV1` prefix, the identity prefix, and exact consumption. A checkpoint block payload reaches the codec without another validator, so the codec cannot assume the mutation log already checked it.
- The codec lives in `ozimdb.internal.schema` because the accepted internal module contract requires every leaf internal module to require only `ozimdb.api`. Putting it in storage would make storage interpret schema and value bodies, which §9 rules out; a new module would add a descriptor for one consumer. Ticket 12 extends this package with the remaining value grammar.
- The strict big-endian reader and writer are a third deliberate copy under §9's duplication rule. This copy is bound to `SchemaValueCodecFailure`, so no package depends on another package's failure vocabulary.
- The scalar grammar is a strict subset of version 1. A byte outside the version-1 tag tables is `UNKNOWN_TAG`, including the reserved deprecated targetless token `0x7F` that the parent contract always rejects in durable data. A version-1 tag this codec does not yet implement — the eleven temporal kinds, the container and Optional kinds, `ReferenceType` (`0x40`), `OidReference` (`0x0F`), opaque values, catalog bindings, and migration paths — is `OUTSIDE_SCALAR_GRAMMAR`. Ticket 12 therefore extends the grammar without changing a scalar byte.
- Two decode rules refine the parent contract where it is silent. Width byte `4` is `INT` or `CHAR` according to the declared `SchemaType`, so `decodeValue` takes the expected type. A `FLOAT`-width value must be exactly representable as a binary32 value, and a `BIG_DECIMAL` must have a plain form that preserves its scale; both fail on encode rather than narrowing or rescaling silently. NaN is canonicalised on encode, and a non-canonical NaN payload is rejected on decode. A byte-order mark is rejected at the start of a text value only; `U+FEFF` elsewhere is an ordinary scalar and is preserved.
- The decode failure taxonomy is closed and internal: `INVALID_PAYLOAD_VERSION`, `RESERVED_BYTES_NONZERO`, `UNKNOWN_TAG`, `OUTSIDE_SCALAR_GRAMMAR`, `INVALID_TEXT`, `INVALID_WIDTH`, `VALUE_OUT_OF_RANGE`, `NONCANONICAL_NAN`, `NONCANONICAL_DECIMAL`, `INVALID_IDENTITY`, `LENGTH_OUT_OF_RANGE`, `TRAILING_BYTES`, `VALUE_TYPE_MISMATCH`, `ENUM_NAME_UNKNOWN`, `NONCANONICAL_ORDER`, `INVALID_DESCRIPTOR`, and `DESCRIPTOR_MISMATCH`. The engine maps a decode failure to `CORRUPTION_DETECTED`; an encode failure is a catalog or programming error and belongs to the caller's category.

### 9.4 Scalar Runtime Java Binding and session execution

Status: accepted. Date: 2026-12-09. Ticket: [06 — Scalar graph tracer](../../.scratch/ozimdb-implementation/issues/06-scalar-graph-tracer.md).

Ticket 06 turns the accepted API into a working Durable Core vertical slice. The schema module gains one runtime package, qualified-exported to the engine only:

```java
module ozimdb.internal.schema {
    requires ozimdb.api;

    exports org.ozim.db.internal.schema.accessor to ozimdb.internal.engine;
    exports org.ozim.db.internal.schema.codec to ozimdb.internal.engine;
    exports org.ozim.db.internal.schema.runtime to ozimdb.internal.engine;
}
```

- `org.ozim.db.internal.schema.runtime` owns scalar type mapping, descriptor resolution, the live `ClassBinding`/`FieldBinding`, POJO capture through registered accessors, and POJO-shell hydration. It rejects records, inherited persisted fields, references, containers, adapters, renames, and migration paths with the existing public codes, because those arrive with tickets 12, 13, 14, 15, and 16. It never declares or relies on an `opens` directive.
- Registration is explicit and field-aware for POJOs: each persisted selection names its exact backing `Field` and accessor. A new class allocates the next positive Class ID and assigns ascending Field IDs; an identical re-registration rebinds its Runtime Java Binding idempotently, and any structural drift under the same Class ID fails with `SCHEMA_VERSION_CONFLICT`.
- The engine owns the transaction orchestration: a session starts read and write transactions, a write transaction stages schema and object changes in a private overlay, and commit appends the canonical `SCHEMA_DEFINE` records followed by ascending-OID object records, forces the terminal, and only then swaps the immutable committed state. A rollback or close without commit aborts the reservation and discards the overlay.
- Reopen replays only committed transactions from the version-1 log. Runtime Java Bindings are not persisted; an application reconstructs them by re-registering the identical declaration, which is the accepted `Schema Hydration Metadata` rule. The genesis checkpoint is empty in this milestone; content-bearing checkpoint generations remain with ticket 08.
- The chain-mode commit extension is produced by `IntegrityKeys`: `NONE` carries no bytes, `HASH_CHAIN` advances the SHA-256 chain, and `SIGNED_HASH_CHAIN` signs the commit preimage. The manifest is not republished after a non-genesis commit until ticket 08, so reopen recovers the current head from the last commit extension.
- Public signatures did not change. The only public-surface edits are javadoc: `Database.session()` no longer promises `UnsupportedOperationException`, and the still-unimplemented query, index, and index-registry operations name their milestone.

### 9.5 Full schema and value codec, catalog bindings, and graph runtime

Status: accepted. Date: 2026-12-13. Ticket: [12 — Durable schema descriptors, bindings, and canonical value codec](../../.scratch/ozimdb-implementation/issues/12-durable-schema-descriptors-bindings-value-codec.md).

Ticket 12 completes the version-1 grammar §9.3 scoped to the scalar subset, extends the same codec package with the remaining accepted grammar, and replaces the scalar tracer runtime of §9.4 with the graph runtime. No public API member, module descriptor, or scalar byte changed; the scalar golden vectors of ticket 12a are re-covered byte-identically inside the complete catalogue.

- The codec owns the whole version-1 grammar of *Schema Value Binary Codec and Adapter Metadata*: recursive `SchemaType` tags (reference `0x40` with target Class ID, containers `0x50`–`0x54`, temporal simple types `0x27`–`0x31`, opaque `0x32`), every `IRValue` tag (temporal bodies, canonical set/map ordering by complete encoded bytes with duplicates rejected, Optional present/empty, OID references, opaque values), and the `SCHEMA_DEFINE` descriptor, durable catalog binding, and migration path bodies. The scalar leaves moved to `ScalarLeafCodec`, the recursive grammar to `ValueCodec`, and the temporal bodies to `TemporalCodec`; `SchemaValueCodec` stays the single public seam. `SCHEMA_DEFINE` decode now returns a `DecodedSchemaDefine` carrying whichever change kinds are present; migration paths require a descriptor or binding anchor in the same payload and are validated sorted and step-adjacent. Checkpoint schema entries gain kind 3 (`MigrationPathFull`) after descriptors and current bindings in canonical order.
- Two decode rules refine the parent contract where it is silent. Recursion depth is bounded at 256 nested containers on both encode and decode (`NESTING_TOO_DEEP`); the taxonomy drops `OUTSIDE_SCALAR_GRAMMAR`, which named the unwritten remainder of ticket 12a, and adds `NESTING_TOO_DEEP`. A raw temporal decode resolves zone IDs through the current tzdb (`ZoneId.of`): an unknown zone is `VALUE_OUT_OF_RANGE`, because `IRValue.TemporalValue` holds a `ZoneId` instance and cannot carry unresolvable zone text. This narrows the parent contract's "without requiring current tzdb availability" to the extent the public IR value forces it.
- `SCHEMA_DEFINE` validation generalizes the scalar descriptor rules: list, set, map, and optional components are never primitive types; `OPAQUE` is top-level only; and a field carries one shared enum vocabulary exactly when its type contains an enum leaf at any depth. An opaque value's adapter pair must equal its field descriptor's pair on both encode and decode (`DESCRIPTOR_MISMATCH`).
- Checkpoint replay validates a binding only against its retained target descriptor; the informational name may differ after a pure rename, because historical descriptors keep their original names. The checkpoint publisher now writes each binding from committed catalog state instead of deriving it from the current descriptor, and writes retained migration path entries after the bindings.
- The engine catalog state carries the durable layer explicitly: `DatabaseState` holds durable catalog bindings and migration paths beside the descriptors, snapshots pin them by the same immutability, and `currentVersion` reads the binding target. Retained binary-name lookup is a startup-recovery aid only (a unique retained name recovers the Class ID of an identical re-registration; ambiguity fails closed) — identity remains the Class ID, never the name. Log replay applies descriptor, binding, and path changes atomically per committed transaction and validates the whole catalog afterwards — superclass identities, recursive reference targets, and binding targets must resolve in the retained catalog or the same transaction — so a schema transaction that references unregistered classes is corruption at reopen, never a partial catalog. Registration publishes one net `SCHEMA_DEFINE` per affected Class ID carrying descriptor and binding (paths ride only once tickets 16/17 publish them).
- `org.ozim.db.internal.schema.runtime` is renamed around `SchemaRuntime`: `ScalarSchemaRuntime` is gone. `SchemaTypeResolver` maps declared generic Java types to recursive schema types statically (raw collections, wildcards, type variables, and interface/abstract reference declarations fail closed; a field with enum leaves from two enum classes is rejected) and validates adapter static contracts without executing adapter encode/decode. `GraphCapture` captures managed graphs descriptor-first with per-transaction identity (shared instances keep one OID, POJO cycles capture through pre-assigned shells, containers copy by value), executes adapters once per field value, and rejects adapter outputs that hide OID references, mismatch the declared type, or carry the wrong opaque pair with `ADAPTER_ROUNDTRIP_MISMATCH`. `GraphHydration` constructs shells before filling fields, restores shared/cyclic identity, rebuilds containers as `ArrayList`/`LinkedHashSet`/`LinkedHashMap` in canonical order, and requires adapters to match the durable identity exactly (`ADAPTER_UNAVAILABLE` / `ADAPTER_VERSION_MISMATCH`) and round-trip canonically before the value is used.
- Registration flattens inheritance: a direct application superclass must be registered (retained or in the same atomic batch, resolved in superclass order), its persisted fields are flattened into the concrete descriptor with stable Field IDs and the direct superclass Class ID recorded, and hidden fields fail closed. An adapter declaration matches its field by accessor identity or, when recoverable, by normalized resolved-method equality (§9.8). Exact re-registration rebuilds the candidate descriptor and runtime binding and publishes nothing when it matches the retained descriptor. Records (ticket 13) landed in §9.6, the cycle policy, delete referential integrity, and session-scope attachment ownership landed in §9.7, and omission/final-field/constructor fidelity landed in §9.8; renames, schema evolution, and binding-only emission (ticket 16) and migration execution (ticket 17) remain deferred with explicit rejections.
- `ApiInternals` gains `schemaDefinitionAdapterAccessor` and `schemaDefinitionAdapter` (qualified internal bridge methods, outside the public baseline) so the engine can consume adapter declarations.

### 9.6 Record/POJO hydration, JPMS opening validation, and startup re-registration

Status: accepted. Date: 2026-12-14. Ticket: [13 — Record/POJO hydration and API-mediated JPMS opening](../../.scratch/ozimdb-implementation/issues/13-record-pojo-hydration-jpms-opening.md).

Ticket 13 lands the hydration half of the Graph/Schema milestone: records register and hydrate, registration validates construction shape and reflective accessibility, and reopen can publish Runtime Java Bindings at startup. The public surface grows by exactly one member — `DatabaseBuilder.schema(SchemaDefinition)` — with the baseline regenerated in the same change (`./gradlew updateApiBaseline`); no module descriptor changed.

- Records register through the `Field`-aware overloads with their exact component backing fields. Registration requires every current component exactly once, validates the exact canonical constructor shape without executing it (`INVALID_SCHEMA_DEFINITION` when missing, `MODULE_NOT_OPEN` when inaccessible), and exempts record components from the final-field rejection that still applies to POJOs. Accessor-only record selections match components by normalized accessor identity since §9.8 (ticket 18 extends the same identity to `FieldRef`). A concrete POJO likewise validates its accessible no-arg constructor and persisted-field writability at registration rather than at first hydration; behavioral constructor failure remains `CONSTRUCTOR_REJECTED` at hydration. Constructors must be *accessible* to the schema module, which is the operative form of decision 02's public-constructor normal contract: a non-public constructor in an unnamed module or an opened package remains registrable, and a public one in a closed named package is not.
- `GraphHydration` is graph-wide and two-phase: reachable objects are discovered, all POJO shells are allocated into the OID identity map, records are constructed lazily through their exact canonical constructors in record-dependency order (a record may reference an allocated POJO shell, so POJO-broken cycles close), and POJO fields are filled last. Shared managed references keep one instance by OID identity, never domain equality. A record cycle with no POJO shell fails `UNSUPPORTED_GRAPH_CYCLE` instead of recursing; the full pre-construction stored-graph validation (exact descriptor fields, intermediate value types, durable reference targets, and cycle policy against the current bindings) and capture-time validation are §9.7, and constructor normalization fidelity is §9.8. Any hydration failure returns no partial root and leaves the snapshot usable for unaffected reads.
- Registration-time accessibility probes run from `ozimdb.internal.schema` after the API has applied the declared `ModuleOpeningPolicy`: private POJO state in a named module that is not opened to `ozimdb.api` (or opened only to another module) fails registration with actionable `MODULE_NOT_OPEN` naming the `opens <package> to ozimdb.api` directive, instead of failing the first hydration. Public records in exported-but-closed packages hydrate through their public canonical constructor without deep opening. Unnamed modules need no opening.
- `DatabaseBuilder.schema(...)` accumulates startup definitions, read by the engine through `ApiInternals.schemaDefinitions`. `DatabaseOpen` resolves them after replay and before log recovery, against the retained catalog only: every definition must have a retained descriptor and reproduce it exactly (drift keeps `SCHEMA_VERSION_CONFLICT`); a missing retained descriptor, a Class ID retained for another binary name, a duplicate type, or two definitions resolving to one Class ID from different classloaders/modules fails the open atomically with the lease released and no handle returned. A successful batch publishes only in-memory `ClassBinding`/runtime bindings in the initial `DatabaseState` — no accessor name is persisted and no transaction is consumed — so a read transaction hydrates immediately after reopen. Subset batches are allowed. First registration of a new class remains a durable write-transaction operation; startup definitions never create descriptors. Class ID recovery for a definition without an explicit ID uses the same unique-retained-binary-name aid as write-transaction registration (§9.5), with ambiguity failing closed; identity remains the Class ID and exact descriptor reproduction is still required.


### 9.7 Structural containers, managed identity, cycles, and delete integrity

Status: accepted. Date: 2026-12-14. Ticket: [14 — Structural containers, managed identity, cycles, and delete integrity](../../.scratch/ozimdb-implementation/issues/14-structural-containers-identity-cycles-delete-integrity.md).

Ticket 14 completes the write-side graph semantics of *Graph Traversal and Container Semantics* and the *Record-Only Cycle Policy*. No public API member, module descriptor, or durable byte changed; the error codes and categories already exist in the parent contract.

- `GraphCapture` tracks active structural containers by reference identity, so a container-only cycle (a list, set, map, array, or present `Optional` reachable from itself without an intervening managed shell) fails at capture with `UNSUPPORTED_GRAPH_CYCLE` instead of recursing, while a shared container off the active path is still encoded independently at each occurrence. After capture, the reachable graph — including already-attached objects the captured graph references — is cycle-validated (`GraphCycleValidator`): removing every supported POJO node must leave an acyclic graph, equivalently every actual directed cycle must contain a supported POJO shell, so an internal record-only subcycle inside a mixed component still fails atomically with `UNSUPPORTED_GRAPH_CYCLE` and no staged OID is merged. Array component types are validated against the declared element type even for zero-length arrays (`FIELD_ACCESS_FAILED`).
- Sets and maps are verified before conversion: iteration and `size()` must agree, the entries must survive `LinkedHashSet`/`LinkedHashMap` semantics without loss or thrown equality failures, and the converted elements must be canonical-order unique by complete encoded bytes (sets sorted by element bytes, maps by key then value bytes). Every violation is `UNSUPPORTED_CONTAINER_VALUE` at capture, as are broken container reads; list/array order, duplicates, and nulls and the `null` versus `Optional.empty()` distinction are preserved, and hydration rebuilds `ArrayList`/`LinkedHashSet`/`LinkedHashMap` in canonical order.
- `GraphHydration` runs a stored-graph preflight (`StoredGraphValidator`) after discovery and before any constructor: exact descriptor field sets, intermediate values matching their retained schema types, durable `ReferenceType` target assignability against the concrete bindings, and the same cycle policy against the current record/POJO strategy (so a capability-only rebind that turns a shell into a record revalidates stored cycles). POJO shells are then filled in reverse discovery order so containers materialized around shells observe populated equality state where the graph is acyclic (records referenced from a POJO construct lazily during the fill; every remaining record constructs only after all shells are populated, so a record component container keyed by value equality over POJO shells does not collapse on their empty state); a stored set or map that current Java equality would collapse fails atomically with `UNSUPPORTED_CONTAINER_VALUE` and publishes no cache entry. Hydration returns every reachable instance (`HydratedGraph`), and both transaction kinds seed from and publish to their transaction-scoped identity cache, so separate loads in one transaction share one instance per OID in either load order.
- Attachment ownership moves to the engine: `AttachmentRegistry` records, by reference identity, the owning session and OID of every hydrated or committed-captured instance. Reuse inside the capturing transaction is decided by that transaction's identity map (persisting an attached root returns its OID; persisting a child loaded in the same write transaction returns its OID). An instance owned by an earlier transaction or another session — as a root or as a reachable object — fails with `AMBIGUOUS_ATTACHMENT` and is reattached only through an explicit `update(OID, instance)` in its owning session; a rolled-back capture publishes no ownership, a committed delete removes its OID's entry, and closing a session releases all of its entries. Updating with the exact instance attached under the target OID recaptures its current state.
- `update` keeps the root OID and Class ID (`TYPE_MISMATCH` is a `TransactionException`), validates the complete replacement graph including cycles through already-attached objects, and never cascade-deletes former children. `FIELD_ACCESS_FAILED`, `UNSUPPORTED_CONTAINER_VALUE`, and `UNSUPPORTED_GRAPH_CYCLE` make the transaction rollback-only and are retained as the cause of later `TRANSACTION_POISONED` failures; `TYPE_MISMATCH`, `AMBIGUOUS_ATTACHMENT`, and `REFERENTIAL_INTEGRITY_VIOLATION` are repairable.
- `delete` stages the deletion. At commit, before any durable record is appended, `ReferentialIntegrity` scans the whole final live overlay in deterministic OID order — direct and inherited fields, arrays, list/set elements, map keys and values, and present `Optional` values — ignoring outgoing references of objects deleted in the same transaction. A remaining live reference fails the commit attempt with `REFERENTIAL_INTEGRITY_VIOLATION`, appends nothing, does not abort or poison, and leaves the transaction active for repair; deleting every side of a mutually referenced cycle commits as a unit, and operation order is irrelevant. Inside the transaction, loading a surviving object that still references a staged-deleted OID fails during graph discovery (`CORRUPTION_DETECTED`) until the reference is removed, so repair loads the referrer before staging the delete or updates it with a replacement graph.

### 9.8 Omission resolution, accessor identity, final fields, and constructor fidelity

Status: accepted. Date: 2026-12-14. Ticket: [15 — Omission, final-field, constructor, and adapter fidelity](../../.scratch/ozimdb-implementation/issues/15-omission-final-field-constructor-adapter-fidelity.md).

Ticket 15 lands the registration-time omission/finality rules and the hydration-time fidelity check. No public API member, module descriptor, or durable byte changed: the public surface, the error taxonomy, and the descriptor shapes are exactly as §9.5–§9.7 left them, and omission remains represented only by the resulting persisted field set.

- Accessor identity is captured in `ozimdb.api` (`AccessorCapture`, reached through `ApiInternals.captureAccessor`, outside the public baseline): only synthetic hidden serializable lambda classes are inspected, only their `writeReplace` is reflected, and the result must be a `SerializedLambda` for a direct virtual/interface instance method reference with zero captures, converted immediately to the raw token (`RawAccessorToken`); captured values are never read. The engine carries the token to schema-owned normalization (`org.ozim.db.internal.schema.accessor.AccessorNormalizer`, already qualified-exported to the engine), which resolves the exact method or record component against the registered owner hierarchy only — most-derived non-bridge declaration first, interface defaults only when no class declares the method, unrelated defaults failing `AMBIGUOUS_FIELD_BINDING` — without loading classes by name, consulting the thread-context loader, or invoking any accessor. Registration uses the recovered identity to match accessor-only record selections and `transientField` declarations to components, to evaluate `@Transient(METHOD)` on the exact accessor, and to match `adapter(...)` declarations by resolved method when object identity differs. For `Field`-aware declarations capture is best-effort (a closed callsite package yields no identity and field-level markers still govern), but once a token is captured an unresolvable or ambiguous resolution fails registration; this preserves ticket 13's no-deep-opening hydration of public records. Resolution adjusts the referenced method to the most-derived override virtual dispatch from the owner would run, so annotation locality follows the dispatched method. Ticket 18 extends the same capture to `FieldRef`.
- `OmissionResolver` (schema runtime) runs before descriptor building and after structural selection checks: static, synthetic, Java-`transient`, `@Transient`-on-field, and `@Transient`-on-exact-accessor sources are evaluated per concrete flattened binding (field markers stay with the declaring field; accessor markers are local to the exact override and are not inherited), programmatic and adapter contradictions are collected into one atomic `INVALID_SCHEMA_DEFINITION` naming every conflict, and an incompatible field/accessor pairing fails `INCOMPATIBLE_FIELD_TYPE`. Records additionally require every current component persisted — non-selection, `transientField`, or any `@Transient` placement fails naming every omitted component with index and reason — and persisted POJO final fields are then collected into one `FINAL_POJO_FIELD_UNSUPPORTED` failure whose message and structured `finalFields` context name them all. No accessor, constructor, or adapter encode/decode code executes during registration.
- Hydration fidelity (`GraphReencoder`) runs after the complete graph is populated when the graph contains a freshly constructed record: each fresh object is re-encoded through its registered accessors and compared by canonical encoded bytes against the stored IR, references by OID through the hydration identity map, so component transformation, reference substitution with off-graph instances, container self-reference, and child-POJO mutation by a record constructor all fail `CONSTRUCTOR_NORMALIZATION_UNSUPPORTED` with no partial graph and no automatic retry. The adapter decode-time round-trip baseline runs before construction and keeps `ADAPTER_ROUNDTRIP_MISMATCH` attribution; cached instances are skipped and POJO-only graphs are not re-encoded. A compatible mutable capability rebind after a final-field binding rejection hydrates retained history unchanged.

### 9.9 Compatible schema evolution, renames, and supplied migration paths

Status: accepted. Date: 2026-12-14. Ticket: [16 — Compatible schema evolution, renames, and enum changes](../../.scratch/ozimdb-implementation/issues/16-compatible-schema-evolution-renames-enum-changes.md).

Ticket 16 lands automatic compatible evolution, explicit renames, and registration-time migration gating. No public API member, module descriptor, or durable byte changed: the `SCHEMA_DEFINE` grammar already carried binding-only changes and migration paths (§9.5), and the error taxonomy already carried `MIGRATION_REQUIRED` and `UPCASTER_MISSING`. Executing upcasters during hydration remains ticket 17.

- Classification lives in `SchemaEvolution` (schema runtime) and is shared by registration and hydration: field addition, removal, and reordering, the top-level `int` to `long` widening (primitive or boxed, never a nested leaf), and same-field enum vocabulary growth are automatic; class and field renames are metadata-only; hierarchy changes, other type changes, adapter identity or version changes, recursive reference-target changes, collection-kind or component changes, enum removals or renames, and crossed Field ID swaps are migration-required. A crossed pair of apparent renames (both fields survive, each carrying the other's name) is a swap, not a rename, because it would transpose stored values; a rename into the name of a removed field stays a rename.
- Registration outcomes are explicit (`SchemaRuntime.Outcome`): an automatic change persists the candidate as the next contiguous version (`NEW_DESCRIPTOR`); a pure class or package rename persists only the durable catalog binding's informational name at the unchanged target version (`BINDING_ONLY`, encoded as a binding-only `SCHEMA_DEFINE`); a pure field rename (explicit Field IDs, recompiled client code) changes only the runtime mapping (`NO_CHANGE`); exact re-registration is unchanged. A migration-required change registers only when the declaration supplies migration paths covering the current version to the new version with adjacent non-empty steps and matching Class IDs, which are then published durably in the same `SCHEMA_DEFINE`; republishing a retained path identity, declaring the same path twice in one declaration, supplying a path with steps for an automatic change, or supplying any path for a rename-only change fails `INVALID_SCHEMA_DEFINITION`, while a zero-step path supplied with an automatic change is validated and published as the durable record of built-in automatic evolution. An uncovered migration-required change fails the whole registration transaction with `MIGRATION_REQUIRED` naming the first offending field. Field plans moved to `SchemaPlans`: allocation reproduces the current descriptor's Field ID for a field that keeps its name (so unchanged declarations rebind exactly) and otherwise allocates fresh above every retained Field ID; identity is never inferred from a new name, so a rename without an explicit ID reads as removal plus addition, and explicit reuse of a retired Field ID is rejected.
- Publication is net-final per transaction (`CatalogStaging` in the engine): classification always compares against the pre-transaction current descriptor, one transaction mints at most one new version per Class ID, and a sequence ending back at the retained shape publishes nothing. A class first registered in a transaction may be renamed within it but must be committed before a structural evolution in the same transaction.
- Hydration evolves lazily by Field ID from the stored version to the snapshot-pinned current version: stored objects are validated against their stored descriptors, references under surviving fields are checked, and the cycle policy and record fidelity check run on the evolved graph (`GraphReencoder` compares against evolved IR). Added fields receive Java defaults (primitive zero values, otherwise `null`, including added record components), removed fields are ignored for current reads (their subgraphs are not traversed) while remaining in history, and stored objects keep their version until an explicit write captures them at the latest version. A migration-required stored-to-current difference fails the affected hydration before any constructor runs: `MIGRATION_REQUIRED` when no path is retained for the version pair, `UPCASTER_MISSING` when a path is retained but no executable upcaster is bound for it in this catalog generation; an unresolved historical enum name likewise fails `MIGRATION_REQUIRED` rather than leaking a reflective failure.
- Startup re-registration (§9.6) is amended: an explicit Class ID no longer has to equal the retained descriptor's informational name — the structural classification decides, so a class renamed in code startup-binds under its new name while drift (identity swaps included) still fails the open with `SCHEMA_VERSION_CONFLICT`; Class ID recovery without an explicit ID follows the durable catalog binding's current name instead of the historical descriptor name. Snapshot pinning is unchanged: schemas, bindings, and paths are pinned per `DatabaseState`, and a schema commit affects only snapshots created after it.

### 9.10 Migration execution, executable binding, and the Graph/Schema gate

Status: accepted. Date: 2026-12-14. Ticket: [17 — Migration paths, Upcasters, and Graph/Schema gate](../../.scratch/ozimdb-implementation/issues/17-migration-paths-upcasters-graph-schema-gate.md).

Ticket 17 executes bound upcasters during hydration and closes the Graph/Schema gate. No public API member, module descriptor, or durable byte changed: executable upcasters are application-owned code and are never persisted, and `MIGRATION_FAILED` joins `MIGRATION_REQUIRED` and `UPCASTER_MISSING` as the thrown migration code for the first time. This section amends two §9.9 sentences: an exact or rename-only re-registration may now carry migration paths to bind executables (they publish nothing durable), and a migration-required stored-to-current difference no longer fails hydration when its chain's executables are bound.

- **Executable binding lifecycle.** Bound executables live in a snapshot-pinned registry in `DatabaseState`, keyed by Class ID and durable step identity `(upcasterId, fromVersion, toVersion)`, beside — but separate from — the durable migration paths and the `ClassBinding`. Pinning is therefore per snapshot like the paths themselves: a commit that binds executables affects only later snapshots, and a reopened handle starts with none bound. Executables are supplied in exactly three ways, all validated before anything is staged or published: by the evolving registration that publishes the path (the executables and the durable steps they were converted from are the same steps by construction); by an exact or rename-only re-registration carrying a retained path; and by a startup `SchemaDefinition` carrying a retained path. The rebind and startup routes require an exact retained match — same endpoints and same step identities in order — and fail the whole registration batch or the open with `INVALID_SCHEMA_DEFINITION` otherwise, because published path identities are immutable. A first registration cannot supply migration paths at all. Within one declaration, a stable Upcaster ID names exactly one step: duplicates are rejected, as are duplicate path endpoints and non-adjacent steps. In a write transaction the staged bindings merge per step (a later registration replaces the executables it supplies for those steps and leaves others intact), are visible to that transaction's own reads immediately, and are discarded whole by rollback; they are deliberately not tied to `CatalogStaging`'s durable paths, so a rename-only rebind that removes staged durable paths never unbinds executables. A supplied zero-step path matching a retained zero-step path binds nothing and is a no-op.
- **Chain resolution.** `MigrationExecution` (schema runtime) resolves the chain from the stored version to the snapshot target over candidate edges between versions: every retained durable path in range, plus one built-in automatic edge between consecutive retained versions whose classification is automatic. An explicit path edge for the same endpoints supersedes the automatic edge — one edge, not two chains. Resolution is deterministic and never searches an ambiguous graph: a direct retained path from the current version to the target is authoritative for that pair and is preferred over any composed alternative; otherwise exactly one viable chain must connect the versions. Several viable chains fail with `MIGRATION_FAILED` (structured context: OID, Class ID, source and target versions, no Upcaster ID) before any step executes. No viable chain fails with `MIGRATION_REQUIRED` naming the first offending field of the stored-to-target classification. Automatic segments — built-in edges and zero-step paths alike — evolve by Field ID under an automatic classification, so an explicit path may be preceded or followed by automatic segments; a segment whose classification is migration-required is `MIGRATION_FAILED`, never silently evolved.
- **Execution and per-step validation.** Before the first step runs, every executable of the resolved chain is looked up in the pinned registry; the first missing step fails with `UPCASTER_MISSING` (context: OID, Class ID, stored and target versions, and that step's Upcaster ID) without executing any step. Each `upgrade()` then runs once on the current intermediate object, and its output is validated exactly against the step's intermediate descriptor before the next step or any Java construction: non-null, unchanged Class ID, the step's target schema version, the exact field set (unknown or missing fields rejected), every value matching its `SchemaType` including the shared enum vocabulary and the durable opaque adapter pair, and finally canonical encodability through the schema value codec. A thrown exception, a null return, or any inexact output fails with `MIGRATION_FAILED` carrying the cause when there is one (context: OID, Class ID, the step's source and target versions, the step's Upcaster ID, and the offending Field ID when one is named). Purity and determinism of user upcasters remain contract-only, like adapters: the enforceable parts are the immutable input IR, the exact-output validation, and the once-per-object-per-hydration execution below — the engine never double-invokes a step to test purity.
- **Post-migration whole-graph validation.** Discovery traverses references from the migrated intermediate objects (an upcaster may rewrite reference fields), so each stored object is migrated once per hydration graph; a transaction-cached migrated object at the same target version is reused without re-executing any upcaster. `StoredGraphValidator` still checks every stored object exactly against its stored descriptor, then checks the migrated objects exactly against the current descriptors and validates their references under the current `ReferenceType` targets — so a migration may retarget a reference, and a migration-introduced unassignable or dangling reference fails `CORRUPTION_DETECTED` before construction. The cycle policy and record fidelity check already ran on the evolved graph and now run on the migrated graph (`GraphReencoder` compares against migrated IR), with attributions unchanged: cycles `UNSUPPORTED_GRAPH_CYCLE` with no constructor executed, constructor rejection and normalization keep their codes with no upcaster retry, and adapter decode round-trip keeps `ADAPTER_ROUNDTRIP_MISMATCH` (a wrong opaque pair in upcaster output is caught earlier, at step validation, as `MIGRATION_FAILED`). Final-field rejection remains a binding-side registration rule, so a migrated read cannot bypass it: no binding with persisted final POJO fields can ever be published for the migration to land on. Any failure returns no partial root; unaffected objects and snapshots remain usable, and reopening replays the raw stored history unchanged.
- **Scope.** Live `get` hydration (read and write transactions) is the execution surface of this ticket. Query-triggered migration arrives with the Query/Index milestone, and offline materialization with supplied upcasters (`HydrationOptions.upcasters`) remains with ticket 24: until then, raw reconstruction and export are proven at the level that exists — durable replay, checkpoint round-trip, and the class-independent catalog — and the offline half is explicitly deferred, not claimed here.

### 9.11 FieldRef binding and snapshot-bound 3VL scan queries

Status: accepted. Date: 2026-12-14. Ticket: [18 — FieldRef binding and snapshot-bound 3VL scan queries](../../.scratch/ozimdb-implementation/issues/18-fieldref-binding-3vl-scan-queries.md).

Ticket 18 lands eager `FieldRef` binding and scan execution of three-valued predicates. No public API member, module descriptor, or durable byte changed: the predicate implementations remain package-private, reached by the engine through `ApiInternals` (`PredicateNode`/`QueryAccess`, outside the public baseline), indexes remain unimplemented, and the scan is the semantic reference the planner tickets must match. Sorting uses the fixed persisted comparators for ordering now; deterministic pagination depth and page-only-hydration conformance are closed by §9.12 (ticket 19), physical index keys ticket 20, and candidate narrowing ticket 21.

- **Capture at `FieldRef.field(...)`.** The handle captures the raw accessor token eagerly through the same API-owned capture as registration (§9.8), converting its failures to `QueryException`: unsupported forms (ordinary or captured lambdas, bound receivers, static or constructor references, non-synthetic custom implementations) fail with `UNSUPPORTED_FIELD_ACCESSOR` before any user `writeReplace` can run, and a callsite package not open to `ozimdb.api` fails with `MODULE_NOT_OPEN` naming the required directive. Registration-time capture stays best-effort for `Field`-aware declarations (§9.8); the token is stored on the immutable handle and carries no binding result, so handles remain reusable across roots, loaders, and snapshots.
- **Binding at `where(...)`/`orderBy(...)`.** `ReadTransaction.query(Class)`/`WriteTransaction.query(Class)` capture the exact root `ClassId`, the runtime binding generation, and the current descriptor (staged overlay generation included for writers). Binding resolves the stored token against that exact owner hierarchy with `AccessorNormalizer` (most-derived non-bridge method; covariant and inherited references resolve uniquely; unrelated interface defaults remain `AMBIGUOUS_FIELD_BINDING`), then matches the resolved method against the `accessorMethod` registration records on each `FieldBinding` (schema runtime, runtime-only, never persisted). No match is `FIELD_NOT_PERSISTED` (derived, transient, and removed accessors land here); multiple matches are `AMBIGUOUS_FIELD_BINDING`; a token whose owner does not apply is `INVALID_SCHEMA_DEFINITION`; all are `QueryException` raised before `list()`. A field whose registration accessor identity could not be recovered (a plain lambda registered through a `Field`-aware overload, or a closed-callsite best-effort registration) has no `accessorMethod` and therefore cannot bind a query — re-registering with a direct method reference rebinds it; capture and hydration through the `Field` pairing are unaffected. Operands convert eagerly to persisted intermediate values (adapter fields through their bound executable adapter; references, including nested in containers, through the exact attached OID or `AMBIGUOUS_ATTACHMENT`; integral operands widen with range checks), range and sort operations require an ordered-eligible persisted type (`INCOMPATIBLE_FIELD_TYPE`), and full-text predicates resolve their tokenizer then: the built-in identity `unicode` when none is named, otherwise the catalog-registered tokenizer instance by ID (`INVALID_QUERY` when unregistered or a term tokenizes to zero tokens).
- **Scan execution.** `list()` evaluates the bound predicate over pinned snapshot rows (write transactions: the live overlay at execution, schema generation still the captured one) with exact SQL three-valued logic on persisted values (`PersistedComparators` implements the §31 equality/order table for the scan; `BigDecimal` scale-insensitive, floating total order with canonical NaN and distinct signed zeros, unsigned UUID and byte order, code-point/UTF-8 string and enum order, fixed temporal orders). Null fields are `UNKNOWN` for comparisons and full text (never passed to a tokenizer), `WHERE` keeps only `TRUE`, explicit sorts place nulls first ascending and last descending with implicit OID-ascending tie-breaking, and only the paginated page is hydrated through the creating transaction, so hydration failures (including lazy migration of selected rows) return no partial list. Accessors are never invoked during binding or execution. One pre-existing hydration defect surfaced and is fixed here: `FLOAT` values decoded through a `Float`/`Double` ternary unboxed to `double` and failed assignment to `FLOAT` components and fields; decoding now branches explicitly.
- **Deferred, explicitly.** Predicate evaluation reads stored intermediate values by `FieldId` (a field absent from a row's stored version reads as null); an upcaster that rewrites the value of a surviving `FieldId` is applied when the selected page hydrates, not re-evaluated into the predicate. Index candidate narrowing, composite/full-text index probing, and the internal plan-inspection seam remain with tickets 20–22.

### 9.12 Deterministic sort, pagination, and page-only hydration

Status: accepted. Date: 2026-12-14. Ticket: [19 — Deterministic sort, pagination, and page-only hydration](../../.scratch/ozimdb-implementation/issues/19-deterministic-sort-pagination-page-hydration.md).

Ticket 19 closes the pagination depth §9.11 deferred. No public API member, module descriptor, or durable byte changed, and no new comparator or index substrate is built: sorting already ran on the persisted comparators of §9.11, and this ticket proves the deterministic execution pipeline over that substrate to the depth the Query Planner, Index Key Type and Comparator, and Null Predicate decisions require of a scan. The only production-source change is `Query` javadoc, which now names the lifecycle failures every query operation can already throw. Full per-type comparator vectors and single-field indexes remain ticket 20, candidate narrowing tickets 21–22.

- **Pipeline.** `list()` runs exact residual filtering (only `TRUE` rows survive), then lexicographic sorting, then offset/limit, then hydration — in that order, over the pinned snapshot (live overlay for writers, as §9.11). Filtered-out rows never consume pagination slots: a first page taken before filtering would differ observably, and the conformance fixture pins both the ascending and descending cases, including a filter that removes null-field rows. Candidate pagination before residual filtering remains forbidden.
- **Lexicographic keys and null placement.** Each explicit key compares its persisted values with its own direction: descending reverses the non-null comparator only, nulls sort first ascending and last descending per key, and two nulls under one key fall through to the next key (never straight to the tie-breaker). Repeated `orderBy` calls append keys exactly as one multi-key call, including mixed directions; an empty `orderBy()` appends nothing. Repeated `where` calls combine with AND at execution, as construction already pinned.
- **Implicit OID tie-breaker and deep pagination.** Implicit `Oid ASC` is appended after every user key and also when no user sort is supplied, so equal keys — all-null groups, scale-equal decimals, duplicate enum values — fall through the explicit keys to OID order, and walking pages (including a tie group split across a page boundary, an offset exactly at the end, and a limit beyond the remainder) yields each row exactly once. Zero offset/limit are valid; negative offset/limit fail with `IllegalArgumentException` at construction; `limit(0)` and offsets beyond the result set return an empty unmodifiable list and construct nothing.
- **Persisted comparators, discriminating subset.** Sort orders are pinned where persisted order differs from Java natural order and from codec canonical bytes: `BigDecimal` numeric order with scale-insensitive equality falling through to the next key and then OID (`1.00` ties `1.0`; `2.0` before `10.0`), unsigned UUID order across the sign bit, unsigned byte-array order with shorter prefixes first, the floating total order (`-infinity`, distinct signed zeros, `NaN` last ascending and first descending), UTF-8 enum-name order rather than declaration order, code-point string order across the BMP/supplementary boundary, `OffsetDateTime` instant order rather than local-time order, and boolean and `CHAR` scalar order. This is the ordered-eligible subset sorting needs now; table-driven vectors for every eligible and ineligible type, boxed equivalents, and boundaries are ticket 20's, as are physical index keys.
- **Page-only hydration.** Only rows inside the selected page are hydrated, proven by construction and decode counts rather than by outcomes alone: a record whose constructor rejects one stored value is never attempted when `limit` or `offset` excludes it, is attempted exactly once when it is on the page, and that failure returns no partial list (rows built earlier on the page are not returned) while leaving the same transaction able to serve unaffected rows; an adapter whose decode fails for one stored value is invoked only for page rows (one decode for a one-row page, zero for `limit(0)`); and a stored record-only cycle — created by migrating a persisted POJO self-cycle to a record binding under the ticket-17 execution rules — is never constructed when off-page (`limit(0)` constructs nothing, an offset page constructs only the acyclic row) and fails an on-page query with `UNSUPPORTED_GRAPH_CYCLE` before any constructor runs. Earlier constructor side effects are not rolled back and the failed construction is not retried inside the same execution.
- **Result validity and query lifecycle.** A successful `list()` is unmodifiable (`List.copyOf`) and remains valid and unchanged after the creating transaction closes and after later commits, while fresh transactions see the new state. Every query operation now proves its lifecycle surface in the fixture: from a foreign thread each of `where`/`orderBy`/`offset`/`limit`/`list` fails `THREAD_CONFINEMENT_VIOLATION` (checked before lifecycle state, as §5.2 now records), and after the creating transaction closes each fails `TRANSACTION_CLOSED`; `Query` javadoc names both, plus the on-page hydration codes (`CONSTRUCTOR_REJECTED`, `CONSTRUCTOR_NORMALIZATION_UNSUPPORTED`, `UNSUPPORTED_GRAPH_CYCLE`, `ADAPTER_ROUNDTRIP_MISMATCH`, and the migration codes).
- **Stored-value boundary (extends §9.11).** Sorting shares the predicate boundary: sort and filter read stored intermediate values by `FieldId` (absent reads as null), and an upcaster rewriting a surviving field is applied at hydration of the selected page, not re-evaluated into the filter or sort. Index candidate narrowing — which must preserve exactly this pipeline's residual-before-pagination semantics — remains with tickets 20–22, and no physical index key encoding is introduced here.

### 9.13 Fixed comparators and transactional single-field indexes

Status: accepted. Date: 2026-12-15. Ticket: [20 — Fixed comparators and transactional single-field indexes](../../.scratch/ozimdb-implementation/issues/20-comparators-single-field-indexes.md).

Ticket 20 closes the full comparator vectors §9.12 deferred and lands transactional index definitions with single-field candidate probing. No public API member was added or removed (the compatibility report stays at `additions: []`); the only public-surface change is `IndexRegistry` javadoc, which now names the failures `define`/`drop` can throw instead of the tracer's `UnsupportedOperationException`. Durable bytes change only where ticket 30 already fixed them: `INDEX_DEFINE`/`INDEX_DROP` records and checkpoint index-definition blocks now carry real definitions instead of being rejected at replay.

- **Comparator vectors.** `ComparatorIndexAcceptanceTest` proves every ordered-eligible persisted type and its boxed equivalent (primitive and boxed `boolean`/`byte`/`short`/`int`/`long`/`float`/`double`/`char` at their min/max boundaries, `STRING`, `BIG_DECIMAL`, `BIG_INTEGER`, `UUID`, `BYTE_ARRAY`, `ENUM`, and all eight eligible temporals) through public sort/equality/range queries: code-point string order across the BMP/supplementary boundary, unsigned UUID high bits, unsigned byte-array prefixes, UTF-8 enum names over declaration order, `OffsetDateTime` instant order and `OffsetTime` local-then-offset order, and the floating total order in both directions (infinities, subnormals, distinct signed zeros, every `NaN` equal with `lt(NaN)` covering all non-null values and `gt(NaN)` empty). One boundary the decision's vector list glosses over is pinned as found: a stored `BigDecimal("1E+3")` cannot be encoded because the codec requires a plain form preserving scale (§9.3), so the stored row carries plain `1000` and the `1E+3` form is proven as a query operand whose numeric equality matches it — numeric query equality versus scale-preserving codec identity, exactly the separation the decision requires. Ineligible types (`PERIOD`, `ZONED_DATE_TIME`, `ZONE_ID`, top-level `OPAQUE`, arrays, `List`/`Set`/`Map`/`Optional`, references) stay equality-only with their exact persisted equality rules (structural container equality, set/map order independence, present/empty distinction, opaque `(AdapterId, version)` plus bytes, attached-OID references with `AMBIGUOUS_ATTACHMENT` for detached operands); range, sort, and single-field index construction on them fail eagerly (`INCOMPATIBLE_FIELD_TYPE` for range/sort, `INVALID_INDEX_DEFINITION` for indexes). No comparator code changed: the §9.11 table already implemented the fixed semantics, and the vectors prove it.
- **Index payloads and checkpoint blocks.** `IndexPayloadCodec` (schema codec package) implements ticket 30's grammar: kind tags 1/2/3, declared field order, tokenizer presence exactly for full text, and all-or-nothing decode under the codec's failure vocabulary. As with `SCHEMA_DEFINE`, the mutation-log framing already writes the payload prefix and Index ID identity prefix, so the define body starts at the Class ID; the checkpoint entry carries the complete body including the Index ID, blocks are ordered by Index ID, and the header's `index_count` now counts live definitions. Log and checkpoint replay apply defines and drops atomically per committed transaction (a republished live ID, a drop of a non-live ID, or an unretained owner Class ID is corruption), the genesis checkpoint keeps its empty index block, and the allocator derives from the maximum of the checkpoint high-water and committed define IDs, so dropped IDs are never reused while aborted provisional IDs are.
- **Definition binding and staging.** `IndexDefinitionBinder` binds each declared accessor through the same capture/normalization/matching path as queries (reached through `ApiInternals.indexDefinition*`, split into `IndexDefinitionAccess` to keep `ApiInternals` under the size ceiling) against the defining transaction's staged schema generation, then validates eligibility, composite distinctness/arity, full-text `STRING`, and tokenizer registration — all before allocation or staging, so a rejected definition leaves the transaction usable and publishes nothing. Every definition failure is a `SchemaException` (contract §8.1 now records the mapping). Definitions for all three kinds bind and persist under these rules; probing is single-field only here. `IndexStaging` holds the net diff against the committed base: staged defines and drops publish as canonical `INDEX_DROP`-then-`INDEX_DEFINE` records between schema and object records, a define/drop pair in one transaction emits nothing and returns its provisional ID to the transaction's reuse pool (an otherwise empty transaction still resolves as empty), duplicates stay independent, and rollback discards the staging whole — catalog, allocator, and derived state untouched. `ReadTransaction.indexes()` now returns the pinned snapshot catalog instead of an empty stub.
- **Single-field planner and plan inspection.** At query construction the pinned index catalog is captured with the schema generation (`QuerySource.indexesOf`); at execution `IndexPlanner` intersects the probes of top-level `AND` conjuncts — equality, range, and null tests over logical entries materialized from the execution rows (pinned snapshot, or the live write overlay) with `NULL < PRESENT(value)` physical order and the fixed comparator, null as a key state distinct from row absence — and contributes the full row set for every other conjunct (`ne`, `NOT`, `OR`, full text, unindexed leaf) as a recorded fallback. Candidates are therefore supersets of the `TRUE` rows by construction, and the exact 3VL residual still runs before sorting and pagination, so indexed and scan results are identical including null, `NaN`, and signed-zero cases. Physical entries are never durable: the checkpoint carries definitions only, and recovery rebuilds the logical view from authoritative rows by the same materialization. Each execution reports its plan (root, operation, used Index IDs ascending, fallback reasons, residual presence) to `QueryPlanInjection`, installed on demand by fixtures through test-support's `QueryPlanRecorder`; the hook lives in the storage seam package under ADR 0014's placement rule (amended in the same change) because a hook in the engine would close the test-support module cycle, and production records nothing when no recorder is installed. Composite leading-prefix probes, complete-`OR` union, safe normalization, and full-text probing remain ticket 21; index evolution across schema change (automatic whole-index drops, rebuilds, pending state, pinned derived generations) remains ticket 22, so a definition whose field a later schema commit removes is not yet auto-dropped — the planner falls back to scan for it rather than probing stale keys.
- **Source-size extraction.** `EngineWriteTransaction` (697 lines at ticket 19) gains the staging delegates of this ticket; the session-ownership fence moves to `WriteAttachmentGuard` in the same change, bringing it back under the ceiling (689) without behaviour change.

### 9.14 Composite/full-text indexes and the deterministic planner

Status: accepted. Date: 2026-12-15. Ticket: [21 — Composite/full-text indexes and deterministic planner](../../.scratch/ozimdb-implementation/issues/21-composite-fulltext-indexes-planner.md).

Ticket 21 completes the candidate algebra §9.13 restricted to single-field probes. No public API member, module descriptor, or durable byte changed (the compatibility report stays at `additions: []`); definitions for all three kinds already bound and persisted under ticket 20, and this ticket adds their probing plus complete-`OR` union, planner-owned safe normalization, and contradiction detection inside `IndexPlanner` (internal, reached only through the §9.13 plan seam). Public contract §5.4/§8.1 is amended in the same change.

- **Candidate algebra.** Evaluation is recursive over the normalized predicate: a leaf is *complete* exactly when an applicable index probes it (single-field for equality/range/null tests, a leading composite component, or a matching full-text index), otherwise it contributes the full pinned row set. `AND` intersects all child candidate sets and is complete only when every child is; `OR` unions its branches only when every branch is complete (duplicates deduplicated by OID), otherwise it contributes the full row set under the recorded `incomplete-or` fallback and its speculative branch indexes are not reported as used; general `NOT` and `ne` contribute the full row set. Every set remains a superset of its predicate's `TRUE` rows, the original bound predicate is retained unchanged as the exact residual over the candidates, and sorting, offset/limit, and page-only hydration (§9.12) run afterwards exactly as on a scan.
- **Normalization ownership.** Normalization is planner-owned and candidate-only: `IndexPlanner.normalize` removes double negation and inverts `NOT(isNull)`/`NOT(isNotNull)` on a private copy of the bound tree, so `NOT(NOT(p))` probes as `p` and a negated null test probes as its inverse, while `EngineQuery`'s original predicate still governs residual evaluation. No general De Morgan expansion and no `P OR NOT P` simplification is applied — that shape stays an incomplete `OR` and scans, because unknown rows remain unknown.
- **Contradictions.** `PlannerContradictions` (extracted in the same change; `IndexPlanner` stays at 477 lines, under the ~600 split threshold) proves an `AND` empty only for named forms computed with the same persisted equality/order as execution: `P AND NOT P` (semantic operand equality, including scale-insensitive `BigDecimal` and total-order floating operands), `isNull` with `isNotNull` or with any ordinary comparison/full text on the same field, two equalities the persisted comparator distinguishes, an equality equal to a `ne` operand or outside a range bound, and merged range intervals whose lower bound exceeds the upper bound or meets it with either side exclusive. A comparison that cannot be evaluated proves nothing, so detection never manufactures an empty set from a shape error. A proven contradiction is a complete empty candidate set (`op=empty`, fallback `contradiction`, no indexes used), usable as an `OR` branch.
- **Composite probing.** A composite descriptor is probed at an `AND` node when its fields form a contiguous leading prefix over the flattened conjuncts: each prefix field carries an equality or a null test (`isNull` exact-null, `isNotNull` exact-presence) as its defining constraint, optionally followed by range conjuncts — and only ranges — on the immediately following field, which requires at least one prefix component before it. `ne`, full-text, junction, and absent fields stop the prefix; gaps and fields after the range remain residual conjuncts, evaluated (and possibly scanned) individually. The probe's candidates are the rows where every consumed conjunct is `TRUE`, which is exact for the consumed sub-predicate under 3VL, null components included at every position. Every usable composite participates (duplicates included, ascending Index ID order); conjuncts a composite grouping consumes are not re-probed singly — the composite is the deterministic priority for its prefix — while a standalone equality or null test on a composite's first field may still probe that composite outside an `AND`. A range on the first field alone, a non-leading field, and `ne` never form a composite probe and fall back with `unsupported-composite` (or `unsupported-predicate` for `ne`). Definitions still require 2..32 distinct ordered-eligible fields (§9.13 binder; the builder rejects arity 1 and 33 with `IllegalArgumentException`, duplicate and ineligible parts with `INVALID_INDEX_DEFINITION`).
- **Full-text probing.** A full-text leaf probes only when the descriptor's owner, field, and `TokenizerId` match the resolved query tokenizer and the pinned field type is `STRING` (adapter-declared `STRING` included, opaque/container adapters never bound). Query tokens were tokenized and deduplicated at binding (§9.11); documents are tokenized with the query tokenizer over pinned rows, never with null (null and non-null zero-token documents contribute no positive postings), and AND-by-default intersects the per-token posting sets while explicit OR unions them — evaluated as the leaf's exact `TRUE` set. The built-in tokenizer lowercases with `Locale.ROOT` and splits on code points that are neither letters nor digits. A registered tokenizer that differs from every index on the field falls back with `tokenizer-mismatch` and identical scan results; a matching-tokenizer descriptor whose pinned field is no longer `STRING` falls back as `pending-index`; unregistered query tokenizers and zero-token terms still fail at binding with `INVALID_QUERY` (§9.11), and a tokenizer failure while probing falls back so the residual scan reproduces the failure instead of masking it.
- **Pending and stale descriptors.** An index absent from the pinned catalog — a query constructed before a staged define, a snapshot pinned before the defining commit, or an aborted definition — is never probed. A descriptor whose fields are absent from, or (for ordered kinds) ineligible in, the pinned descriptor is likewise skipped rather than probed with stale keys, and the remaining conjuncts or the scan cover it. No separate pending derived state is materialized this ticket: logical entries are derived from the pinned execution rows at probe time, so recovery needs no rebuild beyond the §9.13 definition replay. Automatic whole-index drops, rebuilds, and pinned derived generations under schema change remain ticket 22, and offline pending-tokenizer definitions remain with the offline tickets.
- **Plan vocabulary.** Operations are `scan`, `index-probe`, `composite-probe`, `fulltext-probe`, `index-intersection`, `index-union`, and `empty`; fallback reasons are `no-index`, `unsupported-composite`, `unsupported-predicate`, `tokenizer-mismatch`, `pending-index`, `incomplete-or`, `contradiction`, and `no-predicate`, deduplicated in first-use order with used Index IDs ascending (§9.13 seam). One §9.13 pin changes as a consequence: its `OR` of an indexed equality with an unindexed equality is now an incomplete `OR` (`fallback=no-index,incomplete-or`, used IDs discarded) instead of the old generic scan, with identical results.

### 9.15 Index evolution, recovery rebuild, and pending generations

Status: accepted. Date: 2026-12-15. Ticket: [22 — Index evolution, recovery rebuild, and Query/Index gate](../../.scratch/ozimdb-implementation/issues/22-index-evolution-recovery-query-index-gate.md).

Ticket 22 lands the evolution ownership §9.13/§9.14 deferred and closes the Query/Index gate. No public API member, module descriptor, or durable byte changed (the compatibility report stays at `additions: []`; the only public-surface change is `SchemaRegistry`/`IndexRegistry` class javadoc naming the automatic-drop effect, with no new failure any caller can observe). `INDEX_DROP` records emitted by schema commits use the ticket-30 grammar ticket 20 already implemented. Public contract §5.4/§8.1/§8.2 is amended in the same change.

- **Automatic whole-index drop, evaluated net-final at commit.** `IndexEvolution.stageAutoDrops` runs inside the write transaction's mutation computation, after registration's validate-then-stage has succeeded and before any record is appended: every visible index — committed or staged in this transaction — is evaluated as a whole against the final net descriptor of its concrete owner (staged descriptor when this transaction staged one, otherwise the pre-transaction current descriptor). A key Field ID absent from that descriptor, an ordered part whose type is no longer ordered-eligible, or a full-text field that is no longer persisted `STRING` stages one net `INDEX_DROP` for the whole index: composite indexes are never truncated to a prefix, fields are never reordered, and a re-added field under a fresh Field ID never revives an index by name (its stored values under the retired Field ID read as absent through the new Field ID, exactly the §9.11 stored-value rule). Evaluation is per concrete owner and per duplicate: a superclass field removal drops the superclass index and every subclass index flattened over the same Field ID, a surviving Field ID (pure rename, widening, hierarchy move with the flattened Field ID intact) retains each owner's own index, and no index is ever auto-copied to another owner. Because evaluation is net-final against the transaction's final catalog, a define staged before the schema change on a since-removed field vanishes with its provisional ID uncommitted, a duplicate explicit drop of an auto-dropped ID collapses into the one net drop, and a rolled-back evolution leaves catalog, allocator, and derived state untouched. Inside the transaction, `visibleIndexes` already excludes auto-invalid definitions, so staged queries never probe them.
- **Retained definitions rebuild fully.** Pure class/field renames retain the Index ID and share the unchanged generation (no durable index record; historical descriptors untouched). Valid retypes (the automatic `int`→`long` widening and other still-eligible migrations), enum vocabulary changes, adapter identity changes, and migration-path changes retain the Index ID and rebuild in the new catalog generation: entries are logical (tickets 20–21), materialized from the final overlay rows at probe time, so the first probe in the new generation sees every final live row — including rows written in the evolving transaction itself, null keys in every ordered/composite position, and null/zero-token full-text documents — under the target descriptor's types. In a live evolution the executables the registration must supply (covering migration path, field adapters) are bound in the staged generation, so the rebuild completes synchronously and the index probes in the new snapshot. The §9.11/§9.12 stored-value boundary is retained unchanged: the exact residual still evaluates persisted values by Field ID and an upcaster rewrite applies at hydration of the selected page, never re-evaluated silently into the filter; ticket 22 changes which definitions are live, retained, or pending, not what a predicate means over stored rows.
- **Pending generations are pinned, recomputed, and never persisted.** `DatabaseState` pins a pending Index ID set beside the catalog. It is recomputed from the generation's own inputs at every commit (applied descriptors, applied indexes, applied bound executables, the database tokenizer catalog) and at recovery in `DatabaseOpen` (replayed authoritative state plus startup-bound executables and the reopened handle's tokenizer catalog) — recovery therefore rebuilds every index whose semantics are available and leaves the rest pending without blocking raw open. A structurally valid definition is pending exactly when a full-text Tokenizer ID is neither the built-in `unicode` nor registered with this database, or when a key field changed migration-requiredly between consecutive retained versions (type change other than the `int`→`long` widening, adapter identity/version change, or enum removal/rename) and no bound executable covers that transition. Pending status is internal: the descriptor, catalog, and public result shapes are unchanged, the planner never probes a pending definition and records the `pending-index` fallback, and the scan runs only where the predicate remains exactly evaluable over persisted values — a missing upcaster needed for hydration still fails the affected hydration with `UPCASTER_MISSING` under the existing rules, and durable corruption remains fatal. A later registration binding the missing executables, or a reopen registering the tokenizer or carrying the exact startup migration path, completes the rebuild synchronously for later snapshots; snapshots pinned earlier keep their generation.
- **IndexId lifecycle.** Automatic drops are ordinary committed `INDEX_DROP` records in canonical schema→drop→define→object order. Committed Index IDs are never reused — the allocator derives from the maximum of the checkpoint `index_high_water` and committed `INDEX_DEFINE` IDs (ticket 20) — so an auto-dropped highest ID survives checkpoint and reopen unreused, while aborted and net-no-op provisional IDs remain reusable. Exhaustion still fails closed with `INDEX_ID_EXHAUSTED` before allocation or staging.
- **Gate evidence.** The query/index example now persists rows and asserts its indexed match in `ExamplesExecutionAcceptanceTest`; benchmark Smoke gains the `QueryIndexBenchmark` family (single-field and composite probing plus a widening-rebuild operation, each digest-validated) named in `BenchmarkFamilyAcceptanceTest`. Offline pending-tokenizer definitions and State Restore pending retention remain with the History/Audit tickets, which inherit this generation model unchanged.

### 9.16 Offline targets, reconstruction, export, and materialization

Status: accepted. Date: 2026-12-15. Ticket: [24 — Offline targets, reconstruction, export, and materialization](../../.scratch/ozimdb-implementation/issues/24-offline-targets-reconstruction-export-materialization.md).

Ticket 24 completes the `OfflineHistory` facade behind the ticket-23 verification: lease-gated open, exact target resolution, checkpoint-based raw reconstruction, deterministic atomic export, and explicit-binding materialization (closing the offline half ticket 17 deferred). No public member, module descriptor, or durable byte changed (`additions: []`); the one new bridge type, `SchemaBindingAccess` in `org.ozim.db.api.internal`, sits in the non-baseline internal package ticket 23 already established, and `EngineProvider.openOffline` now carries the resolved provider so materialization can apply its module-opening policy through the same API-mediated opening as live open.

- **Lease, confinement, and close.** `EngineOfflineHistory.open` acquires the normal Directory Lease with a zero timeout before verification, but only when the `LOCK` artifact already exists: acquiring never creates or modifies a source file, so a database whose `LOCK` was removed verifies without a lease (the verification warning still reports the inconsistency) and every live source, which always carries `LOCK`, is lease-protected. Contention — the in-process fair lock or the OS lock — fails `SOURCE_BUSY` before any verification reads. The lease is held until `close()`; close is idempotent, confined to no thread, and a lease that cannot be proven released fails `CLOSE_FAILED` with the facade left open so close can be retried. Every other operation, `verificationReport()` included, is confined to the opening thread (`THREAD_CONFINEMENT_VIOLATION` before the lifecycle check) and, except `verificationReport()`, throws `IllegalStateException` after a proven close. Verification under the held lease reads `LOCK` through the lease channel (`HistorySourceInventory.lockWarningBytes`), never through a second descriptor whose close would drop the POSIX lease.
- **Commit index and exact resolution.** `HistoryCommitIndex` reads every commit's timestamp, mutation count, mutation digest, chain head, signing Key ID, and post-commit OID/index high-water marks from the read-only scan, tracking only committed `OBJECT_PUT`/`INDEX_DEFINE` identities so aborted allocations never advance a high-water. Transaction 0 is genesis (null commit metadata, Genesis Hash chain head in chained modes, OID high-water 1); a positive transaction must be committed (`TARGET_NOT_FOUND` for aborted, unknown, and beyond-head identities); a timestamp selects the greatest `(commit timestamp, transaction ID)` pair not after the instant — compared on commit metadata, never log position, so non-monotonic clocks resolve by the pair rule. The resolved OID high-water is the next allocator value: greatest ever committed OID (deleted objects included) plus one, anchored across checkpoints by each header's `oid_high_water` (greatest committed, 0 at genesis).
- **Checkpoint selection and the defective-eligible rule.** Eligibility is established from the final artifact name plus a decodable header binding the generation to this database (UUID and mode) at a committed (or genesis) transaction at or before the target; temporary files, undecodable finals, foreign generations, generations after the target, and generations at non-committed transactions are ineligible and ignored. The newest eligible generation by `(transaction ID, sequence)` — including valid finals a newer Manifest no longer references, and finals numbered beyond the Manifest — is then independently validated: signature under the trusted set in signed mode, full content replay (structure, counts, high-water marks, catalog), header OID/index high-water equality with the commit index, and content equality with a genesis replay through its own transaction (the binding a checkpoint header, which carries no chain head, can offer; for the Manifest-referenced generation the Manifest binding and chain-head comparison of ticket 23 apply on top). Any defect there is `ELIGIBLE_CHECKPOINT_INVALID` with no fallback to an older generation; a target below the defective generation still reconstructs from its own newest eligible generation. When no eligible generation exists, replay starts from the empty genesis state. `LogReplay` gained the bounded `replayThrough` the selection replays with, and its constructor now deep-copies the checkpoint's per-class descriptor version maps — replaying a schema evolution past a checkpoint previously shared the result's unmodifiable inner maps and failed.
- **Raw reconstruction.** `OfflineReconstruction` replays committed mutations after the selected checkpoint through the resolved transaction (`LogReplay` application rules unchanged: aborted and unterminated transactions contribute nothing, the scan has validated framing and ordering). The `HistoricalState` catalogs are built with no runtime bindings (`SchemaCatalog.classId(Class)` throws `CLASS_NOT_REGISTERED` there, per ticket 26), no domain class, adapter, upcaster, or tokenizer is loaded, source files are never modified, and no recovery ABORT is ever appended — a recoverable crash tail remains a warning over the committed prefix. A committed payload that nevertheless cannot be decoded during replay fails `VERIFICATION_FAILED` carrying the valid report: payload decoding is outside the ticket-23 traversal, and no offline code exists for it.
- **Export.** `HistoricalStateExporter` writes Export Document version 1 in the fixed contract order (compact UTF-8, no BOM, one trailing LF, decimal-string identities outside the embedded report, English-locale lowercase hex digests/chain heads). On Windows it fails `DURABILITY_UNSUPPORTED` (`export` operation, the strict profile, `WINDOWS_DIRECTORY_SYNC_UNAVAILABLE`) before creating anything. An existing output (including a dangling symlink) fails `OUTPUT_EXISTS`; the document is built fully in memory first (a value with no canonical form — an unpaired surrogate string, the deprecated targetless `OID_REFERENCE` schema type — fails `OUTPUT_IO_ERROR` with nothing written), then published through a unique same-directory temporary (`PublicationNames.temporaryName`): write, force, atomic move without replacement, parent-directory force. Every failure deletes its temporary and leaves no partial document; a parent-sync failure after the move deletes the just-published output rather than reporting success for an unconfirmed namespace entry. Set elements sort by the UTF-8 bytes of their canonical node JSON and map entries by their key node's bytes, exactly as the contract fixes.
- **Materialization.** `OfflineMaterializer`/`OfflineBindingAssembler` apply the options' module-opening policy first (through `ModuleOpening` with the resolved provider, as live open does), then validate every supplied binding before Java construction: the Class ID must be retained at the target, exactly one Java type may bind it, and its pinned version must equal the Durable Catalog Binding version visible at the target (`SCHEMA_VERSION_CONFLICT`, with the durable version as the source version). Every class reachable from the stored graph (live objects and their references, transitively) needs an explicit binding or materialization fails `CLASS_UNAVAILABLE` at the first such OID; a migration-introduced reachable class with no binding still fails `CLASS_NOT_REGISTERED` inside hydration. Per reachable binding, every target-descriptor field must be mapped exactly once (missing or extra mappings are `INVALID_SCHEMA_DEFINITION` with the Field ID); record accessors resolve through `AccessorNormalizer` to their components, POJO backing fields are recovered from the normalized accessor method's property name (ambiguous recoveries fail `AMBIGUOUS_FIELD_BINDING`, unrecoverable ones `INVALID_SCHEMA_DEFINITION` — an accessor whose identity cannot be captured at all fails the same way, so offline POJO accessors must be direct method references), persisted final POJO fields fail `FINAL_POJO_FIELD_UNSUPPORTED`, and missing exact constructor shapes fail `INVALID_SCHEMA_DEFINITION` before any constructor runs. Executable adapters match the descriptor's durable `(adapter ID, version)` pair exactly (`ADAPTER_UNAVAILABLE` / `ADAPTER_VERSION_MISMATCH` through the shared decode rules) and supplied upcasters key by durable step identity into the same `MigrationExecution` registry rules as live hydration (§9.10: direct-path preference, preflight `UPCASTER_MISSING`, per-step exact validation, once per object — the materializer threads one identity map and one migrated-object cache across every root, so shared references keep one instance and cycles close). `HydrationOptions.classLoader` is accepted but never used to locate classes — bindings carry exact `Class` objects. `SchemaException` failures map code-for-code into `OfflineErrorCode` with the structured context carried over (OID, Class ID, Field ID, schema types, reference target, cycle path, versions, Upcaster ID); `CORRUPTION_DETECTED` maps to `VERIFICATION_FAILED` and `UNSUPPORTED_FIELD_ACCESSOR` to `INVALID_SCHEMA_DEFINITION`, the two codes with no offline mirror. Any failure returns no partial graph and never affects raw reconstruction or export of the same target.
- **Deferred, explicitly.** State Restore remains ticket 25 (the facade still throws `UnsupportedOperationException` there, and its javadoc says so). Windows export runs the same `DURABILITY_UNSUPPORTED` preflight as above; no Windows execution evidence exists in this environment.

### 9.17 OID-preserving State Restore

Status: accepted. Date: 2026-12-15. Ticket: [25 — OID-preserving State Restore](../../.scratch/ozimdb-implementation/issues/25-oid-preserving-state-restore.md).

Ticket 25 completes `OfflineHistory.restore` behind the ticket-24 reconstruction: a verified historical state becomes a new database identity whose committed history starts at transaction `1`. No public member, module descriptor, or durable byte layout changed (`additions: []`); the one new engine class is `StateRestore`, and two storage-layer acceptance rules are refined in place as recorded below.

- **Staged creation and the one import transaction.** `StateRestore` reuses normal creation publication on a unique sibling staging directory: `Database.builder(staging)` with the resolved integrity configuration publishes the empty genesis checkpoint and initial Manifest under a fresh Database UUID, then the import writes transaction `1` directly through the mutation log — one `SCHEMA_DEFINE` per retained descriptor in ascending `(Class ID, schema version)` order (the current binding and the class's Migration Paths ride on the current-version define; historical defines carry neither), one `INDEX_DEFINE` per live definition visible at the target, and one `OBJECT_PUT` per live object at its preserved OID encoded against its stored-version descriptor — and commits it under the new identity's own chain head and signature. No Java registration executes, no domain class, adapter, Upcaster, or tokenizer is loaded, and no source transaction ID, signature, or chain head is transplanted. When the target is the empty genesis state the record list is empty, so no import transaction exists (an empty commit is never recorded) and the restored database is the empty genesis pair alone.
- **Storage ordering refinement.** The log scanner and `LogTransaction` no longer reject a second `SCHEMA_DEFINE` for a Class ID within one transaction; the canonical strict `(Class ID, schema version)` ordering already rejects equal and descending versions, and ascending distinct versions are exactly what the import publishes. Registration publication is unchanged — `CatalogStaging` still emits one net `SCHEMA_DEFINE` per affected Class ID — so the refinement widens only what the scanner accepts. The `CommitBindingAcceptanceTest` duplicate-order pin now appends descending versions.
- **Allocator floors in the import checkpoint.** After the import commit, restore publishes the next checkpoint generation at transaction `1` whose header carries the target-visible floors (`oidHighWater` = greatest committed OID at the target, `indexHighWater` = greatest committed Index ID at the target) and replaces the Manifest with the import chain head. Deleted top OIDs and dropped top indexes therefore survive as header floors: reopening seeds the allocators from `max(checkpoint header, log scan)` as usual, so the next allocation in the restored database passes every identity the source ever committed at the target. Ticket 24's eligible-checkpoint validation is refined accordingly: header marks must *cover* the commit index's greatest committed identities rather than equal them, and the resolved target's OID high-water is raised to a selected checkpoint's floor plus one when the floor exceeds the log-derived value. In databases the log itself wrote, floors equal the greatest committed identities and both refinements are no-ops.
- **Destination safety and failure mapping.** Before any staging exists, restore requires the source to be an existing real directory (not a symlink), the destination parent to exist (missing parents are never created), and source and destination — compared on real paths — to be distinct with neither containing the other; violations fail `DESTINATION_IO_ERROR`. An existing destination that is not a completely empty real directory (nonempty directory, regular file, or symlink) fails `DESTINATION_NOT_EMPTY`. The restored integrity mode defaults to the source mode; an explicit override is required to change it, a signed target snapshots exactly one active signer from `RestoreOptions` before staging (missing, failing, or null-returning providers fail `DESTINATION_IO_ERROR` with no destination work done), and its public half becomes the staged database's only trusted verification key. After the staging handle closes, the staged database is verified in full under its new identity and mode, destination occupancy is rechecked under the same rules, and the staging directory is published by a single atomic move onto the absent or empty destination followed by a parent-directory force; a move the platform cannot make atomic fails `PUBLICATION_FAILED` with an existing empty destination unchanged, and a failed parent force removes the just-published tree rather than reporting success for an unconfirmed namespace entry. Every failure deletes the staging tree recursively and leaves no partial destination; the source is never modified. On Windows the same `DURABILITY_UNSUPPORTED` preflight as export fails restore before any file is created.
- **Pending retention.** Index definitions are imported verbatim, including custom-tokenizer and migration-dependent ones. Nothing is rebuilt or dropped during import (the import bypasses registration-time evolution); on the first real open, ticket 22's recovery computation rebuilds semantically available definitions and keeps the rest internally pending — never probed, never substituted — until a registration binds the tokenizer or the exact migration path.
- **Gate evidence.** `OfflineRestoreAcceptanceTest` proves the matrix in all three integrity modes over a source whose top OID was deleted and whose top index was dropped before the target: new identity, transaction-1 import with stored versions and complete catalogs, preserved OID/index allocation, pending-then-bound index and migration behavior, genesis and timestamp targets, explicit mode overrides in both directions, signed-without-signer rejection, every destination-validation rejection with source and destination untouched, existing-empty-destination publication, and the Windows preflight under a faked `os.name` (code-covered; no Windows execution evidence exists in this environment). CLI restore remains ticket 26.

### 9.18 CLI, Windows offline posture, and the History/Audit gate

Status: accepted. Date: 2026-12-15. Ticket: [26 — CLI, Windows offline posture, and History/Audit gate](../../.scratch/ozimdb-implementation/issues/26-cli-windows-offline-history-audit-gate.md).

Ticket 26 completes the `ozimdb.cli` module over the ticket-23-to-25 facade and closes the History/Audit milestone gate. No public API member, module descriptor, or durable byte layout changed (`additions: []`); the CLI lives in the new `org.ozim.db.cli` package (`Main`, `PemKeys`, `Reports`) inside the existing module and routes every operation through `OfflineHistory` unchanged.

- **Routing, streams, and exit codes.** `verify`, `export`, and `restore` accept exactly the Offline History Contract grammar (public contract §10.4 records the validation rules, the one-line stderr shapes, and the fixed code-to-exit mapping: output/destination/publication codes and `DURABILITY_UNSUPPORTED` exit 4, every other offline code exits 3, unmapped failures exit 1, usage exits 2). `verify` prints the Verification Report JSON to stdout — byte-identical to the object embedded in an Export Document, because both render the same report shape — and a failed verification that produced a report still emits it before exiting 3. `export` never writes to stdout. `restore` prints the new Restore Result JSON (schema version 1, `OZimDB.RestoreResult`, requested selection plus the resolved export-target shape, modes, destination, counts, OID high-water, embedded verification) and nothing on failure. Key files load eagerly before the source opens: PEM SubjectPublicKeyInfo verification keys (repeatable, duplicate Key IDs fail closed) and one PEM PKCS#8 Ed25519 signing key whose public half is derived from its seed by RFC 8032 point multiplication and self-checked with a sign/verify probe, since PKCS#8 carries no public point. Unreadable, malformed, or non-Ed25519 key material exits 3 with no stdout document; syntactically malformed option values exit 2.
- **Windows posture, precisely scoped.** The read-only exception is proven at both seams under a faked `os.name` (`Windows 11`) in child JVMs on this Linux host: API-level reconstruction and materialization succeed with the source byte-unchanged (`OfflineReconstructionAcceptanceTest`, `OfflineMaterializationAcceptanceTest`), CLI `verify` succeeds likewise, and CLI `export`/`restore` fail `DURABILITY_UNSUPPORTED` with exit 4 before any temporary, destination, or staging file exists (`CliAcceptanceTest`, alongside the ticket-24/25 API preflight tests). No real Windows execution, filesystem, or durability evidence exists in this environment, and none is claimed: ticket 26's two Windows checklist boxes stay unticked as part-proven, with the deviation recorded in the ticket. Real Windows evidence remains ticket 29's qualified-evidence scope.
- **Examples.** `SignedIntegrityExample` now generates an Ed25519 key pair (it previously generated RSA, which the engine rightly rejects), persists an account in a signed database, and proves the closed history verifies as `VALID`/`VERIFIED` offline against the trusted public key. `OfflineHistoryExample` now creates and closes its own source, then verifies, reconstructs, materializes through explicit `SchemaBindings`, exports, and restores, printing each observable outcome. `ExamplesExecutionAcceptanceTest` runs both as real module-path mains.
- **Benchmarks.** The new digest-validated `OfflineHistoryBenchmark` family measures verified offline open (complete full-history verification included), transaction-1 reconstruction, and transaction-1 export over a closed two-commit fixture; `BenchmarkFamilyAcceptanceTest` names it beside the pre-existing recovery family, and benchmark Smoke executes it from a clean build.
- **Gate evidence.** `CliAcceptanceTest` (27 tests) asserts exit code, stdout, and stderr exactly for every invocation it makes, across codes 0-4; the Offline suites, `FullHistoryVerificationAcceptanceTest`, `ExamplesExecutionAcceptanceTest`, `BenchmarkFamilyAcceptanceTest`, and `JavaSourceLayoutAcceptanceTest` pass targeted with non-zero XML counts before the gate recorded in the ticket.

### 9.19 Integrated crash, concurrency, resource, and fuzz hardening

Status: accepted. Date: 2026-12-15. Ticket: [27 — Integrated crash, concurrency, resource, and fuzz hardening](../../.scratch/ozimdb-implementation/issues/27-integrated-crash-concurrency-resource-fuzz-hardening.md).

Ticket 27 changes no public member, module descriptor, or durable byte layout (`additions: []`); it closes the Hardening milestone's deterministic evidence over the completed surface. The rules it pins are the ones the earlier tickets built, restated as invariants over hostile input:

- **Deterministic fuzz, typed outcomes only.** `HardeningScenarios` (mutation-log fixture, fixed seed 27) mutates valid encoded values, schema types, schema-define/object/index payloads, checkpoint schema/object/index block payloads, genesis Manifest and checkpoint artifacts, and whole segment files — per-byte flips and sets, every truncation, trailing appends, and a seeded multi-flip walk. Every mutated input either decodes completely or fails with the typed codec, publication, or log failure; no unchecked exception escapes any decoder or the read-only log scan. Where a decode has a re-encoding (values, schema types, schema-define, object-put, and index-define payloads), an accepted input re-encodes byte-for-byte to itself. The seeded walk runs twice per fixture run and its outcome digest must repeat, so the retained evidence stays byte-for-byte reproducible with no timestamps or absolute paths.
- **Hostile counts and lengths fail before allocation.** A container count (array, list, set, map) that exceeds the bytes remaining in its payload, a framed checkpoint block count that exceeds its block, an index field count that exceeds the remaining bytes, and string/bytes/enum/opaque lengths at or beyond the enclosing payload all fail `LENGTH_OUT_OF_RANGE` without allocating from the untrusted value. Bounds arithmetic stays overflow-free (`length > limit - position`, totals computed in `long`), which `BoundsArithmeticAcceptanceTest` continues to guard at the source.
- **The nesting bound is every layer's bound.** The hard limit of 256 applies on encode and on decode, for schema types and for values, through array, list, set, optional, and map key/value chains alike; depth 256 is accepted and depth 257 fails `NESTING_TOO_DEEP`, never a stack overflow.
- **The read-only log scan is read-only under mutation.** A mutated segment scans or fails typed; it never reports more committed transactions than were seeded, and the scan never modifies the segment bytes it examined.
- **Failure publishes nothing, at the public seam.** `IntegratedHardeningAcceptanceTest` proves on the real engine in all three Integrity Modes: a schema batch rejected for one invalid declaration registers no class at all (`FINAL_POJO_FIELD_UNSUPPORTED`, then `CLASS_NOT_REGISTERED`); an adapter that refuses one value (`ADAPTER_ROUNDTRIP_MISMATCH`) rolls back the whole write overlay including the valid object staged before it, and the aborted provisional OID is allocated again by the next transaction; a rejected or aborted index definition leaves the committed catalog and query results untouched. Hostile query bounds (`offset`/`limit` at `Integer.MAX_VALUE`, negative values) are answered without allocating the bound, and a million-scale string/bytes/list payload round-trips through close and reopen.
- **Gate evidence.** `HardeningAcceptanceTest` and `IntegratedHardeningAcceptanceTest` pass targeted in all three Integrity Modes with zero skips before the clean gate recorded in the ticket; the crash-matrix, subprocess-lease, SWMR, schema, query/index, offline, crypto, and CLI suites rerun targeted with non-zero XML counts, and the full clean acceptance gate retains the machine-readable results, the crash coverage ledger, and the environment manifest. The crash coverage index needs no row change: all 87 rows already carried three-mode evidence, and the fuzz strengthens the scan and publication rows without changing any row's state.
