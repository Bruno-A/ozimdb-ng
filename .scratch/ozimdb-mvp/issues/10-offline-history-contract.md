# Offline History Contract

Type: grilling
Status: resolved
Blocked by: 04, 05, 09

## Question

What exact point-in-time reconstruction, deterministic JSON export, integrity-first restore, OID preservation, missing-class handling, and failure contract should the Java API and CLI expose?

## Answer

Accepted by Bruno on 2026-11-25.

### Operating model

- Offline history is a read-only, verified view of a quiescent Database Directory.
- `OfflineHistory.open` acquires the normal exclusive directory lease without modifying source files, then performs complete full-history verification from genesis through the current head before returning.
- `verify`, `reconstruct`, `export`, and `restore` all require this quiescent, verified source. A live source fails with `SOURCE_BUSY`; an invalid or unverifiable source aborts. There is no bypass.
- A valid `TRANSACTION_BEGIN` with uncommitted complete mutations or a short final tail is a `RECOVERABLE_CRASH_TAIL` warning; offline operations reconstruct only the committed prefix and never modify the source or append ABORT.
- Signed-mode verification uses the externally trusted verification-key set and requires every historical signing key, as specified by **Integrity Format and Keys**. An optional expected Database UUID pins the intended source.
- The source lease remains held until `OfflineHistory.close`. The facade is thread-confined; `close` is idempotent and inherits Database lease/channel cleanup and `CLOSE_FAILED` semantics; use after proven close throws `IllegalStateException`.
- Immutable `HistoricalState`, `MaterializedHistory`, `RestoreResult`, and `VerificationReport` values remain usable after close.

### History Target and resolution

`HistoryTarget` is a closed selector with exactly two variants:

```java
HistoryTarget.atTransaction(TransactionId transactionId);
HistoryTarget.atOrBefore(Instant instant);
```

Resolution rules:

- Transaction `0` resolves to the genesis empty Current State.
- A positive transaction target must identify an actual committed transaction at or before the current head. Aborted, unknown, and beyond-head targets fail with `TARGET_NOT_FOUND`.
- A timestamp target resolves to the greatest `(Commit Timestamp, Transaction ID)` pair at or before the requested instant.
- A timestamp before the first commit resolves to genesis; a timestamp after the head resolves to the head.
- Resolution does not assume a monotonic wall clock. It compares commit metadata rather than log position.
- `Instant` precision is nanoseconds. Exported timestamps use canonical UTC ISO-8601 with `Z` and fractional seconds in 0, 3, 6, or 9 digits. CLI `--at` accepts only RFC3339 UTC text ending in `Z`, with 0–9 fractional digits.

A resolved target records the requested selector, resolved Transaction ID, Commit Timestamp, mutation count, mutation digest, Chain Head, signing Key ID when applicable, and the source OID high-water mark at that transaction. Genesis has no commit-only metadata, so its timestamp, mutation count, digest, and signing Key ID are `null`; its Chain Head is the Genesis Hash in chained modes and `null` in `NONE` mode.

### Reconstruction

1. Resolve the History Target against the fully verified commit metadata.
2. Select the newest complete valid final Checkpoint Generation whose name was directory-synced and whose transaction ID is at or before the resolved transaction, even if a newer Manifest no longer references it.
3. Independently validate that checkpoint's structure, CRCs, SHA-256, signature, counts, high-water marks, and binding to the chain reconstructed at its transaction.
4. Replay committed mutations after the checkpoint through the resolved transaction. Validate BEGIN/COMMIT/ABORT ordering; validate aborted transactions but do not apply them.
5. Rebuild derived indexes whose semantics are available from authoritative restored state; retain other structurally valid definitions as internally pending/unusable without loading domain classes, adapters, Upcasters, or custom tokenizers.
6. Ignore checkpoints after the target, temporary files, and invalid/ineligible final artifacts; retain valid older final generations as eligible candidates.

A defective eligible checkpoint is fatal with `ELIGIBLE_CHECKPOINT_INVALID`; reconstruction never silently falls back to an older checkpoint. Reconstruction never modifies the source.

`HistoricalState` is immutable and class-independent. It exposes:

- the resolved History Target;
- the complete source `VerificationReport`;
- the Schema Catalog snapshot visible at the target;
- the Index Catalog snapshot visible at the target;
- live objects keyed by OID, each stored at its original Class ID and Schema Version;
- the OID high-water mark at the target.

Raw reconstruction never loads domain classes, executable adapters, Upcasters, or custom tokenizers.

### Java API

The public facade has this shape; package names belong to **Public API and Modules**:

```java
public interface OfflineHistory extends AutoCloseable {
    static OfflineHistory open(Path source, OfflineOptions options);

    VerificationReport verificationReport();

    HistoricalState reconstruct(HistoryTarget target);

    MaterializedHistory materialize(
            HistoryTarget target,
            HydrationOptions options);

    void export(Path output, HistoryTarget target);

    RestoreResult restore(
            Path destination,
            HistoryTarget target,
            RestoreOptions options);

    @Override
    void close();
}
```

Supporting models:

- `OfflineOptions` is an immutable builder-based value supplying the optional expected Database UUID and verification-key provider.
- `HydrationOptions` is an immutable builder-based value supplying the `ClassLoader`, schema bindings, Upcaster registry, explicit value adapters, and module-opening policy.
- `RestoreOptions` is an immutable builder-based value supplying an optional integrity-mode override and optional signing-key provider.
- `HistoricalState` is an immutable value containing the resolved target, Verification Report, catalog snapshots, OID-keyed `IRObject` map, and OID high-water mark.
- `MaterializedHistory` is an immutable value containing the source `HistoricalState` and an OID-keyed Java object map.
- `RestoreResult` is an immutable value containing the source Database UUID, requested and resolved targets, source and target integrity modes, destination path, schema/index/object counts, restored OID high-water mark, and source Verification Report.

Programmer errors such as null arguments throw `IllegalArgumentException`. Operational failures throw `OfflineHistoryException`.

### Missing classes and optional materialization

- `reconstruct`, `export`, and `restore` remain fully class-independent.
- `materialize` is a separate explicit operation over the selected Historical State. It has no database or session access.
- Materialization uses the target's pinned Schema Catalog, Durable Catalog Binding version, explicit Runtime Java Binding mappings, and the same hydration, identity-map, cycle, field, and constructor policies as normal reads. Every reachable class and persisted field must be explicitly mapped; no binary-name or ambient-classloading inference is performed.
- Shared references and supported cycles preserve identity within the returned `MaterializedHistory`.
- Materialization is all-or-nothing. A missing class, binding, Upcaster, required module opening, invalid migration output, or constructor failure returns no partial object graph.
- `CLASS_UNAVAILABLE` and `MIGRATION_FAILED` errors identify the OID when known, Class ID, source and target Schema Versions, Upcaster ID when applicable, and cause.
- Failure to materialize never prevents raw reconstruction or export.

### Export Document version 1

#### File publication

- Java export is Path-only. It does not accept an `OutputStream` and does not stream the document to stdout.
- The output path must not exist. An existing path fails with `OUTPUT_EXISTS`; overwrite and force-overwrite are not supported.
- Export writes a unique sibling temporary file, flushes and forces it, then publishes it atomically. A failure leaves no output document.
- CLI `export` requires `--output` and keeps stdout empty on success.

#### Canonical JSON

Export Document version 1 is compact UTF-8 JSON without a BOM, with a single trailing LF. Object fields are emitted in the fixed order defined below rather than sorted alphabetically. Strings reject unpaired surrogates, apply no Unicode normalization, escape only JSON-required characters and control characters, and emit non-ASCII text directly. `/` is not escaped.

All 64-bit identities outside the embedded Verification Report are decimal strings. This includes Database UUID-independent numeric IDs such as OID, Transaction ID, Class ID, Field ID, Index ID, and high-water marks. `schemaVersion`, Schema Versions, counts, and `unique` use JSON integers or booleans. The embedded Verification Report retains its existing schema unchanged, including its integer fields.

The fixed top-level field order is:

```json
{
  "schemaVersion": 1,
  "kind": "OZimDB.HistoricalState",
  "source": {},
  "target": {},
  "verification": {},
  "schemas": {},
  "indexes": [],
  "objects": []
}
```

- `source` has fixed fields `databaseUuid` and `integrityMode`.
- `target` has fixed fields `selection`, `resolvedTransactionId`, `commitTimestamp`, `mutationCount`, `mutationDigest`, `chainHead`, `signingKeyId`, and `oidHighWater`.
- `selection` is either `{"kind":"TRANSACTION","transactionId":"..."}` or `{"kind":"TIMESTAMP","instant":"..."}`.
- `verification` is the exact immutable JSON representation defined by **Integrity Format and Keys**.
- `schemas` has fixed fields `descriptors`, `bindings`, and `migrationPaths`.
- `indexes` contains the complete Index Catalog visible at the target.
- `objects` contains only live objects at the target.

#### Catalog encoding

Schema descriptors are sorted by numeric Class ID, then Schema Version. Each descriptor has fixed fields:

```text
classId, schemaVersion, superclassClassId, javaBinaryName, fields
```

`superclassClassId` and `javaBinaryName` may be `null`. Java names are informational and never identity. Fields are sorted by numeric Field ID and have fixed fields:

```text
fieldId, name, type, adapterId, adapterVersion, enumNames
```

`adapterId`, `adapterVersion`, and `enumNames` may be `null`. `adapterVersion` is a positive JSON integer when `adapterId` is present. Enum names are sorted by UTF-8 byte order.

Current class bindings are sorted by Class ID and have fixed fields `classId`, `schemaVersion`, and `javaBinaryName`.

Migration Paths are sorted by Class ID, source Schema Version, then target Schema Version. Each has fixed fields `classId`, `fromVersion`, `toVersion`, and `steps`. Each step has fixed fields `upcasterId`, `fromVersion`, and `toVersion`. Executable Upcaster code is not embedded.

Indexes are sorted by numeric Index ID and have fixed fields:

```text
indexId, classId, kind, fieldIds, unique, tokenizerId
```

`kind` is `SINGLE_FIELD`, `COMPOSITE`, or `FULL_TEXT`. `unique` is an export-only compatibility constant and is always `false`; it does not add a public `IndexDescriptor` property or unique-constraint support. `fieldIds` preserves declared key order. `tokenizerId` is `null` except for full-text indexes.

Objects are sorted by numeric OID and have fixed fields `oid`, `classId`, `schemaVersion`, and `fields`. Object fields are sorted by numeric Field ID and have fixed fields `fieldId` and `value`.

#### Closed schema-type grammar

A schema type is one of:

- `{"kind":"PRIMITIVE","name":"..."}` where name is `boolean`, `byte`, `short`, `int`, `long`, `float`, `double`, or `char`;
- `{"kind":"BOXED","name":"..."}` where name is `Boolean`, `Byte`, `Short`, `Integer`, `Long`, `Float`, `Double`, or `Character`;
- a simple kind with no additional fields: `STRING`, `BIG_DECIMAL`, `BIG_INTEGER`, `UUID`, `BYTE_ARRAY`, `ENUM`, `INSTANT`, `DURATION`, `PERIOD`, `LOCAL_DATE`, `LOCAL_DATE_TIME`, `LOCAL_TIME`, `OFFSET_DATE_TIME`, `OFFSET_TIME`, `ZONED_DATE_TIME`, `ZONE_ID`, `ZONE_OFFSET`, or `OPAQUE`;
- `{"kind":"REFERENCE","targetClassId":"..."}` for a managed-reference leaf;
- `{"kind":"ARRAY","element":...}`, `{"kind":"LIST","element":...}`, `{"kind":"SET","element":...}`, or `{"kind":"OPTIONAL","element":...}`;
- `{"kind":"MAP","key":...,"value":...}`.

No other type kinds are valid in version 1.

#### Closed value grammar

Every value is a tagged node:

- `{"type":"NULL"}`;
- `{"type":"BOOLEAN","value":true|false}`;
- `{"type":"BYTE|SHORT|INT|LONG","value":"<decimal>"}`;
- `{"type":"FLOAT|DOUBLE","value":"<canonical Java floating-point text>"}`, including `NaN`, `Infinity`, and `-Infinity`;
- `{"type":"CHAR","value":"<one Unicode code point>"}`;
- `{"type":"STRING|BIG_DECIMAL|BIG_INTEGER|UUID|ENUM|INSTANT|DURATION|PERIOD|LOCAL_DATE|LOCAL_DATE_TIME|LOCAL_TIME|OFFSET_DATE_TIME|OFFSET_TIME|ZONED_DATE_TIME|ZONE_ID|ZONE_OFFSET","value":"<canonical text>"}`;
- `{"type":"BYTE_ARRAY","encoding":"BASE64","value":"..."}`;
- `{"type":"OPAQUE","adapterId":"...","adapterVersion":1,"encoding":"BASE64","value":"..."}`;
- `{"type":"ARRAY|LIST|SET","values":[...]}`;
- `{"type":"MAP","entries":[{"key":...,"value":...}]}`;
- `{"type":"OPTIONAL","value":...}` or `{"type":"OPTIONAL_EMPTY"}`;
- `{"type":"OID_REFERENCE","value":"<decimal>"}`.

Durable adapter-version metadata and its alignment across descriptors, opaque values, binary payloads, and this Export Document are fixed by [Schema Value Binary Codec and Adapter Metadata](30-schema-value-binary-codec-and-adapter-metadata.md). Export Document version 1 is explicitly amended before first release.

Canonical scalar text rules:

- `BigDecimal` uses plain decimal notation without an exponent; `BigInteger` uses decimal notation.
- UUIDs use canonical lowercase text.
- Floating-point values use `Float.toString` or `Double.toString`.
- `Instant` uses ISO-8601 UTC; other temporal values use their deterministic Java 17 ISO representation; zone values use `ZoneId.getId()` or `ZoneOffset.getId()`.
- Base64 uses the standard padded alphabet.
- Lists and arrays preserve encounter order.
- Set elements are sorted by the UTF-8 bytes of their canonical value-node JSON.
- Map entries are sorted by the UTF-8 bytes of their canonical key-node JSON.
- Concrete collection implementations are never encoded.

### State Restore

Restore means **State Restore**, not History Clone:

- It accepts only a verified source Database Directory. An Export Document is not a restore input.
- It creates a new database with a new Database UUID and fresh transaction and integrity-chain history.
- Database creation still publishes the empty genesis state. The selected state is then installed in one atomic initial import transaction, so the new database's committed history starts at transaction `1`.
- It preserves every live OID and the source OID high-water mark at the selected target, including gaps caused by deleted objects.
- It preserves the complete Schema Catalog and Index Catalog visible at the target, including historical descriptors, current bindings, Migration Paths, Upcaster IDs, index definitions, and the target-visible index high-water mark internally. This verified transfer imports durable catalog metadata directly rather than executing application registration; subsequent Java use enforces class-binding and executable-Upcaster availability. Semantically available derived indexes are rebuilt; custom-tokenizer or migration-dependent definitions remain pending/unusable rather than silently substituting semantics.
- Source Transaction IDs, mutation records, signatures, and Chain Head are not transplanted.
- Source provenance is returned to the caller but is not persisted as part of the new database history.

Restore safety rules:

- The source must be an existing real directory, not a symlink.
- The destination parent must exist. Missing parents are not created.
- The destination must be absent or an existing completely empty real directory, not a symlink.
- Source and destination must be distinct and neither may contain the other.
- Restore builds a unique sibling staging directory on the same filesystem, writes and forces the complete new database, validates the staged database, rechecks destination occupancy, and publishes atomically.
- If the platform cannot publish atomically over an existing empty destination, restore fails closed and leaves that destination unchanged.
- Overwrite, merge, repair, and partial publication are forbidden. A failure removes staging artifacts and leaves no partial destination database.

The restored integrity mode defaults to the source mode. Changing it requires an explicit `RestoreOptions` or CLI override. A signed target requires exactly one active signer; source verification still requires every historical verification key.

`RestoreResult` contains the source Database UUID, requested and resolved History Targets, source and target integrity modes, destination path, schema/index/object counts, restored OID high-water mark, and the source Verification Report. It contains no timestamps or durations.

### Failure contract

Offline operational failures use one unchecked `OfflineHistoryException` with a closed `OfflineErrorCode`. Cross-cutting durable-publication failures, including Windows `export`/`restore` preflight, use `DurabilityException` with core `DURABILITY_UNSUPPORTED` instead:

```text
SOURCE_BUSY
VERIFICATION_FAILED
TARGET_NOT_FOUND
ELIGIBLE_CHECKPOINT_INVALID
ADAPTER_UNAVAILABLE
ADAPTER_VERSION_MISMATCH
CLASS_UNAVAILABLE
CLASS_NOT_REGISTERED
INVALID_SCHEMA_DEFINITION
SCHEMA_VERSION_CONFLICT
MIGRATION_REQUIRED
UPCASTER_MISSING
MIGRATION_FAILED
MODULE_NOT_OPEN
AMBIGUOUS_FIELD_BINDING
INCOMPATIBLE_FIELD_TYPE
UNSUPPORTED_GRAPH_CYCLE
FIELD_ACCESS_FAILED
UNSUPPORTED_CONTAINER_VALUE
FINAL_POJO_FIELD_UNSUPPORTED
CONSTRUCTOR_REJECTED
CONSTRUCTOR_NORMALIZATION_UNSUPPORTED
ADAPTER_ROUNDTRIP_MISMATCH
OUTPUT_EXISTS
OUTPUT_IO_ERROR
DESTINATION_NOT_EMPTY
DESTINATION_IO_ERROR
PUBLICATION_FAILED
```

The exception carries structured, nullable-when-inapplicable fields:

```text
code
operation
source
requestedTarget
resolvedTarget
output
destination
verificationReport
oid
classId
fieldId
expectedSchemaType
actualSchemaType
referenceTargetClassId
bindingJavaBinaryName
cyclePath
sourceSchemaVersion
targetSchemaVersion
upcasterId
cause
```

Human-readable messages are derived from these fields and are not part of the machine contract. No failure returns partial state, a partial Export Document, or a partially published restored database.

### CLI

```text
ozimdb verify <source>
    [--expect-uuid <uuid>]
    [--verification-key <key-id>=<path>]...

ozimdb export <source>
    (--transaction-id <n> | --at <instant>)
    --output <path>
    [--expect-uuid <uuid>]
    [--verification-key <key-id>=<path>]...

ozimdb restore <source> <destination>
    (--transaction-id <n> | --at <instant>)
    [--expect-uuid <uuid>]
    [--verification-key <key-id>=<path>]...
    [--integrity-mode NONE|HASH_CHAIN|SIGNED_HASH_CHAIN]
    [--signing-key <key-id>=<path>]
```

- Exactly one of `--transaction-id` and `--at` is required for `export` and `restore`.
- `--verification-key` is repeatable. Each file is PEM-wrapped X.509 SubjectPublicKeyInfo containing an Ed25519 public key.
- `--signing-key` is single-valued. Its file is unencrypted PEM-wrapped PKCS#8 containing an Ed25519 private key.
- Key IDs are supplied explicitly and must satisfy **Integrity Format and Keys**. Fingerprints are derived; duplicate IDs, mismatches, malformed PEM, and non-Ed25519 keys fail closed.
- Encrypted keys, passwords, and KeyStores are not supported by the MVP CLI. The Java provider API remains broader.
- `verify` writes the existing deterministic Verification Report JSON to stdout and diagnostics to stderr.
- `export` writes only the atomic output file and keeps stdout empty.
- `restore` writes deterministic `RestoreResult` JSON to stdout and diagnostics to stderr.
- Failed `export` and `restore` commands emit no success document. Failed `verify` commands still emit their report.

CLI exit codes:

| Code | Meaning |
|---|---|
| `0` | Success; for `verify`, `VALID` |
| `1` | Unexpected internal failure |
| `2` | Usage error |
| `3` | Source, integrity, or target failure |
| `4` | Output, destination, or publication failure |

### Consequences and scope

- Offline operations cannot run against a live source and pay the cost of complete history verification.
- Signed offline operations require the complete historical trust set.
- JSON is an audit and interchange format, not an authority for restore.
- History Clone is outside this effort. The MVP restores state into a new identity rather than reproducing a binary history prefix.
- Public API compatibility across minor releases is defined by [Public API and Modules](12-public-api-and-modules.md) and its [public API contract](../../../docs/api/public-api-contract.md).

Architectural record: [Offline History, Export, and Restore](../../../docs/adr/0008-offline-history-and-restore.md).
