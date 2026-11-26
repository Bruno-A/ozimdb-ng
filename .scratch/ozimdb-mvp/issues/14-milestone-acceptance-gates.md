# Milestone Acceptance Gates

Type: grilling
Status: resolved
Blocked by: 04, 05, 06, 08, 09, 10, 11, 12, 13, 15, 16, 17, 18, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31

## Question

What exact acceptance criteria, dependency order, and handoff artifacts should define the foundation, durable core, graph/schema, query/index, history/audit, and hardening milestones, including the final clean-build definition of done?

## Answer

Accepted by Bruno on 2026-11-26.

### Gate rules

Implementation proceeds through six sequential milestones:

```text
Foundation → Durable Core → Graph/Schema → Query/Index → History/Audit → Hardening
```

- A milestone starts only after the prior gate is accepted.
- Every gate reruns all prior acceptance suites from a clean build.
- Work may be developed in parallel inside a milestone, but no later gate is claimed until the current gate's evidence is complete.
- Every required test executes; required cases may not be silently skipped, sampled down, marked expected-failure, or converted to warnings.
- Evidence is retained against a committed Git revision and environment manifest.
- A gate is accepted by the release maintainer only when every required item below passes.

### Foundation

Entry: the architecture decision set and this acceptance contract are resolved.

Exit evidence:

- Gradle Kotlin DSL skeleton with committed wrapper, pinned versions, Java 17 `--release 17`, and dependency verification.
- Exact API/JPMS module graph, exports, qualified exports, `uses`/`provides`, non-exporting aggregate, and sole `EngineProvider` bootstrap.
- Public API signatures, sealed hierarchies, immutable values/builders, identifiers, exceptions, and closed enums match the accepted contract.
- Every public package has required `package-info.java` documentation.
- API compatibility baseline and machine-readable module/API manifest are established.
- Test-support fixtures and the narrow durable-storage fault seam compile without leaking into public API.
- Benchmark source set compiles with JMH isolated as a benchmark-only dependency; JUnit 5 remains the only mandatory third-party dependency.
- Examples source set compiles; behavioral examples run when their milestone lands.
- Configuration/null/duration/duplicate-ID validation and immutable-builder tests pass.
- JPMS tests prove no `Unsafe`, `--add-opens`, second service bootstrap, or unintended exports.
- Windows preflight tests prove strict durable open fails before filesystem side effects once the open path exists.
- Canonical `./gradlew clean acceptance` command is established and passes.

### Durable Core

Entry: Foundation accepted.

Exit evidence:

- Creation, directory lease, lifecycle, close, poison, and recovery behavior is implemented.
- Version-1 framing, segment headers, mutation envelope, BEGIN/COMMIT/ABORT, checkpoint 112-byte header/blocks/trailer, Manifest, CRC32C, SHA-256, chain, and signature vectors pass.
- SWMR snapshots, fair serialized writer, private Write Overlay, durable BEGIN, exactly one terminal, deterministic net mutations, and commit-before-publication pass.
- Full applicable deterministic crash matrix passes in every required Integrity Mode and transaction/segment/checkpoint/reader/lease dimension.
- Subprocess lease tests pass: contention, timeout, interruption, same-JVM overlap, process death, stale `LOCK`, and reacquisition.
- Unknown-outcome, tail repair, durability confirmation, high-water, and no-aborted-state assertions pass.
- Creation/close suites cover path classification, parent sync, under-lease probe, partial genesis, active-transaction refusal, checkpoint joining, concurrent/idempotent close, failed-open cleanup, and `CLOSE_FAILED`.
- Benchmark Smoke covers transaction, recovery, checkpoint, storage, and available graph-write families.
- Qualified Linux strict-local evidence and Windows fail-fast/no-side-effect tests pass.

### Graph/Schema

Entry: Durable Core accepted.

Exit evidence:

- Public `persist`, `get`, `update`, and `delete` work end-to-end through the accepted API.
- Schema registration, stable IDs, immutable descriptors, Durable Catalog Bindings, Runtime Java Bindings, reference targets, superclass identity, and snapshot pinning pass.
- Record/POJO hydration, exact backing-field/accessor binding, named-module capture, classloader/module isolation, adapters, graph identity, structural containers, supported cycles, deletion integrity, and all-or-nothing failure pass.
- `@Transient`, Java transient, static/synthetic exclusions, strict record-component persistence, final-POJO-field rejection, constructor fidelity, and adapter fidelity pass.
- Schema addition/removal/rename/widening/enum/adapter/hierarchy evolution, Migration Paths, post-Upcaster validation, and missing-class/adapter/Upcaster behavior pass.
- Golden vectors cover every SchemaType, IRValue, temporal/scalar boundary, nested container, Optional/null case, opaque value, descriptor/binding/path/object payload, and checkpoint chunk boundary.
- JPMS hydration/opening tests pass without unsafe or JVM opening workarounds.
- CRUD, schema-evolution, and supported-cycle examples compile and pass.
- Benchmark Smoke covers graph persistence/hydration and schema registration/evolution.
- Durable-core crash/concurrency regression reruns, including aborted schema transactions.

### Query/Index

Entry: Graph/Schema accepted.

Exit evidence:

- FieldRef binding, named-module callsite opens, reusable immutable references, eager failure, and exact registered-class resolution pass.
- Complete 3VL truth tables, null operand/field behavior, `ne` versus `NOT(eq)`, and full-text null/zero-token rules pass.
- Deterministic no-statistics planner, exact-ClassId roots, candidate algebra, duplicate indexes, custom tokenizer matching, staged catalogs, and internal plan inspection pass.
- Fixed comparator vectors cover every eligible/ineligible type, NaN/signed zero, BigDecimal scale, UUID high bits, byte arrays, Unicode/enum order, temporal offsets, and composite arity/duplicates.
- Single/composite/full-text indexes, transactional maintenance, whole-index drop/rebuild/pending behavior, old snapshot retention, IndexId non-reuse/high-water, recovery rebuild, and offline/restore behavior pass.
- Indexed/residual/scan equivalence passes for every supported predicate, composite prefix, sort direction, null ordering, and full-text combination.
- Residual-before-pagination, implicit `Oid ASC`, page-only hydration, `limit(0)`, and no-partial-list behavior pass.
- Query/index example compiles and passes.
- Benchmark Smoke covers query, index, and index-rebuild families.
- Crash/schema regression proves aborted index changes never survive.

### History/Audit

Entry: Durable Core, Graph/Schema, and Query/Index accepted.

Exit evidence:

- All integrity modes pass known SHA-256/Ed25519 vectors, canonical preimages, key identity/fingerprint checks, signed genesis/checkpoint/Manifest, tamper localization, and verification report ordering.
- Offline source-busy behavior, full-history verification, exact transaction/timestamp resolution, non-monotonic clocks, eligible checkpoint selection, class-independent reconstruction, and all-or-nothing materialization pass.
- Deterministic Export Document golden files, fixed field order, typed values, existing-output rejection, and atomic no-partial publication pass.
- State Restore passes source/destination safety, staging/atomic publication, new database identity/history, OID/index high-water preservation, target-visible catalogs, available-index rebuild, pending definitions, and JSON non-authority.
- CLI routing, stdout/stderr discipline, reports, and exit codes pass.
- Windows read-only open/verify/reconstruct/materialize tests pass; export/restore fail before side effects with `DurabilityException` / `DURABILITY_UNSUPPORTED`.
- Signed-integrity and offline-history examples compile and pass.
- Benchmark Smoke covers recovery and Offline History families.

### Hardening

Entry: all prior milestones accepted.

Exit evidence:

- Full integrated deterministic crash matrix passes from a clean build in every required Integrity Mode.
- Subprocess lease, concurrency, schema, query/index, offline, crypto, and CLI suites pass.
- Resource-limit, overflow, hostile-input, nesting, allocation, and deterministic fuzz suites pass without partial publication.
- All seven compile-tested examples pass.
- Public API compatibility report passes against the Foundation baseline.
- Public package docs, platform support, known limitations, GLOSSARY, ADRs, and specification are consistent.
- Release packaging and artifact reproducibility checks pass.
- Benchmark Smoke passes from clean build.
- Full benchmark bundle succeeds and three independent baseline runs are retained.
- Every claimed strict-local platform/filesystem/device has separate qualified real-storage evidence.
- Windows exclusions and read-only exception are implemented, tested, and documented.
- Final evidence bundle and traceability ledger are complete.

### Acceptance tasks and CI

Foundation establishes these root tasks/commands:

```bash
./gradlew clean acceptance
./gradlew qualifiedAcceptance
./gradlew benchmarkFull
```

- `acceptance` runs all local deterministic unit, integration, conformance, crash, subprocess, JPMS, CLI, example, API-compatibility, and benchmark Smoke checks.
- `qualifiedAcceptance` runs the separate real-platform qualification suite on each claimed host/profile.
- `benchmarkFull` runs the curated Full benchmark bundle and retains raw JMH output/manifests.

CI policy:

- Pull requests run `./gradlew clean acceptance`.
- Release candidates add `./gradlew qualifiedAcceptance` on every claimed platform and three independent `./gradlew benchmarkFull` runs.
- Full measured benchmarks are not repeated on every ordinary CI build.
- Quick benchmarks are optional development/release diagnostics, not gates.

### Clean build definition

A clean build is a reproducible execution from fixed source and toolchain, not merely deletion of `build/`.

Required conditions:

- Committed Git revision and clean working tree.
- Committed Gradle wrapper, pinned Gradle version, exact JDK 17 patch/vendor, and verified dependency checksums/locks.
- Java 17 `--release 17`; recorded JVM flags, heap/GC, OS, CPU, filesystem, and Durability Profile.
- No reused project build outputs, stale reports, prior database directories, IDE state, or developer-local configuration.
- Fresh deterministic fixtures and isolated temporary storage.
- All API/internal/CLI/test-support/test/example/benchmark sources compile.
- Required tests actually execute; no up-to-date skipping or silent platform omission.
- No `Unsafe`, deprecated JVM internals, or `--add-opens`.
- Machine-readable test results, crash coverage ledger, API report, benchmark Smoke output, environment manifest, Git commit, and unsupported-platform list are retained.

The current repository has no implementation or executable evidence; no milestone is currently accepted.

### Platform qualification

The MVP strict-local claim is limited to Linux x86-64 with an exact pinned OpenJDK 17 patch and at least one explicitly named qualified local filesystem/device profile.

Before making a claim, the evidence manifest records runtime patch, filesystem, device, mount options, Durability Profile, and host configuration. For each claimed profile:

- Every applicable real-platform matrix cell passes.
- Each applicable cell has at least three independent real power-loss or qualified VM-snapshot trials.
- A killed JVM is not accepted as power-loss evidence.
- Deterministic fault injection and real-platform qualification are separate and neither substitutes for the other.
- tmpfs, network filesystems, removable storage, and unqualified virtual storage carry no strict durability claim.

Windows remains outside strict durable open/export/restore. Windows CI compiles and runs API, schema, query, crypto, and read-only offline tests; storage-open/export/restore tests prove fail-fast and no filesystem side effects.

### Benchmark and numerical-target policy

- Clean acceptance runs benchmark Smoke with no performance assertion.
- Quick is optional; Full is an explicit release/baseline command.
- A reference baseline requires three independent Full-bundle runs on the same host/configuration, varying and recording scenario and Integrity Mode order.
- Raw JMH output, environment manifest, commit, harness version, fixture seed/digests, parameters, and logical correctness digests are retained.
- Numerical targets, baseline values, and CI regression thresholds remain post-handoff empirical work. They require a separate decision after credible measurements.
- Slowness alone never fails a gate before those thresholds exist. Harness, capability, fixture/setup, and correctness-digest failures always fail.

### Failure policy

Any required behavioral, crash, concurrency, schema, query/index, offline, integrity, API-compatibility, example, benchmark-harness, fixture, capability, or correctness failure blocks the gate.

Unsupported required platforms block the corresponding claim; they are not counted as passes. Windows exclusions are explicit scope, not Windows durability evidence. No fallback copying/deletion, silent corruption repair, partial Current State, prohibited ID reuse, or `LOCK` deletion is acceptable.

### Handoff package

The decision-complete handoff consists of:

- Resolved map and all resolved decision tickets.
- Consolidated specification and public API contract.
- ADR series and GLOSSARY.
- Normative crash matrix and benchmark catalog.
- Platform support matrix and Windows posture.
- Requirement-to-evidence traceability ledger and evidence templates.
- Canonical build/acceptance commands and module/API baseline.
- Research/prototype branch and commit provenance.
- Known limitations and deferred empirical performance work.
- `docs/delivery/implementation-handoff.md` as the pointer-based implementation entry point.

Implementation execution tickets are separate from decision tickets and should be vertical slices with their own entry/exit evidence.

### Audit corrections incorporated

The final handoff also corrects these pre-existing documentation defects:

- Crash matrix CO-12 now treats `transaction_high_water < transaction_id` as invalid, not `>=`.
- Close tests split active-transaction refusal from checkpoint joining.
- ABORT cost is 62 bytes, matching the 20-byte envelope plus 42-byte payload.
- Windows offline export/restore uses `DurabilityException` / `DURABILITY_UNSUPPORTED`, not `OfflineHistoryException`.
- ADR-0006 describes `NONE` as no chaining/signing, not no hashing.
- Crash matrix status/introduction no longer claim policy-pending cells.
- Export `unique: false` is documented as an export-only compatibility constant.
- Stale “open policy” wording is removed from resolved API, prototype, benchmark, and behavioral contracts.
- Benchmark sorting distinguishes a domain `id` field from the implicit `Oid ASC` tie-breaker.

### Final definition of done

The implementation is complete only when:

- All six milestone gates pass.
- The full deterministic crash matrix passes from clean build in all required Integrity Modes.
- Subprocess lease, concurrency, schema, query/index, offline, crypto, CLI, and compatibility suites pass.
- All seven examples pass.
- Benchmark Smoke passes from clean build.
- Full benchmark bundle succeeds and three baseline runs are retained.
- Every claimed strict-local platform has qualified real-storage evidence.
- Windows exclusions/read-only behavior are implemented, tested, and documented.
- The final evidence bundle and traceability ledger are committed.
- No required decision is silently delegated to an implementer.
- No numerical CI threshold exists unless separately approved.

### Map completion

This is the final decision ticket. The map becomes `resolved` with no open tickets. Numerical performance targets remain explicitly classified as post-handoff empirical fog and do not block implementation start or the architecture handoff.
