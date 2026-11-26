# 04: Version-1 WAL transactions, segments, and integrity extensions

**What to build:** The storage engine durably reserves, commits, or aborts transactions using deterministic version-1 records, segmented logs, and all three integrity modes.

**Blocked by:** 03 — Foundation bootstrap, module policy, and acceptance baseline.

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Segment headers, framed records, PV1 payloads, CRC32C, strict UTF-8, bounded lengths, reserved fields, and unknown-record rules match the storage contract.
- [ ] A forced `TRANSACTION_BEGIN` precedes exposure of a transaction ID, and exactly one forced `COMMIT` or `ABORT` terminates every reservation.
- [ ] Commit count/digest, canonical metadata/object ordering, empty-commit ABORT, and commit-before-publication ordering are enforced.
- [ ] Exact-fit rotation, oversized records, spanning transactions, sealed-segment immutability, and new-segment force/directory-sync ordering work.
- [ ] `NONE`, `HASH_CHAIN`, and `SIGNED_HASH_CHAIN` commit extensions pass known vectors; ABORT never advances the chain.
- [ ] Transaction high-water advances on durable BEGIN; aborted IDs are never reused and committed OIDs are never recycled.
