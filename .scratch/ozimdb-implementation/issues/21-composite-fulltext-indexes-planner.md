# 21: Composite/full-text indexes and deterministic planner

**What to build:** Query authors can use composite leading-prefix indexes and Unicode-aware full-text search with deterministic index/scan selection.

**Blocked by:** 20 — Fixed comparators and transactional single-field indexes.

**Governed by:** [Query Planner Contract](../../ozimdb-mvp/issues/08-query-planner-contract.md), [Index Key Type and Comparator Contract](../../ozimdb-mvp/issues/31-index-key-type-and-comparator-contract.md), [Query API Spike](../../ozimdb-mvp/issues/07-query-api-spike.md).

**Status:** ready-for-agent

**Milestone:** Query/Index

- [ ] Composite definitions require 2..32 distinct ordered-eligible fields and are usable only for a contiguous leading equality prefix plus at most one following range.
- [ ] Full-text indexes accept persisted strings, bind exact TokenizerIds, lowercase with `Locale.ROOT`, split on Unicode non-letter/non-number characters, and support AND-by-default/explicit OR.
- [ ] Planner rules implement AND intersection, complete-OR union, safe double-negation/null-test normalization, contradiction detection, and scan fallback without statistics.
- [ ] Custom-tokenizer mismatch, pending indexes, unsupported composite shapes, `ne`, and general `NOT` safely fall back to scan.
- [ ] Indexed/residual/scan equivalence passes for every predicate, composite prefix, null position, sort direction, and full-text combination.
