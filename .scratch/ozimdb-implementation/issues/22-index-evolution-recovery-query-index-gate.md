# 22: Index evolution, recovery rebuild, and Query/Index gate

**What to build:** Indexes evolve safely across schema changes and recovery, while old snapshots keep their pinned plans and unavailable semantics degrade to safe scan fallback.

**Blocked by:** 16 — Compatible schema evolution, renames, and enum changes; 21 — Composite/full-text indexes and deterministic planner.

**Governed by:** [Index Evolution Under Field Removal or Rename](../../ozimdb-mvp/issues/28-index-evolution-field-removal-rename.md), [Unknown Outcome and Recovery Protocol](../../ozimdb-mvp/issues/22-unknown-outcome-recovery-protocol.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Query/Index

- [ ] Pure renames retain IndexId; valid retypes/enum/adapter/migration changes rebuild fully; structurally invalid indexes drop whole without shrinking or name rebinding.
- [ ] Old snapshots/plans retain pinned derived generations; pending/unusable definitions stay internal and use scan only when exact semantics remain evaluable.
- [ ] Recovery rebuilds available indexes from authoritative state; custom-tokenizer/migration-dependent definitions remain pending rather than substituting semantics.
- [ ] Committed IndexIds are never reused; drop/checkpoint/reopen preserve index high-water and aborted definitions may reuse provisional IDs.
- [ ] Query/index example passes; benchmark Smoke covers query, index, and rebuild families; crash/schema regression proves aborted index changes never survive.
- [ ] Clean acceptance reruns Foundation, Durable Core, and Graph/Schema and retains the Query/Index evidence bundle.
