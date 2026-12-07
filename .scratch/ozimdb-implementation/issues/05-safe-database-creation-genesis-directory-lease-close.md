# 05: Safe database creation, genesis, directory lease, and basic close

**What to build:** An application can safely create or reopen a local database directory, exclude competing owners, obtain a durable empty database through a published genesis checkpoint and initial Manifest, and close it without deleting `LOCK`.

**Blocked by:** 03 — Foundation bootstrap, module policy, and acceptance baseline; 04 — Version-1 mutation log transactions, segments, and integrity extensions.

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Path classification handles absent final directory, missing parent, empty/nonempty directory, unrelated files, non-directory, final symlink, symlinked ancestor, and valid existing database as specified.
- [ ] Creation synchronizes the parent, acquires the in-process fair lock and dedicated OS lease, probes durability under lease, and publishes durable genesis before returning.
- [ ] The genesis checkpoint is exactly the 112-byte version-1 header plus one zero-entry schema, index, and object block, the trailer SHA-256, and the mode-correct signature at transaction `0`.
- [ ] The initial `MANIFEST` is exactly the 152-byte version-1 layout, its header CRC covers the fixed fields through `chain_head`, and it binds that checkpoint by sequence, length, SHA-256, transaction ID, and chain head, with the mode-correct chain head and signature.
- [ ] Checkpoint and Manifest publication uses same-directory temporaries, force before the atomic move, atomic replacement of `MANIFEST`, and a directory sync after each rename, with no copy or delete fallback.
- [ ] Partial genesis fails closed; retry is allowed only for empty or recognized probe/`LOCK` residue.
- [ ] Basic close is idempotent, releases proven resources, retains `LOCK`, and reports `CLOSE_FAILED` when cleanup cannot be proven.
- [ ] Windows strict open fails before all filesystem side effects.

## Comments

- 2026-12-07: Scope amended during the Durable Core re-plan. The storage contract requires creation to publish a genesis checkpoint and an initial Manifest before accepting writes, and the crash matrix already splits that (CR-04…CR-07) from non-genesis checkpoint publication (CP-01…CP-12). This ticket owns the genesis instance of both envelopes and the publication order; ticket 08 now owns non-genesis capture and publication policy.

