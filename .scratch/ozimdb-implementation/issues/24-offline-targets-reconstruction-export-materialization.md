# 24: Offline targets, reconstruction, export, and materialization

**What to build:** Auditors can open a quiescent source read-only, inspect exact transaction/timestamp states, export deterministic class-independent JSON, and optionally materialize Java graphs.

**Blocked by:** 17 — Migration paths, Upcasters, and Graph/Schema gate; 23 — Full-history integrity verification and key trust.

**Governed by:** [Offline History Contract](../../ozimdb-mvp/issues/10-offline-history-contract.md), [Integrity Format and Keys](../../ozimdb-mvp/issues/09-integrity-format-and-keys.md), [Schema Hydration Metadata](../../ozimdb-mvp/issues/26-schema-hydration-metadata.md).

**Status:** ready-for-agent

**Milestone:** History/Audit

- [ ] `OfflineHistory.open` acquires the source lease, rejects `SOURCE_BUSY`, performs full verification, and never modifies source files or appends recovery ABORTs.
- [ ] Transaction and timestamp targets resolve exactly, including genesis, before/between/after commits, aborted targets, and non-monotonic clocks.
- [ ] Reconstruction selects the newest eligible valid final checkpoint at or before the target; defective eligible checkpoints fail rather than falling back.
- [ ] Raw reconstruction preserves original schema versions, typed values, OIDs, catalogs, and high-water without loading domain classes/adapters/Upcasters/tokenizers.
- [ ] Export uses fixed-order canonical UTF-8 JSON, rejects existing output, publishes atomically, and leaves no partial document.
- [ ] Materialization uses explicit bindings/adapters/Upcasters/module policy, preserves identity/cycles, and is all-or-nothing on missing capability or constructor failure.
