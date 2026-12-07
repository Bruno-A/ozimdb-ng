# 09: Recovery, crash-tail repair, poison, and close failure semantics

**What to build:** Reopen reconciles ambiguous outcomes safely, repairs only eligible crash tails, preserves committed prefixes and IDs, and refuses writes until durability is confirmed.

**Blocked by:** 04 — Version-1 mutation log transactions, segments, and integrity extensions; 05 — Safe database creation, genesis, directory lease, and basic close; 07 — SWMR snapshots, serialized writers, and write overlay; 08 — Non-genesis checkpoint capture, publication policy, and signed anchors.

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Open performs read-only classification, eligible truncate/force/recovery-ABORT repair, and the full durability-confirmation pass before activation.
- [ ] Short incomplete final uncommitted frames are repairable; full-length bad-CRC records, interior unterminated transactions, gaps, duplicates, and bad links are fatal.
- [ ] Ambiguous durable outcomes poison the handle while existing snapshots/read-only inspection remain usable and new/state-changing work fails.
- [ ] Poisoned close performs no durable write and leaves reconciliation to reopen; active transactions and checkpoint work block resource release.
- [ ] Close-time ABORT failures, failed-open cleanup, concurrent/idempotent close, cleanup retry, and `CLOSE_FAILED` match the lifecycle contract.
- [ ] Recovery derives transaction/OID/index high-waters correctly and never duplicates terminals or reuses consumed IDs.
