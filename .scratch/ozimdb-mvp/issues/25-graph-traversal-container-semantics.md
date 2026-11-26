# Graph Traversal and Container Semantics

Type: grilling
Status: resolved
Blocked by: 04, 05, 12, 16, 17, 18, 19

## Question

What exact graph traversal and identity rules govern persisted fields and accessors, arrays, List/Set/Map/Optional, map keys and values, shared containers, identity versus equals, opaque adapters, update/delete validation, and POJO-broken versus record-only container cycles, and how are those semantics represented without silently changing the version-1 value grammar?

## Answer

Accepted by Bruno on 2026-11-26.

### Traversal authority and accessors

Graph traversal follows the immutable Schema Descriptor's flattened persisted Field IDs, never an unrestricted scan of Java fields or methods.

- POJO encoding reads each persisted field through its explicitly registered getter exactly once per encoded object identity.
- Record encoding reads each persisted component through its canonical component accessor.
- Inherited persisted fields use the concrete class's flattened Field ID mapping.
- Hydration retains the accepted strategy: exact record canonical construction, or POJO no-arg construction followed by internal persisted-field writes. Persist/update never invokes setters or reruns hydration constructors.
- Static and non-persisted fields are outside traversal. The final persisted field set is determined by the descriptor after the transient/record-omission policy is applied.
- An accessor exception or return value incompatible with the resolved Schema Type fails atomically with `FIELD_ACCESS_FAILED`; there is no raw-field, method-name, or alternate-accessor fallback and no automatic retry.
- Query and index execution continue to consume bound Field IDs and never invoke accessors.
- Schema registration validates accessor shape and type capability but does not execute accessors as behavioral probes. Accessor purity and absence of external side effects remain caller obligations.

Persist/update captures an immutable Write Overlay value at the operation call. Later mutation of the supplied POJO, record, array, or container is not tracked implicitly; the caller must issue an explicit update.

### Managed identity and attachment

Registered POJOs and records are managed graph nodes with stable OIDs.

- During traversal, the engine uses Java reference identity to recognize repeated in-memory objects, then maps them to an existing or transaction-local provisional OID.
- Domain `equals`, `hashCode`, comparability, and value similarity never determine managed graph identity. Two distinct but equal instances receive distinct OIDs and may both appear in lists or arrays.
- A repeated managed object is encoded once as an `OBJECT_PUT`; later edges use `IRValue.OidReference`.
- An object already owned by the same WriteTransaction reuses its OID. A reachable object owned by another Session/WriteTransaction is not silently adopted and fails with `AMBIGUOUS_ATTACHMENT`.
- A declared managed-reference field must resolve to one registered concrete model type and retain its target `ClassId` in `SchemaType.ReferenceType`, recursively through containers. Interface, wildcard, and abstract polymorphic reference declarations are rejected at registration with `INVALID_SCHEMA_DEFINITION`; version 1 has no `ANY_REGISTERED_SUBTYPE` reference kind.
- The concrete runtime Class ID is validated for assignability and persisted in each object record. An unregistered reachable model type fails with `CLASS_NOT_REGISTERED`; it is not treated as an implicit embedded value.
- A distinct detached instance is never matched to an existing OID by fields or `equals`. Reattachment requires the exact same owned instance or an explicit OID-based update.
- Calling `persist` on an already attached root returns its existing OID without implicitly acting as update.
- Transaction-scoped identity maps preserve managed identity within reads and write overlays. They do not retain application classloaders beyond their accepted lifecycle.

### Structural containers and arrays

Arrays, `List`, `Set`, `Map`, and `Optional` are structural values, not managed identities.

| Value | Persisted semantics | Hydration |
|---|---|---|
| Primitive/object array | Length, component type, encounter order, and every element; object elements are traversed | A fresh array of the resolved component type |
| Multidimensional array | Nested one-dimensional object arrays using the existing `ArrayType` grammar | A fresh multidimensional array of the resolved component types |
| `List` | Encounter order, duplicates, and null elements | `ArrayList` |
| `Set` | Logical set membership; iteration order has no durable meaning | `LinkedHashSet` populated in canonical encoded order |
| `Map` | Both keys and values are traversed; entry order has no durable meaning | `LinkedHashMap` populated in canonical encoded order |
| `Optional` | Null Optional field and `Optional.empty()` are distinct; a present value is traversed | `Optional.empty()` or `Optional.of(decodedValue)` |

Additional rules:

- Supported declared collection field types are `java.util.List`, `java.util.Set`, and `java.util.Map` with fully resolved generic component types. Concrete declared types such as `ArrayList` or `HashMap`, raw collections, `Collection`, and other aggregate interfaces are rejected at registration with `INVALID_SCHEMA_DEFINITION`.
- Runtime values may use any conforming implementation of the declared interface. Concrete implementation identity is not persisted and may change compatibly.
- `Optional` means `java.util.Optional<T>` only; primitive Optional types and arbitrary wrapper classes are unsupported unless explicitly adapted as scalar fields.
- Null array elements, list elements, set elements, map keys, and map values are representable. Primitive array elements cannot be null.
- Shared array/container instances are encoded independently at each occurrence. Hydration therefore does not preserve container aliasing: two fields that shared one list may receive two distinct lists.
- Shared managed objects inside those containers still preserve OID identity. Container alias loss never merges or duplicates managed objects.
- `Optional.empty()` and null remove graph edges. A present `Optional` contributes one edge to its contained value.

### Set/Map equality and canonical encoding

Java container equality remains a container-boundary concern, separate from managed graph identity.

- A logical `Set` uses element `equals`/`hashCode`; a logical `Map` uses key `equals`/`hashCode`. The engine does not use those methods to resolve OIDs or attachment.
- Persist/update verifies that iteration produces a set/map that does not lose entries when represented by the reference `LinkedHashSet`/`LinkedHashMap` semantics. Broken implementations, thrown equality functions, collapsing entries, and non-canonical duplicate values fail with `UNSUPPORTED_CONTAINER_VALUE`.
- Lists and arrays preserve both distinct objects even when the objects are equal.
- Two distinct managed objects that are equal may coexist in the graph, but they cannot both be members of the same logical set or keys of the same logical map.
- Arrays and other structural values used as map keys have no durable identity. If two keys have the same canonical encoding, the map cannot represent both and fails with `UNSUPPORTED_CONTAINER_VALUE`.
- Mutable managed map keys are allowed, but applications must not mutate fields used by `hashCode`/`equals` while those keys are in use.

Canonical encoding uses the existing version-1 value codec:

- Object fields are encoded in ascending numeric Field ID order; Java declaration order has no persisted meaning.
- Array and list elements remain in encounter order.
- Set elements are sorted by unsigned lexicographic comparison of their complete canonical encoded bytes. Duplicate canonical element encodings are rejected.
- Map entries are sorted by canonical key bytes, then canonical value bytes. Duplicate canonical key encodings are rejected.
- Null, scalar, temporal, enum, opaque, container, and OID-reference values all use their normal version-1 encoding for comparison.
- Canonical ordering is an encoding rule within `IRValue.SetValue` and `IRValue.MapValue`; it introduces no new value variant or storage record. Export JSON retains its separate canonical-JSON ordering, and neither order is an index comparator.

Hydration populates `LinkedHashSet` and `LinkedHashMap` in that canonical order. If current Java equality behavior collapses a valid stored logical collection, materialization fails atomically rather than returning a silently changed value.

### Map keys, values, and nested containers

Map keys and values have equal graph status.

- Both are encoded recursively according to their resolved Schema Types.
- A managed object appearing as a key, value, list element, array element, or Optional value uses the same OID identity map as a direct field reference.
- Reference-integrity and cycle validation include edges through map keys and values.
- Containers may nest inside arrays, lists, sets, maps, and Optional values whenever the resolved Schema Type permits it.
- Generic array components and collection components must resolve to supported Schema Types; unresolved wildcards or raw component types fail registration rather than being guessed.

### Opaque adapters

Custom adapters are scalar value boundaries.

- The engine does not traverse the adapter's Java input or output object graph.
- `IRValue.OpaqueValue` is a leaf carrying adapter identity, version, and bytes.
- An adapter may return supported non-reference IR values, including structural scalar/container snapshots, but it must not return `IRValue.OidReference`, embed a managed object, or encode a hidden graph edge. Its static `schemaType()`/`enumNames()` contract must match the output; opaque values are top-level custom-adapted fields only. Violations are reported with `ADAPTER_ROUNDTRIP_MISMATCH` and adapter context.
- A field that needs managed identity, reference integrity, deletion checks, or cycle validation must use a registered reference type or a supported container of registered types; it cannot be hidden inside opaque bytes.
- Whole-object opaque adaptation is not a root-persistence or graph-construction escape hatch.
- Existing deterministic/pure adapter and canonical round-trip requirements remain unchanged.

### Persist, update, and delete validation

`persist(root)`:

1. Resolves the root's registered Class ID and Schema Version.
2. Traverses the complete reachable graph using the rules above.
3. Reuses same-transaction managed OIDs, allocates provisional OIDs for new managed objects, and rejects ambiguous attachment.
4. Validates container canonicality and every actual cycle before commit.
5. Returns the root OID only after the graph is captured in the Write Overlay.

`update(oid, replacement)`:

- Preserves the existing root OID and Class ID; it does not allocate a replacement root identity.
- Requires the replacement runtime type to match the existing registered Class ID, otherwise `TYPE_MISMATCH`.
- Applies the same reachable-graph, attachment, container, and cycle validation as persist.
- Reuses OIDs for reachable objects already managed by the same transaction and allocates OIDs only for new objects.
- Removes old outgoing references only as represented by the replacement. It never cascade-deletes formerly referenced objects.
- A replacement root already managed under another OID or by another session fails with `AMBIGUOUS_ATTACHMENT` rather than guessing intent.

`delete(oid)`:

- Is explicit and non-cascading.
- Validates references against the final Write Overlay after all updates/deletes in the transaction.
- Counts direct fields, inherited fields, array elements, list/set elements, map keys, map values, and present Optional values as references.
- Ignores outgoing references from objects that are also deleted in the same transaction.
- Allows a mutually referenced cycle to be deleted as a unit when no live object outside the deleted set still references it.
- Fails with `REFERENTIAL_INTEGRITY_VIOLATION` when any live source still references the target.
- Performs no implicit cleanup of opaque adapter data; opaque values are not graph references by contract.

Referential validation is a global scan of the final live overlay, not merely the deleted root's reachable graph. Operation order does not matter: removing a reference before or after staging deletion has the same final result.

`TYPE_MISMATCH`, `AMBIGUOUS_ATTACHMENT`, and `REFERENTIAL_INTEGRITY_VIOLATION` are deterministic operation failures. The failed operation contributes no overlay mutation, and the transaction remains usable for explicit repair or rollback.

`FIELD_ACCESS_FAILED`, `UNSUPPORTED_CONTAINER_VALUE`, and `UNSUPPORTED_GRAPH_CYCLE` are graph-capture failures. They expose no partial graph and make the WriteTransaction rollback-only under the existing transaction-poison rules.

### Cycle validation and representation

The validation graph contains managed object nodes and structural container/array/Optional nodes. Edges are persisted fields, array/list/set elements, map keys/values, and present Optional values.

- Every actual directed cycle must contain at least one supported POJO shell with no persisted final fields.
- Equivalently, removing all supported POJO nodes must leave an acyclic graph. A POJO elsewhere in a strongly connected component does not legalize an internal record-only or container-only subcycle.
- A repeated managed object on the active traversal path is encoded as an OID back-reference.
- A POJO-broken cycle through containers is supported. Structural containers may be duplicated while the cycle is cut at an already assigned managed OID; managed topology is preserved, while container alias topology is not.
- Record-only cycles through direct fields, arrays, lists, sets, maps, or present Optional values fail with `UNSUPPORTED_GRAPH_CYCLE`.
- Container-only cycles, such as a list containing itself, also fail with `UNSUPPORTED_GRAPH_CYCLE`; version 1 has no container identity with which to represent them.
- A shared container that is not on the active cycle path is not a cycle and is encoded independently at each occurrence.

Hydration first validates the complete post-migration OID graph reachable from the requested roots, then preallocates every reachable supported POJO shell before constructing records. Records are then constructed lazily against those shells, and POJO fields/container values are populated with deferred assignment where required. This ordering prevents constructors from running for a graph already known to be unsupported and supports mixed cycles such as record → POJO → container → record. Adapter fidelity and constructor-normalization checks still run after complete graph population.

Validation runs:

- At persist/update before commit.
- Before live hydration or query materialization returns any Java root/list.
- Before offline Java materialization returns a result.
- On the final post-Upcaster/lazy-evolution graph.
- Not during class-independent raw reconstruction, export, or State Restore.

Valid stored IR cannot contain a container-only cycle because containers have no reference form. A decoder that encounters such a structure treats it as corruption. Unsupported Java cycles produce no partial result; unaffected reads remain usable, and raw reconstruction/export remain available.

Diagnostics include the root, deterministic field/container path, OIDs or clearly marked provisional OIDs, Class IDs, and one deterministic unsupported cycle. Container paths use field IDs, indexes, map-key identity, and Optional state; messages are not machine-contract data.

### Version-1 representation

No version-1 grammar change is required or permitted by this resolution.

- Managed objects remain `IRObject` values keyed by OID; edges remain `IRValue.OidReference`.
- Arrays, lists, sets, maps, and Optional remain the existing structural `IRValue` variants.
- There is no container OID, alias table, concrete collection type tag, or new `IRValue` variant.
- There is no new `SchemaType`, mutation record, checkpoint block, or manifest field.
- POJO-broken container cycles are represented by ordinary OID back-references plus duplicated structural container values.
- Record-only and container-only cycles are rejected before they can be stored.
- `SchemaType.ArrayType`, `ListType`, `SetType`, `MapType`, and `OptionalType` remain the durable type grammar.

The exact binary tags and scalar payload bodies for schema values are owned by the follow-up [Schema Value Binary Codec and Adapter Metadata](30-schema-value-binary-codec-and-adapter-metadata.md) ticket; this resolution fixes their graph/container semantics and ordering constraints without inventing those bytes.

### Errors and API impact

Additive core and offline materialization codes:

- `FIELD_ACCESS_FAILED`: a registered accessor threw or produced a value incompatible with its persisted Schema Type.
- `UNSUPPORTED_CONTAINER_VALUE`: a container cannot be represented by the logical version-1 container semantics, excluding cycles.

Existing codes remain distinct:

- `UNSUPPORTED_GRAPH_CYCLE`, `FIELD_ACCESS_FAILED`, and `UNSUPPORTED_CONTAINER_VALUE` are `SchemaException` graph-capture failures.
- `AMBIGUOUS_ATTACHMENT`, `TYPE_MISMATCH`, and `REFERENTIAL_INTEGRITY_VIOLATION` are deterministic `TransactionException` operation failures and permit repair.
- `UNSUPPORTED_GRAPH_CYCLE` remains the cycle-specific code for record-only and container-only cycles.
- `CLASS_NOT_REGISTERED` for reachable unregistered model types.
- `INVALID_SCHEMA_DEFINITION` for unsupported declared container/component shapes.
- `ADAPTER_ROUNDTRIP_MISMATCH` for adapter fidelity or adapter-output contract violations.
- `CORRUPTION_DETECTED` for impossible or invalid stored structures.

No public method, lifecycle accessor, container identity API, or factory SPI is added. Public type shapes remain unchanged.

### Required conformance coverage

- Descriptor-selected traversal, inherited fields, registered getters, record components, accessor failure, no setter/constructor fallback, and overlay capture semantics.
- Same-object OID reuse, equal-but-distinct objects, shared managed references, exact-instance attachment, detached-instance non-matching, cross-session rejection, and attached-root persist idempotency.
- Rejection of interface/wildcard/polymorphic reference declarations and runtime Class ID assignability checks.
- Primitive/object/multidimensional arrays; nested arrays/containers; null elements; list order/duplicates; set/map canonical ordering; null map keys/values; Optional null versus empty.
- Shared container alias loss with preserved managed child identity.
- Concrete declared collection rejection and runtime implementation compatibility.
- Map keys and values as reference/cycle edges; structural key encoding collisions; equality collapse and thrown equality functions.
- Opaque adapter leaves, forbidden hidden/OID references, round-trip failure, and graph fields that must remain explicit.
- Update root identity/type preservation, new/existing reachable OIDs, no cascade delete, final-overlay deletion checks, and repair after deterministic type/attachment/referential failures.
- POJO-broken cycles through each container kind, record-only cycles through each container kind, container-only cycles, mixed subcycles, shared non-cyclic containers, and preallocated-shell hydration scheduling.
- Persist/update, live get/query, post-migration, and offline all-or-nothing behavior; raw reconstruction/export availability; deterministic diagnostics.