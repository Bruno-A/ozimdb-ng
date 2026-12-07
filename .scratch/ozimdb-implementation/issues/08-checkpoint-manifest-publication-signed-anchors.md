# 08: Non-genesis checkpoint capture, publication policy, and signed anchors

**What to build:** The engine captures and atomically publishes immutable non-genesis checkpoint generations without invalidating readers, and signed mode authenticates every published checkpoint and Manifest.

**Blocked by:** 04 — Version-1 mutation log transactions, segments, and integrity extensions; 05 — Safe database creation, genesis, directory lease, and basic close; 07 — SWMR snapshots, serialized writers, and write overlay.

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] A published checkpoint carries the committed transaction ID, allocator/OID/index high-waters, counts, its ordered content blocks, CRC, SHA-256, and signature envelope, and the `MANIFEST` it publishes binds it exactly.
- [ ] Capture occurs between transaction terminals, freezes state, timestamp, generation, high-water marks, and signer identity, and releases the writer before any file I/O.
- [ ] Content blocks are greedily chunked in canonical order while the complete block length fits `0xFFFFFFFF`, a single oversized entry fails closed rather than being split, and a type with zero entries emits one empty block.
- [ ] Publication follows the required temp-write, force, atomic-move, directory-sync, Manifest-write, force, replace, and directory-sync order without copy or delete fallback.
- [ ] Single-flight publication permits at most one coalesced follow-up; immutable retry, generation gaps, sequence overflow, and conflicting-final behavior are deterministic.
- [ ] Signed non-genesis checkpoint and Manifest vectors pass; the genesis pair is covered by ticket 05.
- [ ] Pinned readers survive publication and later commits replay after the captured checkpoint.

## Comments

- 2026-12-07: Re-scoped during the Durable Core re-plan. The 112-byte header, block framing, trailer SHA-256, Manifest layout, and publication order moved to ticket 05, which needs them to publish genesis before accepting writes. This ticket now owns the non-genesis instance: the capture cut, frozen metadata, single-flight and coalescing policy, retry and conflict rules, signed anchors, and reader survival.
