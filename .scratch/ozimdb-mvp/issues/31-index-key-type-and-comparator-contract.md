# Index Key Type and Comparator Contract

Type: grilling
Status: resolved
Blocked by: 05, 08, 20, 25, 28, 30

## Question

Which exact SchemaTypes are eligible for single-field and composite ordered indexes, and what persisted equality/order semantics govern primitives, wrappers, strings, decimals, UUIDs, temporal values, enums, floating-point special values, opaque/adapted values, references, arrays, collections, and Optional; how are enum append/rename/removal/reorder handled; and what composite arity, duplicate FieldId, and key-part rules apply without changing the accepted index descriptor or value grammar?

## Answer

Accepted by Bruno on 2026-11-26.

### Ordered-index eligibility

Single-field and composite ordered indexes accept only the following persisted SchemaTypes:

- `BOOLEAN`.
- `BYTE`, `SHORT`, `INT`, `LONG`.
- `FLOAT`, `DOUBLE`.
- `CHAR`.
- Boxed equivalents of all primitive types.
- `STRING`.
- `BIG_DECIMAL`.
- `BIG_INTEGER`.
- `UUID`.
- `BYTE_ARRAY`.
- `ENUM`.
- `INSTANT`.
- `DURATION`.
- `LOCAL_DATE`.
- `LOCAL_DATE_TIME`.
- `LOCAL_TIME`.
- `OFFSET_DATE_TIME`.
- `OFFSET_TIME`.
- `ZONE_OFFSET`.

The following are not ordered-index key types:

- `PERIOD`.
- `ZONED_DATE_TIME`.
- `ZONE_ID`.
- `OPAQUE`.
- `ReferenceType`.
- Arrays, `List`, `Set`, `Map`, and `Optional`.

Full-text indexes remain restricted to persisted `STRING`. A custom adapter declaring `SchemaType.STRING` is eligible when the public accessor is `String`; tokenization consumes persisted `StringValue`. `OPAQUE` and container adapters remain ineligible.

### Fixed comparator table

Comparators are fixed by persisted SchemaType. There is no custom comparator SPI and Java `Comparable` is not used as the durability contract.

| SchemaType | Persisted order/equality |
|---|---|
| BOOLEAN/boxed | `false < true` |
| BYTE/SHORT/INT/LONG and boxed | Signed numeric order |
| FLOAT/boxed | `Float.compare` total order |
| DOUBLE/boxed | `Double.compare` total order |
| CHAR/boxed | Unicode scalar numeric order |
| STRING | Unicode code-point lexicographic order, equivalent to unsigned UTF-8 byte order for valid scalar strings; exact equality |
| BIG_DECIMAL | Numeric `compareTo` order; equality is numeric and scale-insensitive (`1.0 == 1.00`) |
| BIG_INTEGER | Numeric signed order |
| UUID | Unsigned 128-bit lexicographic order of the 16 network-order bytes; not Java's signed `UUID.compareTo` |
| BYTE_ARRAY | Unsigned byte lexicographic order; shorter prefix sorts first; exact byte equality |
| ENUM | UTF-8 byte lexicographic order of persisted enum names; exact name equality |
| INSTANT | Epoch second, then nanosecond |
| DURATION | Seconds, then nanosecond |
| LOCAL_DATE | Year, month, day |
| LOCAL_DATE_TIME | Local date, then local time |
| LOCAL_TIME | Hour, minute, second, nanosecond |
| OFFSET_DATE_TIME | Instant order derived from local date-time and offset |
| OFFSET_TIME | Local time first, then offset seconds |
| ZONE_OFFSET | Total offset seconds |

Floating total order is:

```text
-NEGATIVE_INFINITY < finite negatives < -0.0 < +0.0 < finite positives
    < POSITIVE_INFINITY < NaN
```

All NaNs compare equal. Signed zeros remain distinct. NaN operands are valid for equality/range construction and follow this total order; for example, `gt(NaN)` is empty and `lt(NaN)` includes every non-null value.

Codec canonical bytes remain scale-sensitive for BigDecimal and preserve signed zero, but query/index equality follows this comparator table. The codec's canonical byte order is never reused as query order.

### Equality-only persisted semantics

Equality predicates may target any persisted SchemaType after normal type validation. Types without an ordered comparator use these persisted equality rules:

- `ReferenceType`: OID equality; concrete target compatibility remains graph validation.
- Array/List: exact recursive canonical-IR equality, order significant.
- Set: exact canonical structural set equality, independent of iteration order.
- Map: exact canonical structural map equality, independent of iteration order.
- Optional: null, empty, and present are distinct; present values use exact recursive canonical-IR equality.
- Opaque: exact `(AdapterId, version)` plus byte equality.
- Period: exact years/months/days components.
- ZonedDateTime: exact stored local date-time, offset, and zone ID tuple.
- ZoneId: exact zone ID text.
- Ordered-eligible types: comparator equality above.

`ne(value)` is the non-null negation of persisted equality; null fields remain `UNKNOWN`. No ordered index is created for equality-only types.

Reference equality operands, including references nested inside container operands, must resolve to one exact OID attached to the query transaction/session. Detached, foreign-session, or ambiguous instances fail with `AMBIGUOUS_ATTACHMENT`; domain `equals`, field comparison, and implicit adoption are never used. Adapter-backed operands require the exact executable adapter and representable declared IR type.

### Range and sort validation

- Range and sort operations require an ordered-eligible SchemaType.
- Ineligible range/sort construction fails immediately with `QueryException` / `INCOMPATIBLE_FIELD_TYPE`.
- Equality remains ergonomic and scan-capable for ineligible types.
- Query sorting uses the same comparator as indexes, with existing null placement: nulls first ascending and last descending.
- Descending reverses the non-null comparator; null placement remains explicit.
- Implicit `Oid ASC` remains the final tie-breaker.

### Composite and single-field rules

- `SINGLE_FIELD` has exactly one FieldId.
- `FULL_TEXT` has exactly one String FieldId plus its TokenizerId.
- `COMPOSITE` has 2 through 32 FieldIds.
- FieldIds within a composite are distinct.
- Every composite part is independently ordered-eligible.
- Declared key order is semantic and never reordered.
- A composite index is usable only for a contiguous leading equality prefix plus an optional range on the immediately following field, as already fixed by Query Planner Contract.
- Duplicate logical indexes with different IndexIds remain allowed.
- No unique constraint or custom comparator option is added.

Invalid arity, duplicate parts, ineligible parts, or non-String full-text fields fail index definition with `SchemaException` / `INVALID_INDEX_DEFINITION`; no IndexId or derived state is published.

### Null and physical key model

The logical model remains:

```text
KeyPart ::= PRESENT(persistedValue) | NULL
OrderedKey ::= [KeyPart, ...]
KeyEntry ::= (IndexId, ClassId, Oid, OrderedKey)
```

Rules:

- Null is distinct from row absence and uses no sentinel scalar.
- Every live row contributes one entry to each applicable ordered index.
- Ordinary comparison operands remain non-null; `isNull`/`isNotNull` are total.
- Positive equality/range probes omit null keys safely.
- Explicit null-prefix tests may use a null-aware composite probe; non-leading null tests follow existing planner fallback rules.
- Physical key encoding is internal and must implement the fixed comparator exactly.
- Private physical order is `NULL < PRESENT(value)` for every part, independent of query sort direction.
- Physical keys may normalize values for comparison, such as BigDecimal scale, but durable values and codec bytes remain unchanged.
- The complete semantic composite tuple is compared before any canonical-byte or OID tie-break; scale or encoding differences cannot preempt a later key part.
- Semantically equal non-unique keys may have multiple entries distinguished by OID.
- Codec canonical byte order is not a comparator and must not be used as a shortcut for query/index ordering.

### Enum evolution

Enum order is by persisted UTF-8 name, never ordinal or Java declaration order.

- Append: compatible; existing names keep their order. IndexId is retained and the index is fully rebuilt under Index Evolution Under Field Removal or Rename.
- Rename/removal: requires a new Schema Version and explicit Upcaster. IndexId is retained only if the target remains eligible; rebuild uses post-Upcaster names.
- Declaration reorder with unchanged names: no durable or index effect.
- Unresolved historical names fail migration before index publication; no partial index is exposed.

### Adapter and opaque values

- A custom adapter is indexable only when its static declared persisted SchemaType is ordered-eligible.
- The comparator applies to persisted IR values, not to the adapter's Java object or Java `Comparable` implementation.
- `OPAQUE` is not indexable and gains no comparator SPI.
- Adapter ID/version changes follow schema migration and ticket 28's rebuild/drop rules.
- An adapter returning references, containers, Optional, or opaque values cannot bypass eligibility through its Java type.

### Schema evolution and rebuild

Ticket 28 remains authoritative for index identity and rebuild/drop behavior:

- Pure class/field rename with stable IDs retains IndexId and comparator.
- Retype that remains ordered-eligible retains IndexId and triggers full target-state rebuild.
- Retype to an ineligible type automatically drops the whole affected index.
- Any invalid composite part drops the whole composite.
- Enum/adapter/migration changes rebuild only from final post-Upcaster values.
- Unavailable executable semantics leave the definition internally pending/unusable; scan fallback never bypasses missing migration semantics.
- Old snapshots retain their pinned comparator generation and derived index state.

### API, storage, and export impact

No public signature, `IndexDescriptor` property, `SchemaType`, `IRValue`, storage payload, Export Document field, or error-enum shape changes.

The comparator is derived from the snapshot's retained SchemaType and this fixed contract; it is not persisted as a comparator ID. Physical index layout remains unconstrained and non-durable. The comparator table is immutable for storage major version 1; a future policy change requires a new storage major or an explicit durable comparator identity/migration, never a silent Schema Version reinterpretation.

Existing errors remain distinct:

- `SchemaException` / `INVALID_INDEX_DEFINITION`: ineligible key type, invalid composite arity, duplicate FieldId, or invalid full-text field.
- `QueryException` / `INCOMPATIBLE_FIELD_TYPE`: range/sort requested on a non-ordered type.
- `AMBIGUOUS_ATTACHMENT`: reference operand cannot resolve to one exact attached OID.
- `FIELD_NOT_PERSISTED`: omitted/removed/transient accessor.
- Existing migration/corruption codes remain authoritative.

### Required conformance coverage

- Table-driven equality/range/sort vectors for every eligible type and boxed equivalent.
- Integral boundaries, Boolean order, Unicode supplementary/BMP strings, CHAR scalar boundaries, UUID high-bit unsigned order, and byte-array prefix order.
- Float/double infinities, subnormals, signed zero, all NaN forms, NaN equality/range boundaries, and descending order.
- BigDecimal scale variants (`1.0`, `1.00`, `1E+3`) proving numeric query equality versus scale-preserving codec identity.
- Enum append/rename/removal/declaration reorder, UTF-8 name ordering, and unresolved historical names.
- Every temporal eligible type, offset/instant boundaries, DST-independent OffsetDateTime behavior, and excluded Period/ZonedDateTime/ZoneId equality-only behavior.
- Reference/array/List/Set/Map/Optional/Opaque equality-only scans and rejected range/sort/index definition.
- Adapter-declared eligible types versus OPAQUE rejection; no Java `Comparable` shortcut.
- Composite arity 1/2/32/33, duplicate FieldIds, mixed eligible/ineligible parts, key order, null parts, and leading-prefix probes.
- Indexed/residual/scan equivalence for every comparator and null case, including NaN and signed zero.
- Schema retype eligibility transitions, enum/adapter migration rebuilds, whole-index drops, pending state, and old snapshot comparator retention.
- Proof that physical key encoding and codec canonical bytes do not alter query ordering or durable values.