# 23: Full-history integrity verification and key trust

**What to build:** Auditors can verify complete mutation history, detect the first invalid artifact precisely, and authenticate signed history using externally trusted keys.

**Blocked by:** 22 — Index evolution, recovery rebuild, and Query/Index gate.

**Status:** ready-for-agent

**Milestone:** History/Audit

- [ ] Full-history verification covers all segments, transactions, checkpoints, Manifests, chain links, signatures, counts, high-waters, and recoverable-tail warnings in deterministic order.
- [ ] Known SHA-256 and pure Ed25519 vectors, domain separation, canonical preimages, key IDs, fingerprints, and signature placement pass.
- [ ] Signed genesis/checkpoint/Manifest anchors verify; tampering, key substitution, KeyId reuse, missing signatures, and untrusted keys localize the first failure.
- [ ] `NONE`/`HASH_CHAIN` report `NOT_PROVIDED`; valid signed history reports `VERIFIED`; environmental/configuration failures report `UNVERIFIABLE`.
- [ ] Missing crypto capability or invalid signed configuration fails closed without downgrade; private keys never enter the database directory.
