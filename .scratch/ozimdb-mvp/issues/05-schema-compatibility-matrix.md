# Schema Compatibility Matrix

Type: grilling
Status: resolved

## Question

What precise compatibility and migration matrix should govern class and field addition, removal, renaming, type widening, enum changes, collection changes, inheritance, and missing historical classes, and what upcaster API can compose multiple versioned transformations safely?

## Answer

### Compatibility authority and lifecycle

- A persisted class is identified by a stable **Class ID**, not by its Java name. A persisted field is identified by a stable **Field ID** within that class.
- Class IDs are positive, globally unique, never-reused 64-bit identities. Field IDs are positive, unique within their class, and never reused.
- Every class has contiguous Schema Versions starting at `1`. Each descriptor is immutable.
- Exact re-registration of an existing Class ID and Schema Version is an idempotent no-op. Any structural or identity drift under that version is rejected.
- Class renames, package moves, and field renames require explicit identity mappings. Names are never used to infer identity automatically. [Field Reference Binding](19-field-reference-binding.md) binds current accessors to these IDs and requires recompiled client code plus idempotent startup re-registration.
- Schema registration is published atomically in one write transaction. The descriptor, identity mappings, current class binding, and Migration Paths become visible together at commit.
- A descriptor records the registered direct application-superclass Class ID (`null` for direct `Object` or `java.lang.Record`) and flattened persisted fields with Field ID, logical type, adapter identity, and enum names. Managed-reference leaves retain their target Class ID recursively through containers. The Java binary name is informational metadata, not persisted identity.
- No registration operation deletes historical schemas or rewrites stored objects.

### Compatibility matrix

Legend: **C** = automatic lazy evolution; **R** = explicit identity metadata only; **M** = an Upcaster is required.

| Change | Rule |
|---|---|
| New class | **C** — allocate a new Class ID |
| Class rename or package move | **R** — rebind the same Class ID; the descriptor must otherwise match |
| Class absent from the current classpath | Java materialization fails explicitly; raw recovery and offline export remain available |
| Existing class superclass or hierarchy change | **M** |
| Add field | **C** — use Java defaults (`0`, `false`, `\u0000`, or `null`); constructor invariants may still require an Upcaster |
| Remove field | **C** — ignore for current Java reads; retain the field in history |
| Rename field | **R** — same Field ID and type |
| Reorder fields | **C** — field order has no persisted meaning |
| Persisted POJO field becomes transient, or transient POJO field becomes persisted | Treat as field removal or addition; re-persisting allocates a new Field ID |
| Record component omitted through non-selection, `transientField`, or `@Transient` | Reject with `INVALID_SCHEMA_DEFINITION`; no constructor-default omission rule |
| Reuse a Field ID for an unrelated field | Reject |
| `int` to `long` | **C** |
| Any other primitive, wrapper, or numeric type change | **M** |
| Same scalar type and adapter identity | **C** |
| Adapter identity, adapter version, or persisted semantics change | **M** |
| OID reference target Class ID changes, including nested container leaves | **M** |
| Reference target class renamed with the same Class ID | **R** — runtime rebind only |
| POJO/record strategy, finality, or constructor capability changes without persisted-shape change | Runtime capability rebind; no new Schema Version, but current hydration capability is revalidated |
| Enum constant appended | **C**; enum values are persisted by name, never ordinal |
| Enum constant renamed or removed | **M**; an unresolved historical name fails explicitly |
| Same logical `List`, `Set`, or `Map` with the same component types and adapters | **C**, including concrete collection implementation changes |
| Collection kind, element/key/value type, array component type, or array dimension change | **M** |
| Same `Optional` component type | **C**; component changes are **M** |
| Add a new subclass | **C** — allocate a new Class ID |
| Move fields between superclass and subclass | **M** |

Structural compatibility does not override the separate cycle, final-POJO-field, or constructor-invariant policies. [Record-Only Cycle Policy](16-record-only-cycle-policy.md) requires every actual cycle to contain a supported POJO shell and revalidates the final post-migration graph; [Final POJO Field Policy](17-final-pojo-field-policy.md) rejects persisted final POJO fields. [Graph Traversal and Container Semantics](25-graph-traversal-container-semantics.md) fixes traversal, identity, structural-container, and mutation-validation rules; [Schema Hydration Metadata](26-schema-hydration-metadata.md) fixes durable reference targets, superclass identity, metadata layers, and capability rebinds. [Transient Annotation and Record Omission](27-transient-annotation-record-omission.md) fixes the public marker, explicit POJO backing-field binding, omission conflicts, inheritance semantics, and strict record-component persistence. For example, an added field is structurally compatible, but hydration still fails if the current constructor rejects its default value; [Constructor Invariant Policy](18-constructor-invariant-policy.md) requires an explicit Upcaster for persisted-value repair and permits no constructor bypass or general factory SPI. Index consequences are fixed by [Index Evolution Under Field Removal or Rename](28-index-evolution-field-removal-rename.md): pure renames retain IndexId, valid retypes rebuild, and structurally invalid indexes are dropped whole. Ordered-key eligibility and persisted comparators are fixed by [Index Key Type and Comparator Contract](31-index-key-type-and-comparator-contract.md).

### Intermediate Representation

Migrations operate on a closed, class-independent typed tree:

- `IRObject` carries Class ID, Schema Version, and fields keyed by Field ID.
- Values cover `null`, booleans, integral widths, floating-point values, `BigDecimal`, `BigInteger`, `String`, named enums, `UUID`, byte blobs, one-dimensional arrays, logical `List`/`Set`/`Map`, `Optional`, the specified temporal types, and OID references.
- Concrete collection implementations and current Java domain objects are excluded.
- Custom adapters map to supported non-reference value nodes or to explicitly versioned opaque bytes tagged with an adapter ID; they cannot emit OID references or construct managed graph objects.
- Object references remain OID references; their declared target Class IDs live in recursive `SchemaType.ReferenceType` leaves, while graph traversal and identity resolution stay outside value migration.
- Each step output must exactly match its target schema. Unknown or missing fields are rejected rather than silently carried forward.

### Upcaster API and composition

The minimal migration step is:

```java
interface Upcaster {
    ClassId classId();
    int fromVersion();
    int toVersion(); // strictly greater than fromVersion
    IRObject upgrade(IRObject source);
}
```

- A step is deterministic and pure: immutable input, new output, and no database/session access, I/O, clocks, randomness, or current domain-class dependency.
- A step cannot change Class ID or OID.
- Direct steps may skip intermediate Schema Versions.
- For each target Schema Version, registration supplies exactly one explicit ordered Migration Path from every retained source version. A zero-step path denotes built-in automatic compatible evolution.
- A path strictly increases in version, and adjacent steps must meet exactly.
- The engine never searches an ambiguous graph or invents a path.
- The durable catalog stores the path contract and stable upcaster IDs. Executable upcaster code remains application-owned and must be available for every referenced step before registration commits.
- Published path identities are immutable. A defective migration is corrected by publishing a new target Schema Version and a new path that can bypass the defective step; the old path is not mutated.

### Execution, snapshots, and history

- Stored objects remain immutable in their original Schema Version.
- Java hydration lazily follows the Migration Path from the stored version to the schema version current for that Read Snapshot.
- An evolved object is persisted at the latest schema only on its next explicit write.
- The Schema Catalog, current class bindings, and Migration Paths are pinned when a Read Snapshot is created. A schema commit affects only snapshots created after that commit.
- Raw historical reconstruction and deterministic export always preserve the stored schema and typed values.
- Java materialization of a Historical State is an explicit optional view. It migrates to the current class binding and current schema target visible to that read snapshot; failure to bind or migrate does not prevent class-independent historical reconstruction or export.

### Failure contract

- Static descriptor, identity, or path errors reject the entire schema-registration transaction.
- Runtime validation occurs after every Upcaster step, before the next step or Java construction.
- Missing classes, missing Upcaster implementations, invalid step output, and Upcaster exceptions fail the affected hydration or query with a structured error containing the OID when known, Class ID, source and target versions, Upcaster ID, and cause.
- There is no fallback to raw Java objects, Java native serialization, guessed defaults, or partial query results.
- Unaffected objects and other snapshots remain usable. Raw recovery and offline export remain available.
