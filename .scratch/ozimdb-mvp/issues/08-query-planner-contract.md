# Query Planner Contract

Type: grilling
Status: resolved
Blocked by: 07, 19, 20

## Question

Building on [Query API Spike](07-query-api-spike.md), and depending on [Field Reference Binding](19-field-reference-binding.md) and [Null Predicate Semantics](20-null-predicate-semantics.md), what deterministic planner contract should define single-field and composite index selection, range boundaries, full-text term matching, null-aware index representation, OR/NOT candidate completeness, residual filters before pagination, scan fallback, null ordering, and query-result materialization?

## Answer

Accepted by Bruno on 2026-11-26.

### Planning model

The MVP planner is static and deterministic. It uses no row counts, histograms, benchmark results, cost estimates, or adaptive statistics.

`Query` construction captures immutable snapshot-visible:

- Root `ClassId` and SchemaCatalog.
- Bound `FieldId`s and persisted types.
- IndexCatalog.
- Tokenizer registrations and bindings.
- Predicate, sort, offset, and limit.

For a `WriteTransaction`, capture includes staged schema/index/tokenizer changes in the private Write Overlay. Later commits or catalog changes cannot alter an existing query's plan.

`query(Class<T>)` targets only the exact registered `ClassId`. It does not expand to subclasses; callers query subclasses explicitly.

Predicates and sorts evaluate authoritative persisted typed values, including staged write-overlay values. Execution never invokes Java accessors or getters.

### Candidate algebra

Let `U` be all rows for the exact root `ClassId` in the pinned snapshot. Every index candidate set must be a superset of rows where the corresponding predicate is `TRUE`.

| Predicate node | Candidate rule |
|---|---|
| Applicable equality/range/null/full-text leaf | Conservative index probe |
| Unsupported leaf, including baseline `ne` | `U` |
| `AND` | Intersection of all child candidate sets |
| `OR` | Union when every branch has complete candidate coverage; otherwise `U` |
| `NOT` | `U`, except safe normalization below |
| Proven contradiction | Empty set |

An enclosing `AND` may still narrow an `OR` that contributes `U`.

Duplicate candidates are deduplicated by OID. Duplicate usable indexes all participate; internal plan diagnostics record every used `IndexId` in ascending order. Catalog iteration order never affects semantics.

### Safe normalization

The planner may:

- Flatten nested `AND` and `OR`.
- Merge constraints on the same field.
- Merge lower bounds and upper bounds into one interval.
- Normalize double negation.
- Normalize `NOT(isNull)` to `isNotNull` and `NOT(isNotNull)` to `isNull`.
- Detect proven empty intersections such as `P AND NOT P`, `isNull(f) AND isNotNull(f)`, or a null test combined with an ordinary comparison on the same field.

The planner must not simplify `P OR NOT P` to `TRUE`: unknown rows remain unknown. General De Morgan expansion and index complements for ordinary comparisons are not used.

The original predicate AST is retained for exact residual evaluation.

### Single-field indexes

For an applicable single-field ordered index whose field type is eligible under [Index Key Type and Comparator Contract](31-index-key-type-and-comparator-contract.md):

- `eq(v)` probes exact key `v`.
- `gt/ge/lt/le(v)` probe an interval with explicit inclusivity.
- `isNull`/`isNotNull` probe only when the index has complete null/presence semantics.
- `ne(v)` contributes `U` unless separately normalized to an exact total form.

Ordinary comparison probes omit null keys safely because null yields `UNKNOWN`.

Multiple bounds on one field are combined:

- Lower bound is the maximum of all lower bounds; exclusive if any binding bound is exclusive.
- Upper bound is the minimum of all upper bounds; exclusive if any binding bound is exclusive.
- Lower greater than upper is empty.
- Equal bounds form a singleton only when both are inclusive.
- Equality outside the interval is empty.

Contradictions use the same persisted equality/order semantics as execution.

### Composite indexes

A composite index has 2..32 distinct ordered-eligible FieldIds in declared order. It is usable only for a contiguous leading equality prefix:

```text
f1 = v1 AND f2 = v2 AND ... AND fk = vk
    [AND f(k+1) <op> bound]
```

Rules:

- Equality on all indexed fields is valid; the range is optional.
- A range, if present, targets only the immediately following field.
- Multiple bounds on that field are merged.
- Fields after the range, gaps in the prefix, and additional predicates remain residual.
- Index key order is semantic and never reordered.
- `ne` is not an equality prefix.
- Null tests may serve as prefix constraints only with exact null-aware semantics.

Composite definitions do not themselves require predicates; the leading-prefix rule governs query usability.

### Full-text indexes and tokenizers

`fullText` means term AND; `fullTextAny` means term OR.

Public overloads make tokenization explicit:

```java
Predicate<T> fullText(FieldRef<T, String> field, String... terms);
Predicate<T> fullTextAny(FieldRef<T, String> field, String... terms);
Predicate<T> fullText(FieldRef<T, String> field, Tokenizer tokenizer, String... terms);
Predicate<T> fullTextAny(FieldRef<T, String> field, Tokenizer tokenizer, String... terms);
```

The existing overloads use the built-in Unicode tokenizer. A null or unregistered query tokenizer fails immediately with `QueryException` / `INVALID_QUERY`. A registered tokenizer that differs from an available index forces scan fallback; it does not fail the query.

An index is applicable only when owner, field, and `TokenizerId` match the resolved query semantics. Full-text eligibility uses persisted `SchemaType.STRING`, including adapter-declared String values; opaque/container adapters are ineligible.

For an applicable full-text index:

- Tokenize query terms using the query tokenizer.
- Deduplicate tokens by token value.
- AND intersects posting sets.
- OR unions posting sets.
- Deduplicate candidates by OID.
- Evaluate the original predicate residually.

Null documents and non-null zero-token documents contribute no positive postings. The engine never passes null to a tokenizer. Query terms that tokenize to zero tokens remain invalid.

Scan fallback tokenizes non-null strings with the query tokenizer and is the semantic reference.

### Null-aware logical index contract

Physical structures are unconstrained, but the logical model is:

```text
KeyPart ::= PRESENT(persistedValue) | NULL
OrderedKey ::= [KeyPart, ...]
KeyEntry ::= (IndexId, ClassId, Oid, OrderedKey)
```

Invariants:

- Null is distinct from row absence.
- No sentinel scalar is used.
- Every live row contributes one entry to each applicable ordered index.
- Candidate identity is OID.
- Logical key presence is separate from physical iteration order.

Full-text logical document state distinguishes:

- Null document.
- Non-null document with a token set, possibly empty.

Positive posting probes need only postings. Exact null tests or full-text complements require complete document-state/presence semantics; otherwise the planner scans.

Composite null components follow ordinary 3VL: comparisons involving a null component are unknown. Explicit null-prefix tests may use a null-aware composite probe; non-leading null tests use a matching single-field index or scan.

Null-key rebuild/drop/rename/retype behavior is fixed by [Index Evolution Under Field Removal or Rename](28-index-evolution-field-removal-rename.md): rebuild is complete and all-or-nothing, structurally invalid indexes are dropped whole, and pending derived state uses scan fallback only when predicate semantics remain evaluable.

### Residual, ordering, and pagination

The execution pipeline is:

```text
pinned snapshot rows
  -> safe candidate narrowing
  -> exact 3VL residual predicate
  -> explicit ordering
  -> offset/limit
  -> Java hydration of the selected page
```

Indexes never provide semantic ordering in the MVP. Sorting is always explicit and uses the fixed persisted comparators from [Index Key Type and Comparator Contract](31-index-key-type-and-comparator-contract.md), never codec canonical byte order.

User sort keys are lexicographic with nulls first ascending and last descending. The planner appends implicit `Oid ASC` as the final key, including when no user sort is supplied. This guarantees stable pagination across scan, index, intersection, union, and full-text plans.

Residual filtering always precedes sorting and pagination. Candidate pagination is forbidden.

### Materialization

Only the selected page is hydrated. `limit(0)` and offsets beyond the result set construct no objects.

Predicates, sorting, and pagination operate on persisted values, so constructor normalization or derived getters cannot change selection or order. A constructor, cycle, final-field, or adapter failure while hydrating the selected page throws with no partial list. Earlier constructor side effects are not rolled back, the ReadTransaction remains usable for unaffected objects, and constructors are not retried. Off-page roots are not constructed and therefore do not fail the query.

### Fallback and plan inspection

Fallback to a deterministic snapshot scan occurs when:

- No index matches root/field/kind/tokenizer.
- Composite constraint shape is unsupported.
- Null/presence semantics are incomplete.
- A `NOT`/`ne` complement is unproven.
- Derived index state is missing, stale, pending rebuild, or unusable.

Authoritative snapshot/storage corruption is not a planner fallback condition.

Deterministic plan inspection is an internal immutable test-support seam, not a public `Query.explain` or `QueryPlan` API. Internal plans expose root ClassId, candidate-operation tree, used IndexIds, bounds/inclusivity, tokenizer/terms, fallback reason, residual presence, sort keys including implicit OID, offset/limit, and materialization stage. They do not execute constructors or expose physical storage layouts.

### Required conformance coverage

- Single/composite/full-text indexed, residual, and scan equivalence.
- Inclusive/exclusive range boundaries and contradictory intervals.
- Null keys in every composite position.
- OR with indexed/unindexed/unknown-producing branches.
- NOT and double-negation normalization.
- Duplicate indexes and deterministic IndexId diagnostics.
- Custom tokenizer match/mismatch and zero-token rejection.
- Exact-ClassId root behavior.
- Stable OID tie-breaking and deep pagination.
- Hydration only for the selected page, including `limit(0)` and off-page failures.
- Snapshot-pinned schema/index/tokenizer plans and staged write-overlay changes.
- Recovery rebuild and absence of aborted index state.

## Ratification (2026-12-15)

Maintainer ratified foundation addendum §9.20: where decision 05 (Schema Compatibility Matrix) and this contract tension on unbound migration executors, decision 05 governs queries — an unbound executor or missing chain fails the affected query (`UPCASTER_MISSING`/`MIGRATION_REQUIRED`) rather than evaluating stored values. This contract's stored-value operation applies where evaluation remains exact: automatic-only evolution chains and rows with no migration-required stored-to-current difference. Executable chains evaluate post-upcast persisted values (IR-level, recorded `migration` scan fallback) per §9.20.
