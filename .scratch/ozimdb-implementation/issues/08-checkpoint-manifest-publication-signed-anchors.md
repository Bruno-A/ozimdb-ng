# 08: Checkpoint/Manifest publication and signed anchors

**What to build:** The engine captures and atomically publishes immutable checkpoints without invalidating readers, and signed mode authenticates both checkpoint and Manifest.

**Blocked by:** 04 — Version-1 WAL transactions, segments, and integrity extensions; 07 — SWMR snapshots, serialized writers, and write overlay.

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Checkpoint header is exactly 112 bytes and includes committed transaction ID, allocator/OID/index high-waters, counts, CRC, blocks, SHA-256, and signature envelope.
- [ ] Capture occurs between transaction terminals, freezes state/timestamp/sequence/signer, and releases the writer before file I/O.
- [ ] Publication follows the required temp-write, force, atomic-move, directory-sync, Manifest-write, force, replace, and directory-sync order without copy/delete fallback.
- [ ] Single-flight publication permits at most one coalesced follow-up; immutable retry, gaps, overflow, and conflicting-final behavior are deterministic.
- [ ] Signed genesis/checkpoint/Manifest vectors pass; pinned readers survive publication and later commits replay after the captured checkpoint.
