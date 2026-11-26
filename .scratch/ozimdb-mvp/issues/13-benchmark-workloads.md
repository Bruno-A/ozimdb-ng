# Benchmark Workloads

Type: grilling
Status: resolved
Blocked by:

## Question

Which reproducible workloads and metrics should represent graph persistence, cycles, schema evolution, query and index behavior, recovery time, history reconstruction, and each integrity mode before numerical performance targets are chosen?

## Answer

Accepted by Bruno on 2026-11-25.

### Purpose and harness

- Benchmarks are an engineering instrument for reproducibility, regression detection, configuration comparison, and later capacity planning. They are not a marketing leaderboard and do not establish numerical performance targets.
- Use a dedicated, non-shipping benchmark module with JMH as a benchmark-only dependency. The published library gains no mandatory benchmark dependency; JUnit remains the only mandatory third-party dependency.
- Normal measured operations use the public API and shared fixtures. Deterministic checkpoint triggering, segment sizing, and crash-fault injection use narrow benchmark/test-support controls rather than expanding the public API.
- Full behavioral correctness remains in conformance tests. Benchmarks perform untimed preflight checks and validate logical result counts or digests without running the full conformance suite inside measured operations.

### Scale profiles and common fixture

| Profile | Objects | OID references | Committed transactions | Fixed heap |
|---|---:|---:|---:|---:|
| Small | 1,000 | about 3,000 | 100 | 512 MiB |
| Medium | 10,000 | about 30,000 | 1,000 | 2 GiB |
| Large | 100,000 | about 300,000 | 10,000 | 8 GiB |

These are workload sizes, not performance targets. Query selectivity and transaction batch size are independent parameters, and a scenario may explicitly override a profile axis.

All profiles use fixed `Xms=Xmx`, G1GC, and JMH GC profiling. Retained-heap samples are taken only after untimed setup or teardown GC.

Most workloads share one deterministic heterogeneous domain fixture:

- 70% public POJOs and 30% records.
- 25% of objects participate in inheritance.
- About three OID references per object.
- 10% null scalar values.
- Deterministic text payloads of 16, 64, or 256 characters.
- Inheritance, shared managed-object references, collections, maps, arrays, enums, UUIDs, temporal values, decimals, and text are represented.
- Matched topology overlays cover a tree, a two-parent acyclic DAG, concentrated shared managed-object references where 10% of objects receive 50% of references, two-node POJO cycles, and two-node mixed POJO/record cycles.
- Record-only cycles are excluded by [Record-Only Cycle Policy](16-record-only-cycle-policy.md); persisted final POJO fields are excluded by [Final POJO Field Policy](17-final-pojo-field-policy.md); validating/normalizing constructor failures follow [Constructor Invariant Policy](18-constructor-invariant-policy.md) as conformance cases rather than throughput targets, and container/array identity variants use the resolved [Graph Traversal and Container Semantics](25-graph-traversal-container-semantics.md): managed OID identity is preserved, while container aliasing is intentionally not.

Fixture state is isolated by workload:

- Read, query, and history benchmarks use prebuilt immutable fixtures.
- Write benchmarks use a fresh database per timed iteration and a fixed operation budget.
- Long-running append behavior is a separate fixed-duration workload.
- Database creation, seeding, ordinary checkpoint fixture construction, and fixture-object construction are untimed unless startup, build, or checkpoint publication is the explicit operation being measured.

### Workload catalog

#### Graph persistence and hydration

Benchmark:

1. New reachable-graph persist.
2. Existing-graph update using the accepted mutation batch sizes.
3. Snapshot hydration of a reachable root graph.
4. Persist-plus-hydrate round trip.
5. Matched tree, DAG, shared-reference, POJO-cycle, mixed POJO/record-cycle, shared-container alias-loss, and POJO-broken container-cycle topology variants. Record-only and container-only cycles remain conformance failures rather than throughput targets.

Report commit latency, objects and references per second, encoded bytes per object and reference, allocation, and retained heap. Topology comparisons keep object and reference counts comparable.

#### Schema registration and evolution

Benchmark:

- One class descriptor per registration transaction.
- Atomic registration batches of 10, 100, and 1,000 class descriptors.
- A compatible `v1 -> v2 -> v3` ladder covering field addition, field removal, `int`-to-`long` widening, and enum append.
- A `v1 -> v2 -> v3 -> v4` explicit migration ladder with three Upcasters covering enum rename, `List`-to-`Set` change, and adapter-identity change.
- Direct and composed Migration Paths to the same target version.
- Lazy read evolution without rewrite and explicit rewrite to the latest Schema Version.

Report registration commit latency, descriptors per second, time and allocation per evolved object, Migration Path depth, catalog growth, and rewritten bytes. Unsafe-change rejection remains a conformance-test responsibility rather than a timed workload.

#### Mutation and transaction shapes

Use the following representative catalog rather than a full cross-product:

- Insert-only and update-only transactions at 1, 10, 100, and 1,000 net mutations.
- A 60% update / 20% insert / 20% delete mutation mix at 10, 100, and 1,000 net mutations.
- Abort-only transactions at 1, 100, and 1,000 net mutations.
- BEGIN-only and empty-reservation abort cases to isolate reservation overhead.
- Deletes are restricted to unreferenced leaves so referential-delete rejection does not contaminate throughput measurements.
- Each transaction still records at most one net mutation per OID, as required by the Storage Format Contract.

Report commit or abort latency, transactions and net mutations per second, BEGIN/ABORT/mutation-log bytes per transaction, allocation, and durable-barrier counts including the reservation force.

#### Query execution

Use deterministic data with a 60% uniform / 30% skewed / 10% null key distribution. Benchmark representative predicates at roughly 1%, 10%, and 50% selectivity:

- Single-field equality and range on `age`.
- Composite leading equality plus range on `(city, age)`.
- `AND`, `OR`, and `NOT` combinations.
- Sorting on `name`, with `(name desc, id asc)` where `id` is a persisted domain field; the engine still appends implicit `Oid ASC` as the final tie-breaker.
- Null predicates and null ordering on `city`.
- Pagination with page size 100 at first, middle, and deep offsets.
- Full-text search on `bio`, using documents of 20 terms from a deterministic 1,000-word vocabulary and 1-, 2-, and 4-term AND/OR queries.

For supported scan fallback, compare identical logical data and queries with no applicable index and with the relevant index. Validate result counts and ordered logical digests. Use the resolved planner-selection, field-binding, null, comparator, and index-evolution contracts.

Measure both query-construction-plus-`list()` and `list()`-only execution. Report queries per second, `list()` latency percentiles, examined and returned rows where observable, result bytes, allocation, and retained result heap.

#### Index behavior

Benchmark single-field, composite, and full-text indexes for:

- Initial population on preloaded authoritative state.
- Transactional maintenance under the accepted mutation batch ladder.
- Recovery rebuild from authoritative Current State.
- Schema-evolution rebuild and whole-index drop under the resolved index-evolution matrix.

Report build and rebuild throughput, commit overhead, index memory, bytes per index entry, allocation, and durable bytes written. Initial population is an explicit timed operation; ordinary fixture indexing remains setup.

#### Recovery

Benchmark these operations separately:

1. Checkpoint-only normal open.
2. Checkpoint-plus-Mutation-Log replay.
3. Derived-index rebuild.
4. Simple Crash Tail truncation and recovery ABORT.
5. Aborted spanning-transaction reconciliation.
6. Unknown Publication Outcome reconciliation.
7. Durability-confirmation barriers on a clean reopen.

Near-checkpoint fixtures place the authoritative checkpoint one commit before the head. Far-checkpoint fixtures retain only the genesis checkpoint and replay all committed history to the head.

Exact injected fault points inherit the Crash Test Matrix decision. Report elapsed open or reconciliation time, replayed transactions and objects per second, bytes read, peak heap, durable-barrier counts, and recovered-state digest. A single aggregate recovery timing is not sufficient.

#### Offline History

Benchmark separately:

- `OfflineHistory.open`, including lease acquisition and complete full-history verification.
- Raw reconstruction by exact TransactionId.
- Raw reconstruction by exact recorded Commit Timestamp, validating the resolved TransactionId.
- Java materialization of the selected Historical State.
- Deterministic JSON export, including atomic file publication.
- State Restore into a new database identity, including staging, validation, and atomic publication.

Use near and far checkpoint distances. Timestamp edge cases such as before, between, after, and non-monotonic clocks remain conformance-test responsibilities.

Time `OfflineHistory.open` as verification-plus-open. Time reconstruction, materialization, export, and restore after open so full-history verification is not double-counted. Export-file and restored-database cleanup occur outside measured operations.

Report elapsed time, transactions, objects, and bytes per second, output size, allocation, peak heap, and logical state digest. Export remains class-independent. State Restore remains OID-preserving and does not restore from JSON.

#### Storage growth and checkpoint publication

Use paired benchmark-only storage profiles:

| Profile | Segment size | Checkpoint cadence | Maximum frame |
|---|---:|---:|---:|
| Frequent | 16 MiB | every 100 commits | 16 MiB |
| Balanced | 64 MiB | every 1,000 commits | 16 MiB |
| Sparse | 256 MiB | every 10,000 commits | 16 MiB |

These are benchmark controls, not product defaults.

Each profile has:

- A 30-second warmup and 60-second measured append window, using the normal three-fork default.
- Deterministic prebuilt iterations positioned immediately before segment rotation and checkpoint publication so those rare costs are guaranteed to occur.

Report steady-state and tail commit latency, Mutation Log and retained-checkpoint growth, heap retention, durable bytes written, file forces, directory syncs, atomic replacements, and subsequent recovery cost.

### Integrity-mode matrix

Run all commit, checkpoint, storage-growth, recovery, index-rebuild, and Offline History workloads under:

- `NONE`.
- `HASH_CHAIN`.
- `SIGNED_HASH_CHAIN`.

Pure snapshot-local hydration, query, and schema-read workloads use `NONE` as their baseline and `SIGNED_HASH_CHAIN` as a spot-check. This avoids rerunning identical in-memory read bodies while still checking mode-dependent open and materialization costs.

Report absolute results and relative overhead for each mode. `NONE` is not a zero-hashing baseline: every commit still carries a SHA-256 mutation digest and every checkpoint carries SHA-256. Signing-key generation is excluded from timed setup; signing, checkpoint/manifest signing, open-time checks, and full-history verification are included where applicable.

### Concurrency profiles

Use fixed profiles rather than host-derived thread counts:

- Writer-only baseline.
- One writer with 1 reader.
- One writer with 4 readers.
- One writer with 8 readers.

Each reader executes 100 queries per pinned Read Snapshot while the writer commits throughout the measurement window. Also run a one-query-per-snapshot profile to separate snapshot-retention effects from query execution and writer progress. Record operation budgets, snapshot lifetimes, available CPUs, and thread affinity if used. Multi-process writers remain out of scope.

### Measurement and reporting contract

Full JMH runs default to:

- 5 one-second warmup iterations.
- 10 one-second measurement iterations.
- 3 forks.
- 99.7% confidence intervals.
- GC profiling.

Slow recovery, history, or storage-growth workloads may override these defaults, but every override is recorded.

Each workload declares one primary JMH mode:

- `AverageTime` for commit, hydration, recovery, checkpoint, and history operations.
- `Throughput` for query and index execution.

Complementary rates are derived from recorded operation counts rather than running every workload twice.

The common scorecard includes every applicable metric:

- Throughput and average time.
- p50, p95, and p99 per-operation latency.
- Allocation rate and GC time/count.
- Retained heap and peak heap.
- Encoded, Mutation Log, checkpoint, export, restore, and index bytes.
- Storage amplification relative to canonical logical payload size.
- File forces, directory syncs, atomic replacements, and bytes written.
- Correctness evidence and logical result digest.

Latency percentiles come from a benchmark-only per-operation recorder whose overhead is characterized separately. JMH remains authoritative for throughput and average time. A benchmark-only durable-storage wrapper counts barrier operations without exposing them through the production API.

### Reproducibility and environment

Reproducibility means deterministic logical inputs and outputs, not byte-identical database files. Random Database UUIDs and wall-clock Commit Timestamps are recorded but do not invalidate an otherwise identical logical result.

Use SHA-256 over a canonical logical result containing:

- OIDs, Class IDs, and Schema Versions.
- Ordered query results and typed values.
- Resolved TransactionId and relevant state counts.

Exclude random Database UUIDs and timestamps unless the operation itself verifies those values. Export byte equality across separately generated databases is not required; export size and logical state digest are compared instead.

The initial reference performance profile uses:

- OpenJDK 17, with the exact patch pinned for each baseline.
- Linux x86-64.
- A qualified local filesystem and recorded Durability Profile.
- Warm OS-cache behavior by default.
- Optional cold-cache runs only when the host provides a validated cache-eviction method recorded in the manifest; otherwise cold-cache results are reported as unavailable.
- No tmpfs or network filesystem durability claims.
- No Windows strict-durability performance claims; [Windows Directory Durability Posture](15-windows-directory-durability.md) excludes strict Windows durable open/export/restore for the MVP.

Every run retains:

- JMH JSON and raw text output.
- JDK, OS, filesystem, CPU, JVM flags, heap/GC, cache method, and durability-profile manifest.
- Git commit and benchmark-harness version.
- Fixture seed, workload/dataset digests, resolved parameters, and scenario order.
- A concise Markdown summary.

### Bundles, clean builds, and failure policy

Expose selectors for family, scale, integrity mode, concurrency profile, and storage profile, plus curated bundles:

- **Smoke:** one representative scenario per family using 10 objects, about 30 references, and 10 commits; one one-second warmup, one one-second measurement, one fork, and no performance assertion.
- **Quick:** Small, single-threaded, near-checkpoint core scenarios, with integrity modes chosen by the applicability matrix.
- **Full:** all accepted scales, applicable integrity modes, near/far checkpoint distances, concurrency profiles, and storage profiles as a curated catalog, not a Cartesian product.

A clean build compiles benchmark sources and runs the smoke profile. Full measured runs are explicit local or release commands until numerical thresholds exist.

A benchmark run fails for:

- Harness errors.
- Unsupported required capabilities.
- Fixture generation or setup errors.
- Correctness-digest mismatches.

Slowness alone never fails a run before numerical gates are separately approved.

### Baselines, targets, and dependencies

Promotion of a reference baseline requires three independent full-suite runs on the same host and configuration, with scenario and integrity-mode order varied and recorded. Retain all raw results.

Numerical performance targets, reference baseline values, and CI regression thresholds remain unspecified until a clean implementation produces credible measurements. The future target process must use same-host repeated comparisons, retained raw results, and statistically credible regressions before proposing a gate.

This resolution does not pre-empt [Milestone Acceptance Gates](14-milestone-acceptance-gates.md). Exact crash fault points inherit [Crash Test Matrix](11-crash-test-matrix.md) and its follow-ups [Aborted Transaction ID Durability](21-aborted-transaction-id-durability.md), [Unknown Outcome and Recovery Protocol](22-unknown-outcome-recovery-protocol.md), [Checkpoint Publication Concurrency and Retry](23-checkpoint-concurrency-and-retry.md), and [Database Creation and Close Failure Semantics](24-creation-and-close-failure-semantics.md); graph variants inherit [Record-Only Cycle Policy](16-record-only-cycle-policy.md), [Final POJO Field Policy](17-final-pojo-field-policy.md), and [Constructor Invariant Policy](18-constructor-invariant-policy.md); query semantics and physical plans follow resolved [Field Reference Binding](19-field-reference-binding.md), [Null Predicate Semantics](20-null-predicate-semantics.md), and [Query Planner Contract](08-query-planner-contract.md); compilation against the eventual consumer contract follows [Public API and Modules](12-public-api-and-modules.md); Windows claims follow the resolved [Windows Directory Durability Posture](15-windows-directory-durability.md).
