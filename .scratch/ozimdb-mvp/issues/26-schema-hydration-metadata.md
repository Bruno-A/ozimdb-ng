# Schema Hydration Metadata

Type: grilling
Status: resolved
Blocked by: 05, 12, 16, 17, 18, 25

## Question

What hydration metadata must retained Schema Descriptors preserve—OID_REFERENCE target ClassId, including references nested in structural containers, record-versus-POJO strategy, final-field status, constructor capability—and what runtime current-binding rules govern accessor-to-FieldId mappings, inherited flattened identities, explicit startup re-registration, and compatibility or migration when a Java binding changes those characteristics?

## Answer

Accepted by Bruno on 2026-11-26.

### Metadata layers

OZimDB uses three distinct metadata layers. The phrase **current binding** is not used for all three.

| Layer | Contents | Lifecycle |
|---|---|---|
| **Durable Schema Descriptor** | `ClassId`, Schema Version, direct superclass `ClassId`, informational Java binary name, flattened fields with stable `FieldId`, logical `SchemaType`, adapter identity, and enum names | Immutable historical schema fact; retained and never rewritten |
| **Durable Catalog Binding** | `ClassId`, target Schema Version, informational current Java binary name | Transactionally published catalog state; snapshot-pinned, exported, and State-Restored |
| **Runtime Java Binding** | Exact `Class`, `Module`, and classloader; accessor-to-`FieldId` mappings; record/POJO strategy; finality; exact constructor and reflective capability; executable adapters and Upcasters | Reconstructed by explicit live registration or offline hydration options; never persisted as method/property identity |

A fact needed to interpret or validate persisted IR without loading Java classes belongs in the Durable Schema Descriptor. A fact that depends on the current Java implementation belongs in the Runtime Java Binding.

### Durable Schema Descriptor

A descriptor retains:

- Stable `ClassId` and contiguous Schema Version.
- Direct superclass `ClassId`.
- Informational Java binary name; names are never identity.
- Flattened persisted fields in numeric `FieldId` order.
- For each field: stable `FieldId`, informational name, recursive logical `SchemaType`, adapter identity/version, and enum names.

Every registered class whose direct superclass is an application class must have that direct superclass registered and its `ClassId` retained. `superclassClassId = null` means no persisted application superclass: direct `java.lang.Object` for ordinary classes or direct `java.lang.Record` for records. Multi-class registration may publish a complete application-superclass chain atomically. Interfaces and JDK framework bases do not create durable schema identity because they contribute no persisted application instance fields.

Each concrete class keeps its own flattened `FieldId` identities for inherited fields. Overrides, hidden fields, moved fields, and hierarchy changes require explicit mappings and follow the existing migration rules.

### Declared reference targets

Version 1 schema types gain:

```java
record ReferenceType(ClassId targetClassId) {}
```

`SchemaType.ReferenceType` is used at every managed-reference leaf, including leaves nested in arrays, multidimensional arrays, `List`, `Set`, `Map` keys and values, and `Optional`.

`SchemaType.SimpleType.OID_REFERENCE` is retained only as a deprecated source/binary-compatibility token. New durable descriptors never emit it, and catalog readers reject it in durable version-1 schema data. `IRValue.OidReference` and the persisted value grammar remain unchanged; the target comes from the descriptor rather than being duplicated in every value.

Registration rules:

- A reference leaf must name one positive, retained `ClassId`.
- The target may be the containing class itself.
- The target must already exist in the retained catalog or be included in the same atomic registration.
- The current Java declaration must resolve to one concrete registered class bound to that exact target `ClassId`.
- Interface, wildcard, abstract, and polymorphic reference declarations remain unsupported.
- Actual object records retain their concrete runtime `ClassId`; hydration validates assignability to the declared target.

Reference-target identity follows the schema compatibility matrix:

- Same target `ClassId` with a class/package rename: runtime rebind only.
- Different target `ClassId`: structural type change requiring a new Schema Version and explicit Upcaster.
- Same-version target drift: `SCHEMA_VERSION_CONFLICT`.
- Current accessor type that does not match the retained target: `INCOMPATIBLE_FIELD_TYPE`.

An Upcaster may rewrite OID-reference values, but final post-migration validation still checks that referenced objects exist and have compatible concrete `ClassId` values.

### Durable Catalog Binding

The Durable Catalog Binding associates a retained `ClassId` with:

- The target Schema Version current for that catalog generation.
- The informational Java binary name of the current bound class.

It is published atomically with schema registration and Migration Paths. A pure class/package rename updates this binding without creating a Schema Version or rewriting historical descriptors. Historical descriptors keep their original informational names.

The Durable Catalog Binding does **not** contain accessor method names, signatures, fields, modules, classloaders, construction strategy, finality, constructor behavior, or executable extension instances.

Snapshots pin the Durable Catalog Binding generation they observe. Later registration affects only snapshots created after the catalog commit.

### Runtime Java Binding

The Runtime Java Binding contains:

- Exact `Class`, `Module`, and classloader identity.
- Explicit accessor-to-flattened-`FieldId` mappings, including inherited fields and renames.
- Current record-versus-POJO construction strategy.
- Current persisted-field finality and exact constructor shape/accessibility.
- Required module-opening and reflective capabilities.
- Executable adapter and Upcaster instances supplied by the application.

It is reconstructed explicitly on every live open or offline materialization. OZimDB never infers it from binary names, ambient `Class.forName`, thread-context loading, getter naming conventions, or previous process memory.

There is one active Runtime Java Binding per `ClassId` per catalog generation. Exact duplicate registration is idempotent. Replacement with another `Class`, module, or classloader is explicit and atomic. Conflicting simultaneous bindings fail rather than choosing by name or declaration order. Existing snapshots retain their pinned binding generation, and caches remain scoped by database/catalog identity, generation, exact `Class`/`Module`, owner type, and normalized accessor identity.

### Construction strategy, finality, and constructor capability

Record/POJO strategy, final-field status, and constructor capability are Runtime Java Binding facts, not durable schema identity.

- Records use exact canonical constructors; POJOs use accessible no-arg construction followed by mutable persisted-field writes.
- Static shape/accessibility is validated without executing constructors or adapters.
- Constructor rejection and observable normalization remain hydration-time failures under Constructor Invariant Policy.
- A current POJO binding with a persisted final field fails live registration with `FINAL_POJO_FIELD_UNSUPPORTED`; offline binding may be assembled, but materialization fails with the same code and returns no partial graph.
- A final-to-mutable rebind restores capability without rewriting history.
- POJO-to-record or record-to-POJO rebinding with the same stable field/type structure does not itself create a Schema Version. All current capability checks are rerun, including cycle validation; a former POJO shell may no longer make a stored cycle supported.
- Missing or inaccessible exact constructor shape fails binding validation with `INVALID_SCHEMA_DEFINITION`; behavioral rejection remains `CONSTRUCTOR_REJECTED`, and observable record normalization remains `CONSTRUCTOR_NORMALIZATION_UNSUPPORTED`.

Final-field inspection occurs after transient/annotation/record-omission resolution. A non-persisted final field is allowed; making it persisted is a field addition plus the ordinary final-POJO-field capability check.

### Live registration and re-registration

Applications explicitly register current Java bindings on every open.

1. Resolve every declared accessor against the exact registered class hierarchy.
2. Build the concrete-owner flattened `FieldId` mapping.
3. Validate durable structure, reference targets, hierarchy, adapter identity, enum vocabulary, and Runtime Java Binding capability.
4. Publish descriptor changes, Durable Catalog Binding changes, runtime mappings, and Migration Paths atomically.
5. Make the new runtime binding generation visible only to snapshots created after commit.

Exact re-registration is an idempotent no-op after reconstructing runtime mappings. Structural or identity drift under the same Schema Version is rejected. Pure class/package/field renames require explicit stable-ID mappings and recompiled client code; they update runtime mappings and, for class renames, the Durable Catalog Binding's informational binary name.

A retained class that is absent from the current classpath remains available to raw reconstruction and export. Java hydration fails with `CLASS_UNAVAILABLE`. A live Java class that has not been explicitly registered fails with `CLASS_NOT_REGISTERED`.

### Offline SchemaBindings

`SchemaBindings` is runtime-only offline hydration input. Its builder is extended additively:

```java
public final class SchemaBindings {
    public static Builder builder();

    public static final class Builder {
        public Builder bind(Class<?> type, ClassId classId, int targetVersion);
        public Builder field(FieldId fieldId, FieldAccessor<?, ?> accessor);
        public SchemaBindings build();
    }
}
```

`field(...)` applies to the most recent `bind(...)` call. Every persisted field in the selected target descriptor must be mapped exactly once; missing, extra, conflicting, or ambiguous mappings fail all-or-nothing materialization. The same normalized accessor and inheritance rules used by live registration apply offline.

Additional rules:

- `targetVersion` must equal the Durable Catalog Binding version visible at the selected Historical State. Arbitrary older retained-version materialization is not part of the MVP contract.
- Every reachable class requires an explicit binding; no ambient loading or binary-name inference is performed.
- `HydrationOptions.classLoader` may load application dependencies, but it does not replace explicit class-to-`ClassId` bindings.
- Adapter instances are supplied through `HydrationOptions.adapters` and matched by durable adapter identity; exact adapter-version alignment remains with Schema Value Binary Codec and Adapter Metadata.
- Offline binding never mutates the source catalog or durable state.
- A class-independent `HistoricalState` catalog has no Runtime Java Binding, so `SchemaCatalog.classId(Class<?>)` on that raw catalog throws `CLASS_NOT_REGISTERED`. Offline materialization uses the explicit `SchemaBindings` instead.

### Compatibility and migration boundary

Structural/identity changes follow Schema Compatibility Matrix and include field set, logical type, reference target, superclass identity, adapter identity/semantics, and enum vocabulary. These may require a new Schema Version and Upcaster.

Capability-only changes include accessor remapping with stable IDs, class/package rename, POJO/record strategy, finality, constructor accessibility, module opening, and classloader replacement. They do not create Schema Versions by themselves. They are validated against the current Runtime Java Binding and may disable Java materialization without changing raw history.

If a capability rebind changes which members are persisted, it is structural evolution rather than a capability-only change. [Transient Annotation and Record Omission](27-transient-annotation-record-omission.md) now defines the exact omission algorithm, explicit POJO backing-field binding, conflict behavior, offline validation, and rejection of record-component omission.

### Errors and diagnostics

Existing core codes are used precisely:

- `INVALID_SCHEMA_DEFINITION`: incomplete/conflicting field mappings, invalid constructor shape, unsupported superclass/reference declaration, or invalid binding construction.
- `SCHEMA_VERSION_CONFLICT`: durable same-version drift, including reference-target or superclass identity drift.
- `INCOMPATIBLE_FIELD_TYPE`: current accessor/declaration does not match retained `SchemaType` or reference target.
- `AMBIGUOUS_FIELD_BINDING`: multiple valid current accessor mappings.
- `CLASS_NOT_REGISTERED`: no live registration or no Durable Catalog Binding for the requested class identity.
- `CLASS_UNAVAILABLE`: retained class is absent from the current classpath/binding input.
- `MIGRATION_REQUIRED`, `UPCASTER_MISSING`, or `MIGRATION_FAILED` for migration-path failures.
- `MODULE_NOT_OPEN` for missing named-module access.
- `FINAL_POJO_FIELD_UNSUPPORTED`, `CONSTRUCTOR_REJECTED`, `CONSTRUCTOR_NORMALIZATION_UNSUPPORTED`, and `UNSUPPORTED_GRAPH_CYCLE` for current hydration capability failures.

`OfflineErrorCode` mirrors the binding/migration/module cases additively: `CLASS_NOT_REGISTERED`, `INVALID_SCHEMA_DEFINITION`, `SCHEMA_VERSION_CONFLICT`, `MIGRATION_REQUIRED`, `UPCASTER_MISSING`, `MODULE_NOT_OPEN`, `AMBIGUOUS_FIELD_BINDING`, and `INCOMPATIBLE_FIELD_TYPE`. Existing hydration-specific offline codes remain unchanged.

Diagnostics include operation/phase, `ClassId`, `FieldId`, source/target Schema Versions, expected/actual `SchemaType`, declared and actual reference-target `ClassId`, exact bound Java type/module/classloader identity, inherited path, accessor identity, construction strategy, and cause. Offline exception context gains corresponding nullable field/type/reference-target/binding fields.

### Version-1 impact

This resolution explicitly amends the pre-implementation version-1 **schema-type** grammar:

- `SchemaType.ReferenceType(ClassId)` is added to the closed public type hierarchy.
- Export schema types emit `{"kind":"REFERENCE","targetClassId":"..."}` at reference leaves.
- The targetless `SimpleType.OID_REFERENCE` token is not emitted in durable descriptors or Export Documents.
- `IRValue.OidReference`, value tags, object records, checkpoint envelopes, manifests, and container semantics are unchanged.

No new outer mutation record, checkpoint block, manifest field, or container identity is introduced. Exact binary descriptor and Durable Catalog Binding payloads remain owned by [Schema Value Binary Codec and Adapter Metadata](30-schema-value-binary-codec-and-adapter-metadata.md).

### Required conformance coverage

- Descriptor/checkpoint/export/State-Restore round trips for `ReferenceType` at every nested container position.
- Target registration, self-reference, same-batch targets, missing targets, runtime subtype assignability, target rename, target drift, and explicit target migration.
- Durable Schema Descriptor versus Durable Catalog Binding versus Runtime Java Binding separation.
- Exact startup re-registration, atomic multi-class registration, pure class/package/field rename, historical-name retention, and snapshot-pinned binding generations.
- Registered application-superclass chains, null for direct Object/Record, abstract superclass registration, flattened inherited FieldIds, overrides, moved fields, and hierarchy migration.
- POJO/record rebind, mutable/final rebind, constructor shape/accessibility drift, behavioral constructor rejection/normalization, and strategy-dependent cycle revalidation.
- Offline `SchemaBindings` complete/incomplete mappings, target-version pinning, explicit reachable classes, classloader isolation, missing classes/adapters/Upcasters/opens, and all-or-nothing materialization.
- Multiple classloaders with the same binary name, explicit binding replacement, conflicting binding rejection, cache isolation, and lifecycle release.
- Raw reconstruction/export/State Restore remaining class-independent when Java binding or hydration capability is unavailable.