# 25: OID-preserving State Restore

**What to build:** Operators can restore a verified historical state into an isolated destination with preserved OIDs/catalogs but a new database identity and history.

**Blocked by:** 22 — Index evolution, recovery rebuild, and Query/Index gate; 23 — Full-history integrity verification and key trust; 24 — Offline targets, reconstruction, export, and materialization.

**Governed by:** [Offline History Contract](../../ozimdb-mvp/issues/10-offline-history-contract.md), [Schema Compatibility Matrix](../../ozimdb-mvp/issues/05-schema-compatibility-matrix.md), [Database Creation and Close Failure Semantics](../../ozimdb-mvp/issues/24-creation-and-close-failure-semantics.md).

**Status:** ready-for-agent

**Milestone:** History/Audit

- [ ] Source/destination validation rejects symlinks, missing parents, nonempty destinations, aliasing, and containment; restore stages on the same filesystem and publishes atomically.
- [ ] Restore publishes empty genesis followed by one atomic initial import transaction; source transaction IDs, signatures, and chain head are not transplanted.
- [ ] Live OIDs, OID high-water, complete schema/index catalogs, Migration Paths, and target-visible index high-water are preserved.
- [ ] Available indexes rebuild; custom-tokenizer or migration-dependent definitions remain pending; exported JSON is never a restore authority.
- [ ] Integrity-mode override and signed-target configuration are explicit; failures leave no partial destination or staging publication.
