# Index Evolution Under Field Removal or Rename

Type: grilling
Status: resolved
Blocked by: 05, 12, 19, 25, 27

## Question

When a bound field is renamed, removed, retyped, moved in the hierarchy, or made transient, what drop, rebuild, migration, null-key handling, and transactional ordering rules should govern durable single-field, composite, and full-text indexes?

## Answer

Accepted by Bruno on 2026-11-26.

### Structural index identity

An `IndexId` identifies a structural index definition:

- Owner `ClassId`.
- `IndexKind`: `SINGLE_FIELD`, `COMPOSITE`, or `FULL_TEXT`.
- Ordered `FieldId` sequence.
- `TokenizerId` for full-text indexes.

Schema Version, field names, accessor mappings, logical key type, adapter identity, and enum vocabulary are not part of `IndexDescriptor`; they are resolved through the snapshot's Schema Catalog. `IndexDescriptor` remains immutable and class-independent.

A structurally unchanged definition keeps its `IndexId` across schema evolution. A structural definition change requires `drop(oldId)` plus `define(newDefinition)`, producing a new `IndexId`. There is no in-place descriptor mutation or public replace/rebuild operation.

### Change matrix

| Schema/binding change | Index action |
|---|---|
| Class/package rename with same `ClassId` | Retain owner binding and IndexId |
| Pure field rename with same `FieldId` and type | Retain IndexId and derived state; no rebuild required |
| Java field reorder or annotation-placement-only change | No index effect |
| Capability-only POJO/record/finality/constructor rebind with unchanged persisted shape | No index effect |
| Field removal or persisted → transient | Automatically drop every affected index in the same schema transaction |
| Transient → persisted or re-add after removal | New `FieldId`; old index does not follow the name; explicit new definition required |
| `int` → `long` | Retain IndexId; full rebuild from snapshot-target values |
| Other retype/widening/nullability change with still-eligible key semantics | Retain IndexId; full rebuild after required migration |
| Retype to an ineligible key type | Automatically drop the whole affected index |
| Adapter identity or persisted key-semantics change | Retain IndexId and rebuild if still eligible; otherwise drop |
| Enum constant append | Retain IndexId; full rebuild |
| Enum rename/removal or other enum migration | Retain IndexId; rebuild from post-Upcaster values, or mark pending if migration is unavailable |
| Enum declaration reorder with unchanged names | No durable effect; persisted enum ordering is owned by Index Key Type and Comparator Contract |
| Reference-target or hierarchy change | Evaluate each concrete owner independently; retain only if its exact structural descriptor remains valid and eligible, otherwise drop |
| Move a field between superclass/subclass | Never auto-copy or name-rebind; affected concrete-owner indexes are retained only if their exact FieldId binding survives, otherwise dropped |
| Composite key part removed, moved, or made ineligible | Drop the whole composite index; never truncate, reorder, or substitute a part |
| Full-text field removed or no longer persisted `STRING` | Drop the whole full-text index |
| Full-text `String` → `String` with migrated values and same `TokenizerId` | Retain IndexId; rebuild all document/posting state |
| `TokenizerId` change | Structural replacement: drop plus new definition |

Ordered-key eligibility and comparator changes are fixed by [Index Key Type and Comparator Contract](31-index-key-type-and-comparator-contract.md); a retype that remains eligible rebuilds, while an ineligible target drops the index.

Duplicate logical indexes remain independent and may coexist. Every affected duplicate is evaluated and dropped/rebuilt independently; planner diagnostics continue to use all applicable IndexIds in ascending order.

A `TokenizerId` must stably denote the same tokenization semantics across executions. Reusing an ID for a changed implementation is a caller contract violation in the MVP; no fingerprint/version mechanism is added.

### Automatic whole-index drop

A schema commit automatically stages `INDEX_DROP` for every index whose structural definition cannot remain valid against the final target descriptor.

Automatic drop:

- Removes the entire index, including every composite key part.
- Occurs atomically in the same write transaction as the schema change.
- Produces one net `INDEX_DROP` per affected `IndexId`, even if the application also explicitly requested the drop.
- Rolls back completely if the schema transaction aborts.
- Never deletes object data or historical index definitions visible to older snapshots/exports.
- Never silently creates a replacement index.

The application may explicitly redefine a replacement in the same transaction after staging the schema change. Exact key-type eligibility and comparator semantics are owned by [Index Key Type and Comparator Contract](31-index-key-type-and-comparator-contract.md).

### Retained definitions and full rebuild

When owner, kind, ordered FieldIds, and TokenizerId remain unchanged and every key part remains eligible, the IndexId is retained.

A full rebuild is required when persisted key values or equality/order/tokenization semantics may have changed, including retype, nullability, enum vocabulary, adapter semantics, or migration output. Pure renames and other no-value-change rebinds do not rebuild ordinary live state, though recovery still rebuilds from authoritative Current State.

Rebuild rules:

- Use the final Write Overlay and the schema version current for the new snapshot.
- Evaluate post-Upcaster target values, never a mix of stored-version and target-version keys.
- Include all final live rows and exclude aborted/uncommitted rows.
- Build all-or-nothing into a new derived-state generation; never expose partial entries.
- Publish the new generation atomically with the schema/index catalog commit.
- If required executable semantics are unavailable, retain the definition as internally pending/unusable rather than publishing partial keys.

### Pending/unusable derived state

Pending/unusable status is internal. It does not change `IndexDescriptor`, Export Document grammar, or public result shapes.

- The planner does not use pending/unusable derived state for candidate narrowing.
- Scan fallback is allowed only when the predicate's persisted/target values can still be evaluated exactly.
- A missing Upcaster, adapter, class binding, or tokenizer needed to evaluate the predicate still fails under the existing schema/query rules; scan fallback never bypasses migration or semantic validation.
- Durable catalog/value corruption remains fatal `CORRUPTION_DETECTED`, not a fallback condition.
- A later explicit registration/configuration that supplies missing semantics may complete the rebuild synchronously.
- Raw database open, reconstruction, export, and State Restore do not depend on executable domain Upcasters or custom tokenizers.

### Registry overlay and durable ordering

Schema and index registry operations mutate the transaction's private final catalog overlay.

- New definitions bind against schema already staged in the same write transaction. Public call order is `schemas.register(...)` before `indexes.define(...)` for a new/changed binding.
- Durable records represent the final net catalog diff, not API call history.
- `define(new)` followed by `drop(new)` in one transaction emits no index record and does not commit an IndexId.
- `drop(old)` followed by `define(replacement)` emits the old drop and new define.
- Duplicate automatic/explicit drops collapse to one net drop.
- Canonical mutation-log order remains `SCHEMA_DEFINE`, `INDEX_DROP`, `INDEX_DEFINE`, object mutations by ascending OID, then `COMMIT`/`ABORT`.
- Retained-index maintenance and rebuild use the final overlay, including staged inserts, updates, and deletes.

Static descriptor, migration-path, and eligibility errors reject the whole live transaction. If application-supplied executable semantics throw or produce invalid output during a live build, the transaction also fails and no partial schema/index mutation commits. Temporary semantic unavailability during recovery/offline work instead leaves the structurally valid definition pending/unusable; durable corruption remains fatal.

### Null and full-text rebuild semantics

Ordered indexes rebuild with the accepted logical model:

- Every live row contributes exactly one entry to each applicable ordered index.
- Null is a first-class key part distinct from row absence; no sentinel scalar is used.
- Composite null components remain in their declared positions and follow ordinary 3VL.
- Rebuild never omits null rows or converts null to a default value.

Full-text rebuild preserves:

- Null document state.
- Non-null document state with a token set, possibly empty.
- No positive postings for null or zero-token documents.
- Exact `TokenizerId` semantics; a custom tokenizer is never silently replaced by the built-in tokenizer.

Residual filtering, scan equivalence, and null-aware planner safety remain governed by Query Planner Contract and Null Predicate Semantics.

### Snapshots and query plans

Derived index structures are versioned by catalog/schema generation.

- Rebuild creates a new structure and atomically swaps the current generation.
- Dropping removes the index only from the new catalog generation.
- Existing ReadTransactions and immutable query plans retain the IndexIds and derived state they pinned.
- Old structures remain available while any snapshot/query plan references them and are reclaimed only afterward.
- Pure renames may share unchanged structures.
- No rebuild or drop mutates a pinned index generation in place.

A new query created on an old ReadTransaction after a current drop still uses that transaction's pinned catalog and index generation.

### Recovery, offline reconstruction, export, and restore

Recovery applies only committed schema/index diffs, reconstructs Current State, and rebuilds every index whose semantics are available. Structurally valid indexes with unavailable executable semantics remain pending/unusable; activation and raw use do not deadlock. Aborted index changes never survive.

Offline reconstruction and export:

- Reconstruct the Index Catalog visible at the selected Historical State, not the current catalog.
- Remain class-independent and do not load domain classes, adapters, Upcasters, or custom tokenizers.
- Export definitions only; pending/unusable physical state is not exported.
- Do not fail merely because historical index semantics are unavailable.

State Restore:

- Imports the target-visible Index Catalog and preserves visible IndexIds.
- Preserves the target-visible index allocator high-water internally so dropped IDs are not reused.
- Rebuilds indexes whose semantics are available.
- Retains custom-tokenizer or migration-dependent definitions as pending/unusable rather than substituting semantics.
- Completes pending rebuilds on subsequent live use when matching extensions are registered.

Export remains an audit/interchange artifact and is not a restore authority.

### IndexId lifecycle and durable high-water

`IndexId` allocation is positive and monotonic above the committed index high-water mark.

- Committed IndexIds are never reused, including after drop.
- An IndexId returned only by an aborted/uncommitted `define` may be reused.
- A define/drop net no-op does not consume a committed ID.
- `INDEX_DROP` never lowers the high-water mark.
- Exhaustion fails closed with `INDEX_ID_EXHAUSTED` before wrapping or reuse.

Version-1 checkpoints gain `index_high_water u64` after `oid_high_water u64`. The fixed checkpoint header grows from 104 to 112 bytes, and the signed checkpoint prefix becomes `112 + content_length + 32`. Genesis uses zero. Recovery derives the allocator position as the maximum of the checkpoint high-water and committed `INDEX_DEFINE` IDs in subsequent validated records.

The Export Document grammar is unchanged. State Restore carries the target-visible high-water internally even though it is not a public result/export field.

### Errors and diagnostics

Additive core code:

- `INDEX_ID_EXHAUSTED`: no positive 64-bit IndexId remains above the durable committed high-water.

Existing codes remain distinct:

- `INVALID_INDEX_DEFINITION`: invalid kind, field sequence, tokenizer, eligibility, or staged binding.
- `FIELD_NOT_PERSISTED`: omitted/removed/transient accessor binding.
- `INCOMPATIBLE_FIELD_TYPE`: field/operator/index-kind mismatch.
- `INVALID_SCHEMA_DEFINITION` or `SCHEMA_VERSION_CONFLICT`: incompatible schema/index catalog state.
- `MIGRATION_REQUIRED`, `UPCASTER_MISSING`, or `MIGRATION_FAILED`: target-value rebuild cannot be completed.
- `CORRUPTION_DETECTED`: durable definition/value corruption.

Structured diagnostics include transaction/snapshot, affected `IndexId`s, index kind, ordered `FieldId`s, `TokenizerId`, owner `ClassId`, source/target Schema Versions, change reason, dropped/rebuilt/pending disposition, eligibility/comparator context, and cause. Automatic drops are reported through deterministic catalog diagnostics rather than a new public recovery/status API.

### API, storage, and follow-up impact

No public registry method, descriptor field, status accessor, or result shape is added. `IndexRegistry.define/drop`, `IndexCatalog`, and `IndexDescriptor` remain unchanged.

Required coordinated updates:

- Storage Format Contract and Integrity Format and Keys adopt the 112-byte checkpoint header and signed-prefix length.
- [Schema Value Binary Codec and Adapter Metadata](30-schema-value-binary-codec-and-adapter-metadata.md) fixes exact `INDEX_DEFINE`, `INDEX_DROP`, and checkpoint index-definition block payloads.
- [Index Key Type and Comparator Contract](31-index-key-type-and-comparator-contract.md) owns exact eligible SchemaTypes, persisted equality/order semantics, enum ordering, floating/adapted/temporal comparison, composite arity, and duplicate key-part rules.

No new `SchemaType`, `IRValue`, index descriptor property, Export Document field, or persistent physical index file is introduced.

### Required conformance coverage

- Pure class/package/field rename preserving IndexId, derived state, results, and old snapshots.
- Removal/transient/re-add with new FieldId; no name-based index revival.
- Widening, nullability, enum, adapter, hierarchy, and migration rebuild/drop cases.
- Every composite position removed/retyped/moved; whole-index drop and no prefix truncation.
- Full-text String/non-String transitions, tokenizer mismatch, same-ID stability obligation, null and zero-token documents.
- Null keys in every ordered/composite position before and after rebuild; indexed/residual/scan equivalence.
- All registry call permutations producing the same canonical net-diff log; define/drop no-op; drop/define replacement; duplicate automatic/explicit drops.
- Aborted schema/index transactions leaving no catalog, allocator, or derived-state effect.
- Missing Upcaster/adapter/tokenizer behavior, pending/unusable state, later completion, and fatal corruption separation.
- Old/new snapshots and immutable plans across drop/rebuild; derived-state reclamation after last reference.
- Crash recovery before/after schema/index commit and checkpoint; no aborted index state.
- Highest committed IndexId dropped before checkpoint/reopen/restore; no reuse; overflow.
- Offline targets before/after evolution, target-visible export, class-independent reconstruction, custom-tokenizer restore, and high-water preservation.