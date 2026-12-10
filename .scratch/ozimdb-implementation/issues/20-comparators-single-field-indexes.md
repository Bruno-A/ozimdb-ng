# 20: Fixed comparators and transactional single-field indexes

**What to build:** Index administrators can define non-unique single-field indexes that accelerate equality/range queries while preserving exact scan semantics.

**Blocked by:** 18 — FieldRef binding and snapshot-bound 3VL scan queries; 19 — Deterministic sort, pagination, and page-only hydration.

**Governed by:** [Index Key Type and Comparator Contract](../../ozimdb-mvp/issues/31-index-key-type-and-comparator-contract.md), [Query Planner Contract](../../ozimdb-mvp/issues/08-query-planner-contract.md), [Field Reference Binding](../../ozimdb-mvp/issues/19-field-reference-binding.md).

**Status:** ready-for-agent

**Milestone:** Query/Index

- [ ] Table-driven vectors cover every eligible/ineligible type, boxed equivalents, integral boundaries, Unicode, UUID high bits, byte-array prefixes, temporal offsets, BigDecimal scale, NaN, infinities, and signed zero.
- [ ] Range/sort/index construction rejects ineligible types; equality-only values remain scan-capable.
- [ ] `IndexRegistry.define/drop`, index payloads, checkpoint index blocks, and index high-water bind eagerly and publish atomically with object mutations.
- [ ] Ordered indexes represent null as a first-class key state; candidates are supersets of `TRUE` rows and exact residual filtering preserves 3VL.
- [ ] Duplicate logical indexes remain independent; deterministic plan inspection records all used IndexIds and fallback reasons.
- [ ] Aborted index changes leave no catalog, allocator, or derived-state effect.
