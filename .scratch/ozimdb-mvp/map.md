# OZimDB MVP Architecture and Delivery Map

Type: wayfinder:map
Status: resolved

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
- [Hydration Spike](issues/06-hydration-spike.md): POJO-shell-first hydration with identity-map-backed record construction preserves shared managed-object references and mixed cycles; API-mediated opens work, while record-only cycles and missing opens fail closed.
- [Query API Spike](issues/07-query-api-spike.md): use inline typed field references, composable predicates, lexicographic null-aware sorting, pagination, and immutable snapshot-bound queries whose `list()` eagerly materializes results independent of later commits.
- [Integrity Format and Keys](issues/09-integrity-format-and-keys.md): database-bound SHA-256 chaining, external immutable Ed25519 key identities, signed checkpoint/manifest anchors, and deterministic full-history verification reports.
- [Offline History Contract](issues/10-offline-history-contract.md): quiescent full-history verification, exact transaction/timestamp targets, canonical class-independent JSON export, and OID-preserving State Restore into a new database identity.
- [Benchmark Workloads](issues/13-benchmark-workloads.md): a deterministic JMH workload catalog, scale and concurrency profiles, per-operation metrics, integrity-mode comparisons, reproducibility contract, and clean-build smoke policy now precede numerical targets.
- [Crash Test Matrix](issues/11-crash-test-matrix.md): the exhaustive fault-boundary, corruption, cross-product, and recovery-assertion matrix is captured as a test-design artifact, with four contract gaps graduated into follow-up decision tickets.
- [Public API and Modules](issues/12-public-api-and-modules.md): the org.ozim.db package surface, acyclic JPMS service bootstrap, exact lifecycle/query/schema/index/integrity/offline signatures, exception model, and 1.x compatibility policy are fixed.
- [Windows Directory Durability Posture](issues/15-windows-directory-durability.md): strict Windows durable open/export/restore is excluded for the MVP with fail-fast behavior; read-only offline verification, reconstruction, and materialization remain allowed without durability claims.
- [Record-Only Cycle Policy](issues/16-record-only-cycle-policy.md): every guaranteed cycle must contain a supported POJO shell; all-record cycles fail atomically at persist/hydration with explicit diagnostics, and two graph/schema follow-ups capture the remaining semantics.
- [Final POJO Field Policy](issues/17-final-pojo-field-policy.md): persisted final POJO fields are rejected at registration; records and non-persisted finals remain supported, with explicit live/offline failure and rebinding rules.
- [Constructor Invariant Policy](issues/18-constructor-invariant-policy.md): exact constructors always run; record normalization and adapter fidelity fail closed after whole-graph validation, POJO guarantees stay shell-first, and no general factory SPI is added.
- [Field Reference Binding](issues/19-field-reference-binding.md): inline accessor identity resolves eagerly to snapshot-pinned ClassId/FieldId metadata with explicit rename, inheritance, classloader, and named-module rules; two follow-ups cover extraction validation and index evolution.
- [Null Predicate Semantics](issues/20-null-predicate-semantics.md): SQL three-valued logic governs comparisons/composition, null operands are rejected, full-text null is UNKNOWN with scan fallback, and indexes require exact residual filtering before pagination.
- [Query Planner Contract](issues/08-query-planner-contract.md): deterministic no-statistics candidate algebra, exact-ClassId roots, null-aware logical indexes, tokenizer-matched full text, OID tie-breaking, residual-before-pagination, and page-only hydration are fixed.
- [Aborted Transaction ID Durability](issues/21-aborted-transaction-id-durability.md): forced TRANSACTION_BEGIN reservations and exactly one durable COMMIT/ABORT preserve every exposed ID across rollback, truncation, repeated crashes, and unknown outcomes.
- [Unknown Outcome and Recovery Protocol](issues/22-unknown-outcome-recovery-protocol.md): terminal handle poison, close/reopen-only recovery, read-only classification, idempotent repair, and a conservative durability-confirmation pass now govern ambiguous durable outcomes.
- [Checkpoint Publication Concurrency and Retry](issues/23-checkpoint-concurrency-and-retry.md): serialized capture with concurrent publication, single-flight coalescing, immutable generation retry, pinned signer/timestamp, close joining, and valid-final provenance are fixed.
- [Database Creation and Close Failure Semantics](issues/24-creation-and-close-failure-semantics.md): bounded directory creation, fail-closed partial genesis, retryable probe residue, idempotent resource-proven close, poisoned checkpoint joining, and precise lifecycle errors are fixed.
- [Graph Traversal and Container Semantics](issues/25-graph-traversal-container-semantics.md): descriptor-driven traversal, OID-based managed identity, structural containers without alias identity, canonical Set/Map encoding, explicit adapter boundaries, and POJO-broken-only cycles are fixed without changing version 1; exact binary value payloads are a blocked follow-up.
- [Schema Hydration Metadata](issues/26-schema-hydration-metadata.md): durable recursive reference targets, registered superclass identity, the durable-descriptor/catalog-binding/runtime-binding split, explicit offline accessor mappings, and capability-only rebind rules are fixed.
- [Transient Annotation and Record Omission](issues/27-transient-annotation-record-omission.md): the public `@Transient` marker, explicit POJO backing-field bindings, fail-closed omission conflicts, exact inheritance semantics, and rejection of record-component omission are fixed.
- [Index Evolution Under Field Removal or Rename](issues/28-index-evolution-field-removal-rename.md): structural IndexId identity, automatic whole-index drops, full target-state rebuilds, pending/unusable fallback, snapshot retention, and durable non-reuse high-water semantics are fixed.
- [Named-Module Accessor Extraction](issues/29-named-module-accessor-extraction.md): Java 17 JPMS capture is proven with callsite opens to the API, safe synthetic/hidden lambda guards, an internal raw-token boundary, and engine-mediated schema normalization.
- [Schema Value Binary Codec and Adapter Metadata](issues/30-schema-value-binary-codec-and-adapter-metadata.md): exact tagged schema/value/index/object payloads, deterministic checkpoint chunking, canonical scalar/temporal forms, durable adapter identity/version, and strict validation are fixed.
- [Index Key Type and Comparator Contract](issues/31-index-key-type-and-comparator-contract.md): fixed ordered-key eligibility, durable equality/order semantics, enum/float/decimal/UUID/temporal rules, composite arity, and codec/comparator separation are fixed.
- [Milestone Acceptance Gates](issues/14-milestone-acceptance-gates.md): six sequential executable gates, clean-build/CI/platform evidence, benchmark baseline policy, failure rules, and the implementation handoff package are fixed.

## Not yet specified

- Numerical performance targets, reference baseline values, and CI regression thresholds after a clean implementation produces three credible Full benchmark bundle runs. This is post-handoff empirical work and does not block the resolved architecture map or implementation start.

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
- History Clone or binary history-prefix cloning; MVP restore is State Restore into a new database identity.
- Restore from exported JSON; JSON is an audit/interchange artifact, not a restore authority.
- Strict Windows durable open, export, and State Restore until a separate qualified NTFS/native effort meets the re-entry criteria in [Windows Directory Durability Posture](issues/15-windows-directory-durability.md); read-only offline audit remains allowed.
- Record-only object-graph cycles until a future safe explicit construction mechanism is introduced; the MVP guarantees only cycles whose every actual directed cycle contains a supported POJO shell.
- Reflective reconstruction of persisted final POJO fields until a future JVM/platform contract proves safe pre-publication writes without `Unsafe`, `--add-opens`, constant-folding hazards, or constructor escape.
- Constructor bypass, alternate-constructor selection, and a general graph-aware object-factory SPI until a future explicit construction contract is introduced.
- Name-based field inference, global binary-name binding caches, arbitrary accessor lambdas, and automatic rebinding of removed Java symbols.
