# Record-Only Cycle Policy

Type: grilling
Status: resolved
Blocked by:

## Question

Which object-graph cycle shapes should the MVP guarantee when direct cycles composed only of immutable records cannot be hydrated through canonical constructors without unsafe allocation, and which unsupported shapes should fail explicitly at registration or persistence?

## Answer

Accepted by Bruno on 2026-11-25.

### Guarantee

The MVP guarantees:

- Acyclic POJO and record graphs.
- Shared managed-object references and acyclic record DAGs. Shared array/container aliasing is not preserved; managed objects inside shared containers still retain OID identity.
- Null-terminated recursive record types.
- POJO self-cycles and multi-node POJO cycles.
- Mixed POJO/record cycles, including cycles through supported reference fields and containers, **only when every actual directed cycle contains at least one supported POJO shell**.

A POJO merely elsewhere in the same strongly connected component is not sufficient. If a component contains an internal record-only subcycle, that subcycle remains unsupported.

A cycle is supported only when the POJO itself has no persisted final fields under [Final POJO Field Policy](17-final-pojo-field-policy.md) and satisfies [Constructor Invariant Policy](18-constructor-invariant-policy.md).

### Unsupported shapes

Every actual cycle composed only of records or immutable wrappers is unsupported, including:

- Direct two-record or larger all-record cycles.
- Non-null record self-cycles.
- Record-only cycles through `List`, `Set`, `Map`, arrays, or present `Optional` values.
- A mixed strongly connected component containing an internal all-record subcycle.

Actual `null` and `Optional.empty()` remove an edge, so they do not create a cycle. A nullable or recursive type declaration alone is not rejected.

The technical reason is canonical construction: record constructor arguments must all resolve before the constructor returns, and the finished record cannot enter the identity map until afterward. A POJO shell has identity before field population and can break that dependency. A present `Optional` is immutable and provides no shell. Mutable containers are structural graph nodes, not construction shells or durable identities. A cycle through containers is supported only when a supported POJO on that actual cycle makes shell-first construction possible; encoding cuts the cycle at an already assigned managed OID. Record-only and container-only cycles remain unsupported under the resolved [Graph Traversal and Container Semantics](25-graph-traversal-container-semantics.md).

No `Unsafe`, record-field mutation, canonical-constructor bypass, or arbitrary out-of-band record allocation is introduced.

### Enforcement phases

- **Schema registration:** record reference fields and recursive record types are allowed. Registration performs static access/type-capability validation but does not ban a type merely because an instance could form a cycle.
- **Persist/update:** the engine traverses the actual reachable graph or final Write Overlay and validates every cycle before commit.
- **Live hydration/query:** the stored or post-migration OID graph is validated before any Java root or result list is returned.
- **Offline materialization:** the same validation runs before `MaterializedHistory` is returned.
- **Schema evolution:** validation uses the final post-Upcaster/lazy-evolution graph, so migration cannot introduce an unsupported cycle that escapes detection.
- **Raw reconstruction/export:** remain class-independent and do not perform Java hydration cycle validation.

### Write failure semantics

An unsupported cycle:

- Aborts the entire write before commit.
- Exposes `SchemaException` with `ErrorCode.UNSUPPORTED_GRAPH_CYCLE`.
- Marks the WriteTransaction rollback-only.
- Retains the original cycle failure as context.
- Permits only rollback, close, and read-only inspection afterward.
- Rejects further mutations, catalog changes, and commit with `TRANSACTION_POISONED`.
- Exposes no partial graph and commits no OIDs from the failed transaction.

Diagnostics identify the root and one deterministic record-only cycle path ordered by OID then Class ID. New objects use transaction-local provisional OIDs clearly marked as uncommitted.

### Read and offline failure semantics

A failed `get`, query `list()`, or materialization returns no partial root or list. The ReadTransaction remains usable for unaffected objects.

`OfflineErrorCode` gains `UNSUPPORTED_GRAPH_CYCLE`. Raw reconstruction and export remain available even when Java materialization fails.

### Adapters and graph visibility

Adapter-tagged opaque bytes are scalar values and must not hide OIDs or object references. Every graph edge must use an explicit persisted reference or IR OID Reference so traversal, identity, deletion integrity, and cycle validation can observe it.

### Evidence and consequences

The validated [Hydration Spike](06-hydration-spike.md) demonstrated POJO/POJO cycles, a mixed POJO/record cycle, a three-node mixed strongly connected component, shared record identity, and explicit failure of a direct two-record cycle. It did not demonstrate container identity, array/Optional topology, inheritance cycles, or persistence-time traversal; the resolved [Graph Traversal and Container Semantics](25-graph-traversal-container-semantics.md) now defines those contracts without treating the spike as proof.

The public API error model is amended by [Public API and Modules](12-public-api-and-modules.md). The internal reflecting component is `ozimdb.internal.schema`; [Core Reflection and API-Mediated Module Opening](../../../docs/adr/0009-core-reflection-and-api-mediated-opens.md) is updated to remove the obsolete implication of a separate hydration module.

### Follow-up tickets

- [Graph Traversal and Container Semantics](25-graph-traversal-container-semantics.md): resolved identity versus equals, map keys/values, arrays, `Optional`, shared containers, update/delete validation, opaque adapters, and version-1 representation of POJO-broken versus record-only/container-only cycles.
- [Schema Hydration Metadata](26-schema-hydration-metadata.md): resolved durable recursive reference targets and superclass identity, runtime-only strategy/finality/constructor capability, offline mappings, and capability-rebind rules.

Strict record-only cycle support remains out of scope unless a future safe explicit construction mechanism is introduced.
