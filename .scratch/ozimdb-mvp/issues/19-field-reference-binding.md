# Field Reference Binding

Type: grilling
Status: resolved
Blocked by: 05, 07

## Question

Following [Query API Spike](07-query-api-spike.md) and [Schema Compatibility Matrix](05-schema-compatibility-matrix.md), how should an inline query Field Reference bind to registered Class IDs and Field IDs so it remains correct across class, package, and field renames, inheritance, overloaded or derived accessors, and schema evolution, and at what point should ambiguous or missing bindings fail?

## Answer

Accepted by Bruno on 2026-11-25.

### Identity model

`FieldAccessor<T,V>` is a typed source token. Its serialized-lambda method identity is used only to discover the current Java member. Durable query/index semantics bind exclusively to registered `ClassId` and `FieldId`; method names and property names are never persisted as identity.

The normalized accessor token includes:

- Exact resolved implementation `Class` and hierarchy.
- Implementation method name and erased JVM signature.
- Invocation kind.
- Instantiated method type, including return type.
- Captured-argument count.
- Record-component or POJO-getter role where applicable.

Two accessors for the same normalized invocation identity compare equal. Lambda object identity, capturing class, generated lambda class, binary name alone, and method name alone are not binding identities.

### Supported accessor forms

Supported:

- Unbound direct instance method references using `invokeVirtual`, `invokeInterface`, or `invokeSpecial`.
- Record component accessors such as `Person::name`.
- Explicitly registered POJO getters such as `Person::getName` and `Person::isActive`.
- Inherited getters when registration explicitly maps them into the concrete owner's flattened descriptor.
- Generic/covariant getters when the normalized generic identity resolves uniquely.

Unsupported:

- Arbitrary lambdas such as `p -> p.getName()`.
- Static method references.
- Constructor references.
- Nonzero captured arguments or bound receivers.
- Synthetic lambda implementation methods.
- Unregistered derived/computed getters.
- Ambiguous bridge/non-bridge or erased/generic identities.

A Java 17 probe confirmed that ordinary lambdas serialize to synthetic `lambda$...` methods while direct method references target the actual member; static references are distinguishable by invocation kind. Runtime validation therefore fails closed without bytecode body analysis.

An explicitly registered POJO getter is accepted as the caller-declared accessor for that persisted field. Persistence registration must also pair it with the exact backing `java.lang.reflect.Field` under [Transient Annotation and Record Omission](27-transient-annotation-record-omission.md); accessor identity alone never implies a backing field. OZimDB does not prove getter purity from bytecode. A record method whose name/signature matches a component is treated as that component accessor; observable derived behavior is caught later by constructor/fidelity validation. Differently named derived record accessors remain unregistered and fail `FIELD_NOT_PERSISTED`.

### Binding phases

1. **`FieldRef.field(...)`** validates null and structural accessor shape. Obvious unsupported forms fail immediately with `UNSUPPORTED_FIELD_ACCESSOR`. The result remains an immutable unbound handle.
2. **Schema registration** resolves each declared accessor against the exact registered `Class<T>` hierarchy and records its runtime current-binding mapping to a flattened persisted field. Conflicting mappings reject the atomic registration.
3. **`ReadTransaction.query(Class<T>)`** captures the pinned SchemaCatalog and root `ClassId`.
4. **`where`, `orderBy`, and attachment of full-text predicates through `where`** bind field references immediately against that snapshot. Missing or ambiguous bindings fail before `list()`.
5. **`IndexRegistry.define(...)`** performs equivalent binding inside the defining write transaction.
6. **Execution** consumes only bound IDs and never invokes the accessor or falls back to a textual name.

`FieldRef` is reusable across queries, roots, loaders, and schema snapshots. Each operation rebinds it; no permanent first-use `ClassId`/`FieldId` is cached on the handle.

### Renames and schema evolution

- Class/package/field renames preserve meaning only through explicit stable-ID mappings plus recompiled client code using the current accessor.
- A pure rename updates current binding metadata atomically. It does not create a new Schema Version or rewrite historical descriptors.
- Old compiled code fails clearly: `CLASS_UNAVAILABLE` when the class is absent, `FIELD_NOT_PERSISTED` when the accessor no longer maps.
- Stable IDs preserve persisted data; they do not automatically preserve Java binary compatibility.
- Existing queries retain their bound IDs and target schema version after later schema commits.
- Applications explicitly re-register current Java schema bindings on every open. Exact re-registration is idempotent and reconstructs runtime accessor mappings without persisting method names.

### Inheritance and generics

Each registered concrete class has its own flattened `(ClassId, FieldId)` identities for inherited persisted fields. Binding targets the query/index owner class, not a superclass's `FieldId`.

Overrides and inherited accessors require explicit registration into the concrete descriptor. Hidden/shadowed fields, multiple candidates, generic bridges, and erased/instantiated mismatches fail rather than choosing by declaration order or name.

### Classloaders, modules, and caches

`SerializedLambda` stores binary names, not `Class`, loader, or module identity. Resolution uses the exact registered `Class` hierarchy and never ambient `Class.forName` or thread-context loading.

Binding caches are scoped by database/catalog identity, snapshot/schema generation, exact `Class`/`Module`, owner type, and normalized accessor identity. `FieldId` is never a global key. No static cache retains application classloaders or allows one database/module layer to poison another.

For named modules, the query callsite package containing inline accessor code must be qualified-open to `ozimdb.api`. Missing or wrong-target opens fail with `MODULE_NOT_OPEN`. [Named-Module Accessor Extraction](29-named-module-accessor-extraction.md) fixes safe API-owned capture, the raw-token/engine/schema delegation boundary, and diagnostics.

### Errors and diagnostics

The core taxonomy adds:

- `UNSUPPORTED_FIELD_ACCESSOR`.
- `AMBIGUOUS_FIELD_BINDING`.

Existing codes remain distinct:

- `CLASS_NOT_REGISTERED` for an unregistered root.
- `FIELD_NOT_PERSISTED` for missing, derived, transient, static, or removed fields.
- `INCOMPATIBLE_FIELD_TYPE` for operation/type mismatch.
- `INVALID_SCHEMA_DEFINITION` for conflicting registration mappings.
- `MODULE_NOT_OPEN` for missing named-module access.

Diagnostics include operation/phase, requested and owner types, exact accessor implementation class/method/signature/kind, capture count, candidate `ClassId`/`FieldId` values, inherited path, schema version/snapshot, expected/actual `SchemaType`, and cause. Captured values are never used as identity or exposed as binding evidence.

### Metadata and follow-ups

Accessor-to-FieldId mappings are Runtime Java Binding metadata. [Schema Hydration Metadata](26-schema-hydration-metadata.md) separates them from the Durable Catalog Binding and requires equivalent explicit mappings for offline hydration; durable descriptors store only stable IDs, recursive reference targets, types, adapters, and other class-independent schema facts.

[Index Evolution Under Field Removal or Rename](28-index-evolution-field-removal-rename.md) fixes durable index behavior when bound fields disappear or change: pure renames retain IndexId, valid retypes rebuild, and structurally invalid indexes are dropped whole without name rebinding.

The [Query API Spike](07-query-api-spike.md) remains display-only evidence: it extracted a method name for descriptions and explicitly did not bind schema identity. This resolution supersedes that prototype shortcut for production.
