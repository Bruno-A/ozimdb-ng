# 12: Durable schema descriptors, bindings, and canonical value codec

**What to build:** Schema registration publishes stable class-independent identities and every supported value can be encoded and decoded deterministically through mutation logs and checkpoints.

**Blocked by:** 11 — Qualified Linux Durable Core gate and Smoke evidence.

**Governed by:** [Schema Value Binary Codec and Adapter Metadata](../../ozimdb-mvp/issues/30-schema-value-binary-codec-and-adapter-metadata.md), [Schema Hydration Metadata](../../ozimdb-mvp/issues/26-schema-hydration-metadata.md), [Schema Compatibility Matrix](../../ozimdb-mvp/issues/05-schema-compatibility-matrix.md).

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [ ] Explicit registration assigns stable ClassIds/FieldIds, immutable versioned descriptors, direct superclass identity, recursive reference targets, adapter identity/version, and enum vocabulary.
- [ ] Durable descriptors, Durable Catalog Bindings, and Runtime Java Bindings remain separate; exact re-registration is idempotent and snapshots pin binding generations.
- [ ] Golden vectors cover every SchemaType, IRValue, scalar/temporal form, nested container, Optional/null case, OID reference, and opaque adapter value.
- [ ] Descriptor/binding/path/object payloads and deterministic checkpoint chunk boundaries round-trip through the mutation log, checkpoint, raw reconstruction, and reopen.
- [ ] Unknown tags, reserved bytes, trailing data, invalid UTF-8/scalars/temporals/NaN/decimal forms, overflow, excessive nesting, and noncanonical ordering fail all-or-nothing.
- [ ] Binary canonical ordering is proven distinct from query comparator ordering.
- [ ] The scalar subset split into ticket 12a stays byte-identical: this ticket extends the value grammar and the catalog metadata without redefining a scalar tag, payload prefix, or ordering rule.

## Comments

- 2026-12-07: The scalar slice was split into ticket 12a during the Durable Core re-plan, because ticket 06 cannot write a descriptor or object body without it and this ticket starts only after the Durable Core gate. This ticket keeps the temporal, container, Optional, OID-reference, opaque-adapter, catalog-binding, and migration-path work, and must extend 12a's encodings without changing them. It re-covers the scalar vectors as part of the complete catalogue, because this milestone's gate requires every SchemaType and IRValue vector; that overlap is deliberate, and byte identity with 12a is asserted rather than re-derived.
