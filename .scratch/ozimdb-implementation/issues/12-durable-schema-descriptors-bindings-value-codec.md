# 12: Durable schema descriptors, bindings, and canonical value codec

**What to build:** Schema registration publishes stable class-independent identities and every supported value can be encoded and decoded deterministically through mutation logs and checkpoints.

**Blocked by:** 11 — Qualified Linux Durable Core gate and Smoke evidence.

**Governed by:** [Schema Value Binary Codec and Adapter Metadata](../../ozimdb-mvp/issues/30-schema-value-binary-codec-and-adapter-metadata.md), [Schema Hydration Metadata](../../ozimdb-mvp/issues/26-schema-hydration-metadata.md), [Schema Compatibility Matrix](../../ozimdb-mvp/issues/05-schema-compatibility-matrix.md).

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [x] Explicit registration assigns stable ClassIds/FieldIds, immutable versioned descriptors, direct superclass identity, recursive reference targets, adapter identity/version, and enum vocabulary.
- [x] Durable descriptors, Durable Catalog Bindings, and Runtime Java Bindings remain separate; exact re-registration is idempotent and snapshots pin binding generations.
- [x] Golden vectors cover every SchemaType, IRValue, scalar/temporal form, nested container, Optional/null case, OID reference, and opaque adapter value.
- [x] Descriptor/binding/path/object payloads and deterministic checkpoint chunk boundaries round-trip through the mutation log, checkpoint, raw reconstruction, and reopen.
- [x] Unknown tags, reserved bytes, trailing data, invalid UTF-8/scalars/temporals/NaN/decimal forms, overflow, excessive nesting, and noncanonical ordering fail all-or-nothing.
- [x] Binary canonical ordering is proven distinct from query comparator ordering.
- [x] The scalar subset split into ticket 12a stays byte-identical: this ticket extends the value grammar and the catalog metadata without redefining a scalar tag, payload prefix, or ordering rule.

## Comments

- 2026-12-07: The scalar slice was split into ticket 12a during the Durable Core re-plan, because ticket 06 cannot write a descriptor or object body without it and this ticket starts only after the Durable Core gate. This ticket keeps the temporal, container, Optional, OID-reference, opaque-adapter, catalog-binding, and migration-path work, and must extend 12a's encodings without changing them. It re-covers the scalar vectors as part of the complete catalogue, because this milestone's gate requires every SchemaType and IRValue vector; that overlap is deliberate, and byte identity with 12a is asserted rather than re-derived.

- 2026-12-13: Implemented the full version-1 grammar and catalog state. The codec (`org.ozim.db.internal.schema.codec`) now owns recursive schema types, every IR value form including temporals, canonical containers, Optional, OID references, and opaque values, plus `SCHEMA_DEFINE` descriptor/binding/migration-path bodies and checkpoint path entries; the scalar leaves moved to `ScalarLeafCodec` with byte-identical encodings, the taxonomy drops `OUTSIDE_SCALAR_GRAMMAR` and adds `NESTING_TOO_DEEP` (256). `DatabaseState` carries durable catalog bindings and migration paths, log replay applies schema changes atomically and revalidates superclass/reference/binding resolution per transaction, and checkpoint publication writes bindings from committed state with path entries after bindings. Registration (`SchemaRuntime`, replacing `ScalarSchemaRuntime`) assigns stable identities, resolves recursive generic types and adapter static contracts, flattens application-superclass fields, and graph capture/hydration persist containers, shared and cyclic references, temporals, and adapters through the real engine. Foundation addendum §9.5 records the contract amendments, including the zone-ID tzdb narrowing and the checkpoint binding-name relaxation. Deferred with explicit rejections: records (13), cycle policy/delete integrity/session attachment ownership (14), omission/final/constructor fidelity (15), renames/evolution and binding-only emission (16), migration execution (17).

- 2026-12-13: `./gradlew clean acceptance` passes with 439 tests and `./gradlew checkApiCompatibility` reports no additions (part of the acceptance gate). Deviation from the closing checklist: `./gradlew qualifiedAcceptance` fails on the revision pin alone — the 369 qualified trials are recorded at `5695b68` and any later revision is unevidenced by design (CODING_STANDARDS binds long evidence runs to one committed revision); rerunning the rig at the closing revision is a separate operator run (see ticket 29), so the Durable Core qualification is not re-claimed at this revision.

- 2026-12-13: Evidence table. Every ticked requirement names the suite that proves it; the guardrail is `TicketEvidenceAcceptanceTest`.

| Requirement | Evidence |
| --- | --- |
| Explicit registration assigns stable ClassIds/FieldIds, immutable versioned descriptors, direct superclass identity, recursive reference targets, adapter identity/version, and enum vocabulary. | `GraphSchemaAcceptanceTest`, `SchemaDefinePayloadAcceptanceTest` |
| Durable descriptors, Durable Catalog Bindings, and Runtime Java Bindings remain separate; exact re-registration is idempotent and snapshots pin binding generations. | `GraphSchemaAcceptanceTest`, `CatalogPayloadLogRoundTripAcceptanceTest`, `ScalarGraphTracerAcceptanceTest` |
| Golden vectors cover every SchemaType, IRValue, scalar/temporal form, nested container, Optional/null case, OID reference, and opaque adapter value. | `SchemaTypeScalarVectorAcceptanceTest`, `ScalarValueVectorAcceptanceTest` |
| Descriptor/binding/path/object payloads and deterministic checkpoint chunk boundaries round-trip through the mutation log, checkpoint, raw reconstruction, and reopen. | `CatalogPayloadLogRoundTripAcceptanceTest`, `ScalarObjectLogRoundTripAcceptanceTest`, `ObjectPayloadAcceptanceTest`, `SchemaDefinePayloadAcceptanceTest`, `CheckpointChunkingAcceptanceTest`, `CheckpointGenerationAcceptanceTest`, `CheckpointPublicationAcceptanceTest`, `GraphSchemaAcceptanceTest` |
| Unknown tags, reserved bytes, trailing data, invalid UTF-8/scalars/temporals/NaN/decimal forms, overflow, excessive nesting, and noncanonical ordering fail all-or-nothing. | `ScalarValueVectorAcceptanceTest`, `SchemaTypeScalarVectorAcceptanceTest`, `SchemaDefinePayloadAcceptanceTest`, `ObjectPayloadAcceptanceTest` |
| Binary canonical ordering is proven distinct from query comparator ordering. | `ScalarValueVectorAcceptanceTest` |
| The scalar subset split into ticket 12a stays byte-identical: this ticket extends the value grammar and the catalog metadata without redefining a scalar tag, payload prefix, or ordering rule. | `ScalarValueVectorAcceptanceTest`, `SchemaTypeScalarVectorAcceptanceTest`, `ScalarObjectLogRoundTripAcceptanceTest`, `GraphSchemaAcceptanceTest` |
