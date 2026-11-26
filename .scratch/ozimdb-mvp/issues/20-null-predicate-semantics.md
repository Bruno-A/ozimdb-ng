# Null Predicate Semantics

Type: grilling
Status: resolved
Blocked by: 07

## Question

Following [Query API Spike](07-query-api-spike.md), what truth semantics should equality, inequality, range, `AND`, `OR`, and `NOT` follow when field values or comparison operands are null, and how should those semantics affect index matching, residual filters, and scan fallback?

## Answer

Accepted by Bruno on 2026-11-25.

### Truth model

OZimDB uses SQL-style three-valued logic for query predicates:

- `TRUE`.
- `FALSE`.
- `UNKNOWN`.

`WHERE` retains only rows whose complete predicate evaluates to `TRUE`. `FALSE` and `UNKNOWN` are both excluded.

### Leaf comparisons

For `eq`, `ne`, `gt`, `ge`, `lt`, and `le`:

- A null persisted field value yields `UNKNOWN` for every ordinary comparison.
- A null comparison operand is rejected at query construction with `QueryException` / `INVALID_QUERY`.
- Non-null operands use the persisted equality/order semantics fixed by [Index Key Type and Comparator Contract](31-index-key-type-and-comparator-contract.md) after schema validation.

Callers must use `isNull()` and `isNotNull()` for null tests:

| Field value | `isNull` | `isNotNull` |
|---|---|---|
| null | `TRUE` | `FALSE` |
| non-null | `FALSE` | `TRUE` |

`ne(value)` is therefore not the complement of `eq(value)` on null rows, and `NOT(eq(value))` is not a synonym for `ne(value)`.

### Boolean connectives

| Left | Right | `AND` | `OR` |
|---|---|---|---|
| TRUE | TRUE | TRUE | TRUE |
| TRUE | FALSE | FALSE | TRUE |
| TRUE | UNKNOWN | UNKNOWN | TRUE |
| FALSE | TRUE | FALSE | TRUE |
| FALSE | FALSE | FALSE | FALSE |
| FALSE | UNKNOWN | FALSE | UNKNOWN |
| UNKNOWN | TRUE | UNKNOWN | TRUE |
| UNKNOWN | FALSE | FALSE | UNKNOWN |
| UNKNOWN | UNKNOWN | UNKNOWN | UNKNOWN |

| Predicate | `NOT` |
|---|---|
| TRUE | FALSE |
| FALSE | TRUE |
| UNKNOWN | UNKNOWN |

Repeated `where` calls combine with `AND`. Explicit grouping is preserved. Internal evaluation must not collapse `UNKNOWN` to `FALSE`, because doing so changes `NOT` and nested `OR` results.

### Full text

- A null string field yields `UNKNOWN` for `fullText` and `fullTextAny`.
- The engine must not pass null to `Tokenizer.tokenize`.
- Null term arrays, empty term arrays, null terms, and blank/punctuation-only terms that tokenize to zero terms fail immediately with `QueryException` / `INVALID_QUERY`.
- Non-null strings use the configured tokenizer and normal AND/OR term combination.
- Full-text scan fallback tokenizes non-null strings when no index applies.
- `FULL_TEXT_INDEX_REQUIRED` is removed from the MVP `ErrorCode` enum because every supported full-text predicate has scan fallback.

### Index and planner safety

Indexes are candidate-narrowing structures, not semantic authorities.

For any predicate `P`:

1. Index-derived candidates must be a superset of every row for which `P` is `TRUE`.
2. The complete original predicate is evaluated as a residual filter with exact 3VL semantics.
3. Residual filtering occurs before sorting, offset, and limit.
4. Scan fallback is the semantic reference implementation and must return identical rows.

Specific rules:

- Positive equality/range probes never match null keys.
- `isNull`/`isNotNull` may use a null-aware index only when the planner proves exact total semantics.
- An index on one `OR` branch must not discard rows that are `UNKNOWN` there but `TRUE` in another branch.
- `NOT` requires residual evaluation or a full scan unless the planner proves an exact complement under 3VL.
- Candidate pagination before residual filtering is forbidden.
- Missing null-aware physical structures must cause scan fallback, not false negatives.

The logical null-key representation, composite-null behavior, and index selection rules are defined by [Query Planner Contract](08-query-planner-contract.md). [Index Evolution Under Field Removal or Rename](28-index-evolution-field-removal-rename.md) requires complete null/presence rebuilds, whole-index drops for invalid key parts, and no partial derived state.

### Validation timing

The following fail during `FieldRef`, `Predicate`, `Query`, or index-definition construction, before `list()` or execution:

- Null ordinary comparison operands.
- Null/empty full-text term arrays.
- Null or zero-token full-text terms.
- Incompatible field/operator types.
- Invalid predicate composition.

The failure is `QueryException` / `INVALID_QUERY` unless a more specific existing code such as `INCOMPATIBLE_FIELD_TYPE` applies.

### Prototype supersession

The [Query API Spike](07-query-api-spike.md) used a hybrid: `Objects.equals` treated null as a value, ranges returned false on null, and boolean connectives were total. That prototype behavior is not the production contract. Production uses the 3VL rules above.

### Required conformance coverage

- Every comparison over null/below/equal/above field values and rejected null operands.
- `isNull`/`isNotNull`.
- All nine `AND`/`OR` combinations involving `UNKNOWN`.
- `NOT` of comparisons, null tests, nested predicates, and full text.
- Distinction between `ne(x)` and `NOT(eq(x))` on null rows.
- Full-text null, empty, punctuation-only, mixed-case, and ordinary strings; null tokenizer guard.
- Identical indexed, residual, and scan results.
- Null in leading/trailing composite keys.
- `OR` with indexed/unindexed branches and `NOT` complement safety.
- Residual before sort/offset/limit.
- Snapshot consistency, aborted index changes, and rebuilt indexes.
