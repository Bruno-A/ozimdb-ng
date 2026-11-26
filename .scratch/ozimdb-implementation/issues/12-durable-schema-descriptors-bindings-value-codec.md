# 12: Durable schema descriptors, bindings, and canonical value codec

**What to build:** Schema registration publishes stable class-independent identities and every supported value can be encoded and decoded deterministically through mutation logs and checkpoints.

**Blocked by:** 11 — Qualified Linux Durable Core gate and Smoke evidence.

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [ ] Explicit registration assigns stable ClassIds/FieldIds, immutable versioned descriptors, direct superclass identity, recursive reference targets, adapter identity/version, and enum vocabulary.
- [ ] Durable descriptors, Durable Catalog Bindings, and Runtime Java Bindings remain separate; exact re-registration is idempotent and snapshots pin binding generations.
- [ ] Golden vectors cover every SchemaType, IRValue, scalar/temporal form, nested container, Optional/null case, OID reference, and opaque adapter value.
- [ ] Descriptor/binding/path/object payloads and deterministic checkpoint chunk boundaries round-trip through WAL, checkpoint, raw reconstruction, and reopen.
- [ ] Unknown tags, reserved bytes, trailing data, invalid UTF-8/scalars/temporals/NaN/decimal forms, overflow, excessive nesting, and noncanonical ordering fail all-or-nothing.
- [ ] Binary canonical ordering is proven distinct from query comparator ordering.
