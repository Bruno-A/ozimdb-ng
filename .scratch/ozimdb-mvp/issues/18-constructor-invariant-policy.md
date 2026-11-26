# Constructor Invariant Policy

Type: grilling
Status: resolved
Blocked by:

## Question

How should hydration and historical reconstruction behave when a current record compact constructor or POJO constructor validates, normalizes, or rejects persisted values, and what explicit factory or adapter escape hatch is allowed without unsafe allocation?

## Answer

Accepted by Bruno on 2026-11-25.

### Constructor execution

Hydration always executes:

- The exact canonical constructor for records.
- The concrete POJO's accessible no-arg constructor, followed by persisted mutable-field writes.

OZimDB does not use `Unsafe`, bypass constructors, select alternate/all-args constructors, invoke static factories, or mutate record components. Schema registration inspects constructor shape and accessibility but never executes constructors or adapters as a behavioral probe.

### Records: rejection and normalization

Constructor policy applies to the final post-Upcaster values at the target Schema Version.

- A constructor exception or validation rejection fails with `SchemaException` / `CONSTRUCTOR_REJECTED`.
- A canonical or compact constructor that changes persisted component values fails with `SchemaException` / `CONSTRUCTOR_NORMALIZATION_UNSUPPORTED`.
- An explicit pure Upcaster is the supported way to transform historical values before current construction.
- Constructor normalization never silently rewrites raw history. A later explicit write may persist evolved/current values.

Normalization is detected only after the complete reachable graph has been populated and finalized. The engine performs cycle-aware canonical re-encoding of the materialized graph and compares it to the expected post-Upcaster IR. Managed references compare by OID, not domain `equals`; scalar and container values use type-aware canonical IR comparison.

This detects observable changes to persisted values and managed reference topology, including constructor mutations of child POJOs. It does not prove constructor purity or detect external side effects, and those side effects are not rolled back.

### Adapter fidelity

Custom `TypeAdapter` implementations used during hydration must round-trip their encoded IR canonically:

```text
encode(decode(inputIR)) == inputIR
```

The adapter baseline is established before attributing a mismatch to construction. A mismatch fails with `SchemaException` / `ADAPTER_ROUNDTRIP_MISMATCH`, not `CONSTRUCTOR_NORMALIZATION_UNSUPPORTED`.

Adapters remain deterministic and pure. They may canonicalize a component value before a parent or record constructor sees it, but they do not construct managed graph objects or hide OIDs/references. Custom adapters statically declare their persisted SchemaType and shared enum vocabulary through default `schemaType()`/`enumNames()` methods; registration never executes them to discover that contract. Adapter ID/version changes require schema migration, and raw Upcasters transform old IR before the target adapter decodes it.

### POJOs

For POJOs, OZimDB guarantees only that:

- The selected no-arg constructor runs once per materialized identity before field population.
- The shell is registered under its OID before references are populated.
- Every selected mutable persisted field receives its decoded value, or hydration fails.
- No partially materialized root/list/map is returned on failure.

OZimDB does not guarantee arbitrary derived or transient state, setter behavior, post-population invariants, or a second construction/validation pass. Direct field writes bypass setters and domain restoration hooks. Models requiring full-construction semantics must use records or a future explicit construction SPI.

Supported constructors must not mutate graph arguments, publish `this`, perform I/O, or produce global/external side effects. These are caller obligations because OZimDB cannot generally enforce them. Constructor escape is not retracted by a later failure.

### Failure isolation

- Live `get`, query `list()`, and offline `materialize` return no partial root/list/map on constructor, normalization, or adapter-fidelity failure.
- The ReadTransaction remains usable for unaffected objects.
- Constructors are never automatically retried.
- `OfflineErrorCode` gains `CONSTRUCTOR_REJECTED`, `CONSTRUCTOR_NORMALIZATION_UNSUPPORTED`, and `ADAPTER_ROUNDTRIP_MISMATCH`.
- Raw reconstruction and deterministic export remain available.
- State Restore remains class-independent and does not execute constructors, adapters, Upcasters, or factories; subsequent Java use enforces the restored binding's construction requirements.
- Persist/update validates schema and graph shape but does not rerun hydration constructors, because callers supply already-constructed objects.

### Diagnostics

Failures expose immutable structured context including:

- Operation and construction phase.
- OID, Class ID, and Java binary name.
- Source and target Schema Versions.
- Strategy: record canonical or POJO no-arg shell.
- Record component or field name/ID and mismatch path.
- Adapter ID/version and Upcaster ID when applicable.
- Expected and actual canonical IR, or bounded digests for large/sensitive values.
- Original constructor, adapter, or reflective exception as cause.

Messages remain human-derived and are not machine-contract data.

### Offline adapter provisioning

`HydrationOptions` gains explicit `adapters(Collection<TypeAdapter<?>>)` input. Offline materialization therefore uses the same application value adapters as live hydration without implicit service discovery or a live `Database` dependency.

### Escape hatches and scope

The MVP adds no general object-factory or two-phase construction SPI.

- `Upcaster` is the explicit persisted-value migration mechanism.
- `TypeAdapter` is a value codec, not an object constructor.
- Whole-object opaque adapters are not a graph escape hatch because they cannot preserve managed identity, references, deletion integrity, or cycles.
- Constructor bypass, alternate-constructor selection, and arbitrary factory allocation remain out of scope unless a future graph-aware construction contract is introduced.

The validated [Hydration Spike](06-hydration-spike.md) used passive constructors and mutable POJO fields; it did not prove validation, normalization, side-effect, or adapter-fidelity behavior. Required conformance coverage includes passive/validating/normalizing/rejecting constructors, explicit canonical constructors, post-Upcaster comparison, whole-graph reference mutation, adapter round trips, POJO derived state, live/offline all-or-nothing failure, rebinding, and absence of automatic retries.
