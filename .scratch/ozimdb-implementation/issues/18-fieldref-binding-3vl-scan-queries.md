# 18: FieldRef binding and snapshot-bound 3VL scan queries

**What to build:** Query authors can use immutable functional field references and composable predicates that bind eagerly to stable schema IDs and execute consistently over one snapshot.

**Blocked by:** 17 — Migration paths, Upcasters, and Graph/Schema gate.

**Governed by:** [Field Reference Binding](../../ozimdb-mvp/issues/19-field-reference-binding.md), [Null Predicate Semantics](../../ozimdb-mvp/issues/20-null-predicate-semantics.md), [Query Planner Contract](../../ozimdb-mvp/issues/08-query-planner-contract.md), [Named-Module Accessor Extraction](../../ozimdb-mvp/issues/29-named-module-accessor-extraction.md).

**Status:** ready-for-agent

**Milestone:** Query/Index

- [ ] Direct record/POJO/inherited/generic method references bind to exact ClassId/FieldId; lambdas, captures, static/constructor references, derived getters, and ambiguous bridges fail eagerly.
- [ ] Named-module callsite opening, reusable FieldRefs, classloader isolation, and snapshot-pinned binding generations pass.
- [ ] Complete SQL 3VL truth tables pass for comparisons, `AND`, `OR`, `NOT`, `ne` versus `NOT(eq)`, and null fields; null comparison operands are rejected.
- [ ] Full-text construction rejects null/empty/zero-token terms; null documents are `UNKNOWN`, and scan fallback uses the selected tokenizer without requiring an index.
- [ ] Query construction captures the exact root, catalogs, and staged write-overlay changes; execution never invokes accessors.
