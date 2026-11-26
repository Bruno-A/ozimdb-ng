# Public API and Modules

Type: grilling
Status: resolved
Blocked by: 02, 07, 09

## Question

What exact public package and JPMS module surface should define `Database`, `Session`, transaction types, OIDs, query builders, configuration, schema registration, indexes, adapters, integrity providers, exceptions, API-mediated module opening, SecurityManager policy, and representative usage examples?

## Answer

Accepted by Bruno on 2026-11-25.

The exact public contract is [OZimDB Public API and JPMS Contract](../../../docs/api/public-api-contract.md).

Key decisions:

- Public root package is `org.ozim.db`; `ozimdb.api` exports the core, config, query, schema, adapter, index, integrity, history, and exception packages.
- `ozimdb.api` requires only `java.base`. A single internal `EngineProvider` service is loaded explicitly; the non-exporting `ozimdb` aggregate resolves API plus engine for consumers. User extension points never use implicit service discovery.
- Hidden implementation modules are `ozimdb.internal.engine`, `.schema`, `.storage`, `.query`, `.history`, and `.crypto`; CLI and test-support remain separate.
- Public 1.x APIs guarantee source and binary compatibility within minor releases, with default-method/new-interface evolution and a separate CLI compatibility contract.
- Capabilities are interfaces; identifiers, descriptors, results, reports, and configuration are immutable values; builders are immutable.
- `Database`, `Session`, read/write transactions, explicit graph mutation, transactional schema/index registries, typed queries, adapters, Upcasters, integrity providers, and offline history now have exact public signatures.
- Inline query fields use serializable `FieldAccessor<T,V>` so method references can bind to schema metadata without strings or `Unsafe`.
- Schemas, Migration Paths/Upcasters, and indexes are transactional runtime catalogs. `DatabaseBuilder` contains only cross-cutting configuration.
- Schema and IR models are closed immutable hierarchies; adapter, tokenizer, index, integrity, and report SPIs have explicit identities and validation.
- API-mediated module opening is an immutable per-database policy, validated at schema registration, with `MODULE_NOT_OPEN` diagnostics and documented JVM-global `Module.addOpens` effects.
- No SecurityManager compatibility guarantee or deprecated SecurityManager API use is made.
- Every public package requires `package-info.java`; compile-tested examples cover CRUD, query/index, schema evolution, supported cycles, signed integrity, offline history, and modular opening.

Public API compatibility across minor releases is resolved. Behavioral tickets are now resolved and remain authoritative for query binding/planning/null semantics, graph hydration, durability/recovery lifecycle, codecs/comparators, named-module extraction, and Windows qualification.
