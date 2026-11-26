# Schema Value Binary Codec and Adapter Metadata

Type: grilling
Status: resolved
Blocked by: 04, 05, 10, 12, 18, 25, 26, 28

## Question

What exact version-1 binary payload contract should encode Schema Descriptors—including recursive ReferenceType target ClassIds, registered superclass identity, and Durable Catalog Binding updates—every closed IR value, and the INDEX_DEFINE/INDEX_DROP/checkpoint index-definition catalog payloads; and how should adapter ID/version metadata remain durable and migratable across FieldDescriptor, OpaqueValue, mutation/checkpoint payloads, and Export Document without changing the accepted value kinds or silently introducing container identity?

## Answer

Accepted by Bruno on 2026-11-26.

### Common notation and payload prefix

All integers are big-endian and structures are tightly packed in declaration order.

```text
u8/u16/u32/u64/i32/i64   unsigned/signed fixed-width integer
text                     u32 byte_length || strict UTF-8 bytes
blob                     u32 byte_length || arbitrary bytes
opt<T>                   u8 presence (0 or 1) || T when present
count                    u32
```

Every typed mutation payload and checkpoint block payload begins with:

```text
payload_major u8 = 1
payload_minor u8 = 0
reserved u16 = 0
```

This four-byte prefix is `PV1`. Decoders require exactly `1.0`, zero reserved bytes, and exact payload consumption. Trailing bytes are forbidden.

Strings reject a BOM, invalid UTF-8, and unpaired surrogates. No Unicode normalization is performed. All length/count arithmetic is checked before allocation or casting.

### SchemaType binary tags

`SchemaType` is self-describing and recursive.

| Tag | Type | Body |
|---:|---|---|
| `0x01` | `PrimitiveType.BOOLEAN` | none |
| `0x02` | `PrimitiveType.BYTE` | none |
| `0x03` | `PrimitiveType.SHORT` | none |
| `0x04` | `PrimitiveType.INT` | none |
| `0x05` | `PrimitiveType.LONG` | none |
| `0x06` | `PrimitiveType.FLOAT` | none |
| `0x07` | `PrimitiveType.DOUBLE` | none |
| `0x08` | `PrimitiveType.CHAR` | none |
| `0x11` | `BoxedType.BOOLEAN` | none |
| `0x12` | `BoxedType.BYTE` | none |
| `0x13` | `BoxedType.SHORT` | none |
| `0x14` | `BoxedType.INT` | none |
| `0x15` | `BoxedType.LONG` | none |
| `0x16` | `BoxedType.FLOAT` | none |
| `0x17` | `BoxedType.DOUBLE` | none |
| `0x18` | `BoxedType.CHARACTER` | none |
| `0x21` | `STRING` | none |
| `0x22` | `BIG_DECIMAL` | none |
| `0x23` | `BIG_INTEGER` | none |
| `0x24` | `UUID` | none |
| `0x25` | `BYTE_ARRAY` | none |
| `0x26` | `ENUM` | none |
| `0x27` | `INSTANT` | none |
| `0x28` | `DURATION` | none |
| `0x29` | `PERIOD` | none |
| `0x2A` | `LOCAL_DATE` | none |
| `0x2B` | `LOCAL_DATE_TIME` | none |
| `0x2C` | `LOCAL_TIME` | none |
| `0x2D` | `OFFSET_DATE_TIME` | none |
| `0x2E` | `OFFSET_TIME` | none |
| `0x2F` | `ZONED_DATE_TIME` | none |
| `0x30` | `ZONE_ID` | none |
| `0x31` | `ZONE_OFFSET` | none |
| `0x32` | `OPAQUE` | none |
| `0x40` | `ReferenceType` | `targetClassId u64` |
| `0x50` | `ArrayType` | `element SchemaType` |
| `0x51` | `ListType` | `element SchemaType` |
| `0x52` | `SetType` | `element SchemaType` |
| `0x53` | `OptionalType` | `value SchemaType` |
| `0x54` | `MapType` | `key SchemaType`, `value SchemaType` |

Tag `0x7F` is reserved for the deprecated targetless `SimpleType.OID_REFERENCE` token and is always rejected in durable data. All other unknown tags are fatal.

`byte[]` uses `BYTE_ARRAY`; other primitive arrays use `ARRAY`. Thus `byte[][]` is `ArrayType(BYTE_ARRAY)`.

### IRValue binary tags

`IRValue` is a closed tagged tree.

| Tag | Variant | Body |
|---:|---|---|
| `0x00` | `NullValue` | none |
| `0x01` | `BooleanValue` | `u8 0 or 1` |
| `0x02` | `IntegralValue` | `width u8`, then signed integer or CHAR code point |
| `0x03` | `FloatingValue` | `width u8`, then IEEE-754 bits |
| `0x04` | `DecimalValue` | `kind u8`, then canonical decimal text |
| `0x05` | `StringValue` | `text` |
| `0x06` | `EnumValue` | enum-name `text` |
| `0x07` | `UuidValue` | 16 bytes |
| `0x08` | `BytesValue` | `blob` |
| `0x09` | `ArrayValue` | `count u32`, values |
| `0x0A` | `ListValue` | `count u32`, values |
| `0x0B` | `SetValue` | `count u32`, canonically sorted values |
| `0x0C` | `MapValue` | `count u32`, canonically sorted key/value pairs |
| `0x0D` | present Optional | one non-null value |
| `0x0E` | empty Optional | none |
| `0x0F` | `OidReference` | positive `oid u64` |
| `0x10` | `OpaqueValue` | Adapter ID `text`, version `u32`, `blob` |
| `0x11` | `TemporalValue` | temporal kind `u8`, temporal body |

Widths:

- Integral width: `1`, `2`, `4`, or `8`, signed two's-complement big-endian.
- Floating width: `4` or `8`, IEEE-754 binary32/binary64 big-endian.
- Decimal kind: `1=BIG_DECIMAL`, `2=BIG_INTEGER`.

`CHAR` and `CHARACTER` use `IntegralValue` width `4` containing a Unicode scalar value. Surrogate code points are rejected. No new `CharValue` variant is introduced.

No concrete collection implementation, container identity, alias table, or Java class name is encoded.

### Scalar canonical forms

| Value | Canonical binary form |
|---|---|
| Boolean | `00` or `01`; all other bytes invalid |
| Byte/short/int/long | Exact schema width, signed two's-complement |
| Float/double | Exact schema width, IEEE-754 bits; infinities and signed zero preserved |
| NaN | Positive quiet NaN only: `7fc00000` or `7ff8000000000000`; noncanonical NaN payloads are rejected on decode |
| Char/Character | `u32` Unicode scalar, `0..0x10FFFF`, excluding surrogate range |
| String | Strict UTF-8, no BOM, no normalization |
| BigDecimal | `toPlainString()` form, no exponent/leading plus; scale and trailing fractional zeros preserved |
| BigInteger | Canonical decimal, optional `-`, no leading zero except `0` |
| Enum | Exact UTF-8 enum name; never ordinal |
| UUID | 16-byte network order |
| Byte array | Raw bytes; zero length valid |
| OID reference | Positive `u64`; target Class ID is not duplicated |
| Opaque | Adapter ID, positive version, arbitrary bytes; zero-length bytes valid |

Codec identity is byte-canonical and scale-sensitive. Query/index comparison semantics are fixed separately by [Index Key Type and Comparator Contract](31-index-key-type-and-comparator-contract.md); codec bytes are not query order.

### Temporal binary forms

| Kind | Type | Body |
|---:|---|---|
| `1` | `INSTANT` | `epochSecond i64`, `nano u32` |
| `2` | `DURATION` | `seconds i64`, `nano u32` |
| `3` | `PERIOD` | `years i32`, `months i32`, `days i32` |
| `4` | `LOCAL_DATE` | `year i32`, `month u8`, `day u8` |
| `5` | `LOCAL_DATE_TIME` | local-date body, then local-time body |
| `6` | `LOCAL_TIME` | `hour u8`, `minute u8`, `second u8`, `nano u32` |
| `7` | `OFFSET_DATE_TIME` | local-date-time body, `offsetSeconds i32` |
| `8` | `OFFSET_TIME` | local-time body, `offsetSeconds i32` |
| `9` | `ZONED_DATE_TIME` | local-date-time body, `offsetSeconds i32`, zone-ID `text` |
| `10` | `ZONE_ID` | zone-ID `text` |
| `11` | `ZONE_OFFSET` | `offsetSeconds i32` |

Validation:

- Nanoseconds are `0..999,999,999`.
- Dates/times use Java ranges; invalid values are rejected, never normalized.
- Offset seconds must be accepted by `ZoneOffset.ofTotalSeconds`.
- Zone IDs are exact text without Unicode normalization.
- Raw decoding validates structure/ranges without requiring current tzdb availability.
- Java materialization resolves the zone and verifies the stored local/offset/zone tuple.
- `ZonedDateTime` retains local components, offset, and zone ID so tzdb changes do not silently rewrite historical local time.

### Nullability, containers, and type matching

- `NULL` is invalid for primitive SchemaTypes.
- `NULL` is valid for boxed, simple, reference, array, list, set, map, and Optional positions.
- Direct primitive-array elements cannot be null.
- Arrays of reference/container types may contain null elements.
- `List`, `Set`, `Map`, and Optional component types use wrapper/reference SchemaTypes, never primitive types.
- Null Optional field: `NULL`.
- `Optional.empty()`: tag `0x0E`.
- Present Optional: tag `0x0D` plus a non-null value.
- Map keys and values may independently be null when their component types are nullable.
- Set elements and map entries use complete encoded bytes for canonical ordering; duplicates are rejected.
- Arrays/lists preserve encounter order and duplicates.
- Every value tag/body must match its SchemaType, including integral/floating width, enum vocabulary, reference target, and temporal kind.
- `OidReference` is valid only for `ReferenceType`; the referenced object's concrete ClassId is validated during graph validation.
- `OpaqueValue` is valid only for a top-level custom-adapted `OPAQUE` field and must match its descriptor adapter pair.

### Adapter static contract

`TypeAdapter` gains additive default methods:

```java
default SchemaType schemaType() {
    return SchemaType.SimpleType.OPAQUE;
}

default List<String> enumNames() {
    return List.of();
}
```

Rules:

- Registration validates these declarations without executing adapter code.
- The default remains opaque.
- A non-opaque adapter explicitly declares its persisted SchemaType.
- A field containing enum leaves supplies one shared `enumNames()` vocabulary.
- Declared adapter types must be non-reference and contain no nested opaque leaves.
- Adapter output must exactly match the declared type and contain no OID references.
- Nested opaque/component-adapter bindings are not supported.
- Two different enum vocabularies in one field, such as `Map<EnumA, EnumB>`, are rejected unless represented through an explicit opaque adapter.

### Schema descriptor and catalog payloads

```text
AdapterIdentity:
    adapterId text
    adapterVersion u32

FieldBody:
    fieldId u64
    name text
    schemaType SchemaType
    adapter opt<AdapterIdentity>
    enumNameCount u32
    enumNames text[enumNameCount]

DescriptorBody:
    superclassClassId opt<u64>
    javaBinaryName opt<text>
    fieldCount u32
    fields FieldBody[fieldCount]

DescriptorFull:
    classId u64
    schemaVersion u32
    DescriptorBody
```

Rules:

- IDs and versions are positive; adapter version is `1..Integer.MAX_VALUE`.
- Fields are strictly ascending by Field ID and unique.
- `superclassClassId` absent means direct `Object`/`Record`; present value is positive and registered.
- Java and field names are informational, never identity.
- Adapter metadata is absent for implicit built-ins and present for every custom-adapted field.
- `enumNameCount=0` when the SchemaType contains no `ENUM` leaf.
- Fields containing enum leaves carry one non-null vocabulary, unique and sorted by UTF-8 bytes; every enum leaf uses it.
- `OPAQUE` requires custom adapter metadata and is top-level only.
- Reference targets and superclass IDs may resolve elsewhere in the same atomic schema transaction.

### SCHEMA_DEFINE and Durable Catalog Binding updates

One net `SCHEMA_DEFINE` record is emitted per affected ClassId, ordered by ClassId and descriptor Schema Version.

```text
SCHEMA_DEFINE payload:
    PV1
    classId u64
    schemaVersion u32
    changeFlags u16
    reserved u16 = 0
    if bit 0: DescriptorBody
    if bit 1: CatalogBindingBody
    if bit 2:
        migrationPathCount u32
        migrationPaths MigrationPathBody[migrationPathCount]
```

```text
CatalogBindingBody:
    javaBinaryName opt<text>

MigrationPathBody:
    fromVersion u32
    toVersion u32
    stepCount u32
    steps UpcasterStep[stepCount]

UpcasterStep:
    upcasterId text
    fromVersion u32
    toVersion u32
```

Rules:

- At least one change flag is set.
- New class/version: descriptor and binding are present for the same target version.
- Pure class/package rename: binding only.
- Exact re-registration and pure accessor/field rename with stable IDs: no durable record.
- Migration paths are additive, immutable, and sorted by source/target version.
- A zero-step path represents built-in automatic compatible evolution.
- Reference/superclass validation occurs after all entries in the atomic transaction are read.
- Any descriptor/binding/path failure rejects the whole transaction.

### Checkpoint schema blocks

Schema blocks contain tagged catalog entries:

```text
SchemaCatalogEntry:
    entryKind u8
    if 1: DescriptorFull
    if 2: CatalogBindingFull
    if 3: MigrationPathFull

CatalogBindingFull:
    classId u64
    targetVersion u32
    javaBinaryName opt<text>

MigrationPathFull:
    classId u64
    MigrationPathBody
```

Each schema block payload is:

```text
PV1
entryCount u32
entries SchemaCatalogEntry[entryCount]
```

Canonical entry order is:

1. Descriptors by ClassId, Schema Version.
2. Current bindings by ClassId.
3. Migration paths by ClassId, source version, target version.

The checkpoint contains all retained historical descriptors, current bindings, and retained paths, not only a delta. Each ClassId with retained descriptors has exactly one current binding, its target version is retained, and duplicate bindings/paths are corruption.

### Index payloads

```text
IndexDefinitionBody:
    indexId u64
    classId u64
    kind u8
    fieldCount u32
    fieldIds u64[fieldCount]
    tokenizer opt<text>
```

Kind tags:

```text
1 SINGLE_FIELD
2 COMPOSITE
3 FULL_TEXT
```

Rules:

- IndexId and ClassId are positive.
- `SINGLE_FIELD` and `FULL_TEXT` have exactly one Field ID.
- `COMPOSITE` preserves declared key order; exact arity/duplicate-part policy remains with Index Key Type and Comparator Contract.
- Tokenizer is required iff `FULL_TEXT` and forbidden otherwise.
- No `unique`, Schema Version, key type, adapter, enum vocabulary, comparator, or physical layout is encoded.
- Duplicate structural definitions with different IndexIds are allowed; duplicate IndexIds are corruption.

```text
INDEX_DEFINE payload:
    PV1
    IndexDefinitionBody
```

```text
INDEX_DROP payload:
    PV1
    indexId u64
```

A define/drop net no-op emits no record. Drop never lowers index high-water.

### Object payloads

```text
ObjectBody:
    oid u64
    classId u64
    schemaVersion u32
    fieldCount u32
    fields ObjectField[fieldCount]

ObjectField:
    fieldId u64
    value IRValue
```

```text
OBJECT_PUT payload:
    PV1
    ObjectBody
```

Rules:

- OID is positive and `(ClassId, SchemaVersion)` resolves to a retained descriptor.
- `fieldCount` equals the descriptor field count.
- Fields are strictly ascending and exactly match the descriptor field set.
- Values match their field SchemaTypes.
- Stored objects retain their original Schema Version and raw values; checkpointing never migrates them.

`OBJECT_DELETE` remains:

```text
PV1
oid u64
classId u64
lastSchemaVersion u32
```

### Checkpoint index/object blocks and chunking

Index block payload:

```text
PV1
indexCount u32
definitions IndexDefinitionBody[indexCount]
```

Object block payload:

```text
PV1
objectCount u32
objects ObjectBody[objectCount]
```

Canonical order:

- Index definitions by IndexId.
- Live objects by OID.

Checkpoint block flags are zero. Block types remain `1=schema`, `2=index definition`, `3=object`.

Deterministic chunking:

- Blocks of each type are emitted in type order and entries in canonical order.
- Entries are greedily packed while the complete `block_length` remains `<= 0xFFFFFFFF`.
- A single entry that cannot fit fails closed; it is never split.
- A type with zero entries emits one empty block with count zero.
- Header `schema_count` is the total descriptor count, `index_count` the total current definition count, and `object_count` the total live-object count, independent of block count.
- Equivalent states always produce identical block boundaries.

The 112-byte checkpoint header, trailer, manifest, and signed-prefix length are unchanged.

### Canonical ordering and equality

Binary canonical order uses unsigned lexicographic byte comparison:

- Object/descriptor fields: numeric FieldId.
- Descriptors: ClassId, Schema Version.
- Bindings: ClassId.
- Paths: ClassId, source version, target version.
- Index definitions: IndexId.
- Objects: OID.
- Enum names: UTF-8 bytes.
- Set elements: complete encoded value bytes.
- Map entries: complete key bytes, then complete value bytes.

Decoding rejects unsorted or duplicate canonical entries rather than repairing them.

Canonical IR equality is identical canonical bytes in the same schema context:

- Managed references compare by OID.
- BigDecimal is scale-sensitive.
- Floating signed zeros remain distinct; all NaNs canonicalize equal.
- Enum equality is exact name.
- Temporal equality includes stored local/offset/zone components.
- Set/Map equality is canonical byte equality, independent of encounter order.

Export JSON retains its existing canonical-JSON ordering. Binary and JSON order may differ and neither is a query/index comparator.

### Adapter durability, migration, and errors

Adapter identity is the pair `(AdapterId, version)`.

- `FieldDescriptor` persists the pair for custom-adapted fields.
- `OpaqueValue` persists the pair with its bytes.
- Descriptor and opaque pairs must match; mismatch is durable corruption.
- Public `FieldDescriptor.adapterVersion()` returns the positive version or `0` when no adapter is present.
- Duplicate AdapterIds remain rejected; v1 does not register two executable versions of the same ID simultaneously.
- Adapter ID or version change requires a new Schema Version and explicit Migration Path.
- Historical descriptors/values are never rewritten.
- An Upcaster transforms old IR/opaque bytes before the target adapter decodes them; the old executable adapter is not required for raw migration.
- Same-version adapter drift is `SCHEMA_VERSION_CONFLICT`.

Additive core/offline codes:

- `ADAPTER_UNAVAILABLE`: no executable adapter exists for the durable `(AdapterId, version)`.
- `ADAPTER_VERSION_MISMATCH`: the supplied AdapterId has no exact version match.

Existing codes remain distinct:

- `DUPLICATE_ADAPTER`: duplicate AdapterId registration.
- `ADAPTER_ROUNDTRIP_MISMATCH`: wrong declared/output type, hidden OID reference, or noncanonical round trip.
- `UPCASTER_MISSING`/`MIGRATION_FAILED`: required semantic migration unavailable or invalid.
- `CORRUPTION_DETECTED`: durable metadata/value mismatch or malformed codec data.

Missing executable adapters never blocks raw reconstruction, export, or State Restore.

### Export Document amendment

Before first release, Export Document version 1 is explicitly amended:

```text
Field:
fieldId, name, type, adapterId, adapterVersion, enumNames

Opaque value:
type, adapterId, adapterVersion, encoding, value
```

`adapterVersion` is a JSON integer or `null` when `adapterId` is null. All other fixed field orders and value kinds remain unchanged. Index export remains unchanged.

### Validation, limits, and compatibility

Mandatory validation includes:

- Exact PV1 and zero reserved fields.
- Known schema/value/temporal/index tags only.
- No trailing bytes.
- Positive IDs/versions and valid public-int ranges.
- Lengths/counts fit the enclosing payload/block and configured limits.
- Overflow-safe arithmetic before allocation.
- Sorted unique descriptors/fields/indexes/objects.
- Exact object field set and type matching.
- Valid nullability, enum vocabulary, adapter metadata, temporal ranges, and canonical NaN/decimal forms.
- Canonical set/map ordering with no duplicates.
- Reference/superclass targets exist in the retained catalog or same atomic transaction.
- Checkpoint counts, block order, and high-water relationships agree.

A hard nesting-depth limit of 256 applies to SchemaType/IRValue recursion. Other operational limits—frame/block size, text/blob bytes, collection counts, descriptor/path/index counts, and decimal expansion—are configured internal limits with no public default encoded in the format.

Decode and validation are all-or-nothing into temporary structures. No partially decoded descriptor, catalog, object, graph, checkpoint, export, or restore is published.

Version-1 durable payloads accept exactly `1.0`. New SchemaType/IRValue/index-kind/value tags or in-place core payload fields require a new storage major. Same-major additive evolution is limited to safely skippable optional outer records. Public Java API additions remain independently additive within 1.x.

No new SchemaType/IRValue variant, container identity, outer record type, checkpoint block type, manifest field, or persistent physical index is introduced. Index eligibility/comparator/enum ordering remains with [Index Key Type and Comparator Contract](31-index-key-type-and-comparator-contract.md).

### Required conformance coverage

- Golden binary vectors for every SchemaType, IRValue, temporal kind, integral boundary, float/double special value, decimal scale, Unicode case, UUID, blob, enum, Optional/null case, nested container, OID, and opaque value.
- Descriptor/binding/path/index/object payload round trips through mutation log, checkpoint, raw reconstruction, export, and State Restore.
- Binding-only rename, exact re-registration no-op, zero-step/multi-step paths, forward/self references, superclass chains, and canonical metadata ordering.
- Deterministic checkpoint chunk boundaries, empty blocks, oversized-entry failure, header counts, and 112-byte signed-header stability.
- Binary versus JSON set/map ordering, duplicate/unsorted rejection, and high numeric ID ordering.
- Corruption cases: unknown tags/versions, reserved bytes, trailing data, truncation/overflow, duplicate IDs, missing/extra object fields, primitive/present-Optional nulls, unknown enums, adapter mismatch, invalid temporals, noncanonical NaN/decimal, and checkpoint count/high-water mismatch.
- Adapter static contracts, missing/wrong-version adapters, duplicate IDs, hidden OID output, wrong type, round-trip mismatch, version migration, offline provisioning, and raw operations without adapters.
- Bounded-allocation fuzzing for hostile lengths/counts/nesting and no partial publication at any failure boundary.