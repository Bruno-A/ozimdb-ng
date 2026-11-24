# OZimDB MVP Architecture and Delivery Map

Type: wayfinder:map
Status: open

## Destination

A decision-complete architecture and implementation roadmap for a modern embedded Java 17+ object database, ready for implementation handoff.

## Notes

- Domain: embedded, single-JVM object database with SWMR transactions, schema evolution, indexing, durable history, and cryptographic auditability.
- Implementation specification: [OZimDB MVP specification](spec.md).
- Vocabulary: [GLOSSARY.md](../../GLOSSARY.md).
- Architectural decisions: [docs/adr](../../docs/adr).
- Consult the `grilling`, `domain-modeling`, `research`, `prototype`, and `diagnosing-bugs` skills as the tickets require.
- Standing preferences: reliability before optimization; Java 17 and JPMS without unsafe internals; minimal dependencies; work directly on `main` unless a research branch is required.
- Tracker: local markdown. Refer to tickets by title, not bare number.

## Decisions so far

- [JDK Crypto Primitives](issues/03-jdk-crypto-primitives.md): stock JDK 17 supports CRC32C, SHA-256, and Ed25519; portable records must persist algorithm IDs and raw values, not provider details.
- [JPMS Reflection Hydration](issues/02-jpms-reflection-hydration.md): use canonical-constructor reflection for records and no-arg construction plus field writes for POJOs, with qualified `opens` delegated through the API module.
- [Java 17 Durability Semantics](issues/01-java17-durability-semantics.md): durable commits require file forces plus namespace barriers, fail-closed platform capabilities, and explicit policies for Windows, torn tails, and aborted spanning transactions.
- [Storage Format Contract](issues/04-storage-format-contract.md): version 1 fixes deterministic framing, commit and abort semantics, checkpoint and manifest layouts, strict corruption rules, and controlled additive evolution.
- [Schema Compatibility Matrix](issues/05-schema-compatibility-matrix.md): explicit stable identities and immutable versions govern a conservative compatibility matrix, with pure Upcasters composed through deterministic Migration Paths and fail-closed lazy hydration.
- [Hydration Spike](issues/06-hydration-spike.md): POJO-shell-first hydration with identity-map-backed record construction preserves shared references and mixed cycles; API-mediated opens work, while record-only cycles and missing opens fail closed.
- [Query API Spike](issues/07-query-api-spike.md): use inline typed field references, composable predicates, lexicographic null-aware sorting, pagination, and immutable snapshot-bound queries whose `list()` eagerly materializes results independent of later commits.
- [Integrity Format and Keys](issues/09-integrity-format-and-keys.md): database-bound SHA-256 chaining, external immutable Ed25519 key identities, signed checkpoint/manifest anchors, and deterministic full-history verification reports.

## Not yet specified

- What public API compatibility guarantees should apply across minor releases.

## Out of scope

- Client-server or network access.
- Concurrent multi-process writers.
- SQL or text query language.
- Distributed replication.
- Encryption at rest.
- Unique constraints.
- Datasets larger than JVM heap.
- Automatic signing-key rotation.
- Destructive mutation-log compaction.
- Arbitrary immutable-class construction beyond records and accessible no-arg POJOs.
- Phrase search, prefix search, stemming, and accent folding.
- Java native serialization.
