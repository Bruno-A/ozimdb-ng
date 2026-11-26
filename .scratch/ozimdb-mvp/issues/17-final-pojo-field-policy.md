# Final POJO Field Policy

Type: grilling
Status: resolved
Blocked by:

## Question

Should the MVP permit reflective reconstruction of ordinary final POJO fields before publication, or reject persisted final POJO fields and require records, mutable fields, or explicit adapters instead?

## Answer

Accepted by Bruno on 2026-11-25.

### Decision

The MVP rejects every persisted final instance field on an ordinary POJO. It does not attempt reflective final-field reconstruction.

Java 17 mechanically permits `Field.set` on some ordinary non-static final fields after successful `setAccessible(true)`, but the documented reconstruction semantics carry JMM/JIT caveats: constant variables may remain inlined, optimized reads may be reordered, and user constructors or callbacks may observe or escape partially populated shells. Record, static-final, and hidden-class final fields are non-modifiable through `Field.set`. The validated prototype used only mutable POJO fields and provides no cross-JDK final-field evidence.

The accepted policy therefore favors a deterministic registration capability check over JDK-dependent post-constructor final writes.

### Field categories

- **Rejected:** every declared or inherited final instance field selected for persistence on an ordinary POJO, including primitive, reference, array, collection, map, `Optional`, and `volatile final` fields.
- **Supported:** record components, hydrated only through exact canonical constructors.
- **Allowed because non-persisted:** static final fields, Java `transient` final fields, `@Transient` final fields, programmatically transient final fields, and synthetic fields.
- There is no exception for a final field whose no-arg constructor default happens to equal the persisted value.

An explicit field adapter does not change this policy: it encodes or decodes the value but does not make the owning final field writable. Whole-object opaque adapters are not a general workaround because opaque values may not hide managed OIDs or graph references. Applications must use a mutable field, a record, or omit the field as transient.

### Registration and diagnostics

Schema registration inspects the exact bound fields, including inherited fields, and rejects the entire atomic registration when any persisted final POJO field is present.

The failure is `SchemaException` with `ErrorCode.FINAL_POJO_FIELD_UNSUPPORTED`. Diagnostics identify all offending fields in one pass, including:

- Declaring class and field name.
- Field ID when assigned.
- Inherited path from the registered concrete class.
- Persisted Schema Version when applicable.
- Declaring module/package and whether deep access was otherwise available.

Registration does not call `trySetAccessible` as proof of writability; read access and final-field write permission are different capabilities.

### Historical data and rebinding

Final-field rejection affects Java binding capability, not durable typed data.

- Raw reconstruction and deterministic export remain available.
- Live hydration, query materialization, and offline Java materialization fail with `FINAL_POJO_FIELD_UNSUPPORTED` and return no partial object graph.
- `OfflineErrorCode` gains `FINAL_POJO_FIELD_UNSUPPORTED`.
- State Restore remains class-independent; subsequent Java use enforces the current binding capability.
- Rebinding to a compatible mutable field restores Java hydration without rewriting historical values.
- Finality and POJO/record construction strategy are Runtime Java Binding capabilities, not durable schema identity. [Schema Hydration Metadata](26-schema-hydration-metadata.md) permits capability-only rebinds without a new Schema Version while requiring current capability and cycle revalidation.

### Cycles and constructors

A POJO with a persisted final field is not a supported shell for [Record-Only Cycle Policy](16-record-only-cycle-policy.md). Mixed or POJO cycles must use mutable persisted edges. Records remain constructor-only, and record-only cycles remain unsupported.

Rejecting final fields does not resolve constructor invariants. POJO no-arg constructors still run before mutable field population, and record canonical constructors still validate or normalize persisted component values. [Constructor Invariant Policy](18-constructor-invariant-policy.md) now requires exact constructor execution and fail-closed fidelity without a general factory SPI.

### Module opening

Qualified `opens` are required only for persisted state that actually needs deep reflective access. Public members in exported packages do not require blanket opening. Missing required opens still fail registration with `MODULE_NOT_OPEN`, and the API delegates to `ozimdb.internal.schema`.

### Evidence and scope

The [Hydration Spike](06-hydration-spike.md) deliberately used mutable POJO fields. Reflective reconstruction of persisted final POJO fields remains out of scope unless a future JVM/platform contract proves safe pre-publication writes without `Unsafe`, `--add-opens`, constant-folding hazards, or constructor escape.

Required conformance coverage includes declared/inherited finals, primitive/reference/container finals, transient/static/synthetic exclusions, records, public/private/module access, atomic registration diagnostics, historical raw access, live/offline all-or-nothing failure, rebinding, cycles, and constructor interaction.

### Follow-up ticket

- [Transient Annotation and Record Omission](27-transient-annotation-record-omission.md): resolved public `@Transient` type/targets, explicit POJO backing-field binding, fail-closed precedence, inheritance/synthetic behavior, and rejection of record-component omission.
