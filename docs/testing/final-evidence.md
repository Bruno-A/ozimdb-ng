# Final Evidence: Benchmark Baselines, Qualification, and the Traceability Ledger

Status: ticket 30 (Full benchmark baselines and final cumulative gate), under
[Benchmark Workloads](../../.scratch/ozimdb-mvp/issues/13-benchmark-workloads.md),
[Milestone Acceptance Gates](../../.scratch/ozimdb-mvp/issues/14-milestone-acceptance-gates.md),
and [Offline History Contract](../../.scratch/ozimdb-mvp/issues/10-offline-history-contract.md).
This document is the committed final-evidence bundle summary and the
requirement-to-test traceability ledger for the MVP: it names the retained
benchmark baselines, the qualified platform evidence, and the proving suites
for each milestone gate. Raw JMH outputs remain in the generating host's
`build/evidence/` (gitignored) and are pinned here by the SHA-256 digests
their manifests record.

## Commands

```bash
./gradlew clean acceptance
./gradlew qualifiedAcceptance
./gradlew benchmarkFull -PbenchmarkRun=1
./gradlew benchmarkFull -PbenchmarkRun=2
./gradlew benchmarkFull -PbenchmarkRun=3
```

- `clean acceptance` rebuilds from source, runs every acceptance suite and
  the benchmark Smoke workload, and verifies the retained evidence
  fail-closed (`verifyAcceptanceEvidence`): environment manifest (Git
  revision, toolchain, kernel/OS/CPU/filesystem), build model, API/module
  manifests, the `additions: []` compatibility report, the crash-matrix
  ledger in all three Integrity Modes, JUnit XML, and benchmark Smoke
  JSON/raw text.
- `qualifiedAcceptance` reruns acceptance, then verifies the qualified
  VM-snapshot trial evidence against the pinned profile
  (`docs/testing/qualified-profile.json`). It is bound to the revision its
  trials were recorded at; see the qualification note below.
- `benchmarkFull -PbenchmarkRun=N` executes one Full baseline run at a clean
  revision: three JMH forks, 5 warmup + 10 measurement iterations of 1 s,
  GC profiling, every database benchmark family under `NONE`,
  `HASH_CHAIN`, and `SIGNED_HASH_CHAIN` as declared JMH parameters.

## Full benchmark baselines (harness version 2)

Harness version 2 (committed at `c2809dd`) changed four things relative to
the inventory this document previously carried: every database benchmark
family declares an `integrityMode` JMH parameter opened through
`BenchmarkFixture` (one ephemeral fork-local Ed25519 key pair for signed
trials, generated in untimed setup); the Smoke run pins the parameter to
`NONE`, so the clean gate still executes 20 Smoke entries; a Full run
executes as three chained parts with the scenario family groups and the
Integrity Mode parameter order rotated by run index (JMH sorts benchmarks
within one invocation, so the grouping carries the order variation); and
each part retains its own raw JSON/text under
`build/evidence/benchmark-full-run<N>-part<K>.*` with a
`WriteBenchmarkFullEvidence` manifest recording the Git revision, the
fixture identity, both orders, the Full profile parameters, per-mode entry
counts, and the SHA-256 of every part. Parts are never up-to-date, so a
repeat invocation always re-executes. Every benchmark validates its logical
digest in setup or in its measured body and fails the run on mismatch
(`-foe true`); the expected digests are recorded in each manifest. No
numerical target or CI regression threshold exists: slowness alone never
fails a gate, and thresholds remain a separate empirical decision.

The three baseline runs were executed at clean revision `c2809dd` on this
host (OpenJDK 17.0.21.1 toolchain, Linux 6.8.0-155-generic, 11th Gen Intel
i7-1165G7, ext4). Their retained manifests are committed under
`docs/testing/benchmark-baselines/run-1/` … `run-3/`; each manifest
records the Git revision and clean-tree flag taken from that run's own
environment manifest at run time. The per-run environment manifest files
were not separately snapshotted — `build/evidence/environment.json`
holds only the latest invocation's — so the host/toolchain fields are
recorded here and are identical across the three runs (same host, same
session): OpenJDK 17.0.21.1 toolchain, kernel 6.8.0-155-generic, 11th Gen
Intel i7-1165G7, ext4, warm OS cache, `strictLocal` durability profile.
`FinalEvidenceAcceptanceTest` proves the committed manifests in the
clean gate. Two recorded deviations: decision 13 specifies 99.7%
confidence intervals, but pinned JMH 1.37 hardcodes 99.9% in
`Result.getScoreConfidence()` with no CLI, annotation, or Options setting
to change it, so the manifests record the 99.9% interval JMH actually
used; and decision 14's bare `./gradlew benchmarkFull` ×3 maps to
`-PbenchmarkRun=1|2|3` (bare defaults to run 1), which is what makes the
three retained runs distinct and separately retained.

| Run | Manifest | Integrity Mode order | First scenario group | Entries |
|---|---|---|---|---|
| 1 | `docs/testing/benchmark-baselines/run-1/benchmark-full-evidence.json` | NONE, HASH_CHAIN, SIGNED_HASH_CHAIN | BuildSkeleton/Checkpoint/CrashTail/GraphWrite | 58 (19 per mode + skeleton) |
| 2 | `docs/testing/benchmark-baselines/run-2/benchmark-full-evidence.json` | HASH_CHAIN, SIGNED_HASH_CHAIN, NONE | OfflineHistory/QueryIndex/Recovery | 58 (19 per mode + skeleton) |
| 3 | `docs/testing/benchmark-baselines/run-3/benchmark-full-evidence.json` | SIGNED_HASH_CHAIN, NONE, HASH_CHAIN | SchemaEvolution/Storage/Transaction | 58 (19 per mode + skeleton) |

Each manifest additionally pins the SHA-256 of its three raw JSON parts and
three raw text parts, the harness version (`2`), the fixture identity
(`deterministic-indexed-benchmark-fixtures-v1`, the `FIXTURE_IDENTITY` of
`BenchmarkFixture` — the fixtures are deterministic indexed data with no
random input), and the expected logical digests the benchmarks assert
(offline transaction/object/age sums, query balance sums, migrated schema
balances). Raw outputs are retained on the generating host under
`build/evidence/benchmark-full-run<N>-part<K>.{json,txt}`; the committed
digests are their retention record.

## Qualified platform evidence and Windows CI

- **Qualified Linux trials:** 369 VM-snapshot trials (41 rows × 3 Integrity
  Modes × 3 independent trials) passed at frozen clean revision
  `0f41d92aeef3e9c7d3b378ee1836ce34248efc9d`; `./gradlew qualifiedAcceptance`
  at that revision exited 0 with status `qualified`, empty gaps, and
  `gitClean: true` (recorded in ticket 29). No shipped module source changed
  between that revision and the benchmark-baseline revision `c2809dd`
  (`git diff` over every shipped module's `src/main` is empty), so the
  qualified evidence covers the shipped code byte-for-byte in substance.
  Formally, `qualifiedAcceptance` remains bound to its trial revision: at
  any later revision it fails on that pin alone (dirty-tree and
  foreign-revision trial gaps), by design. Re-running the rig at a new
  frozen revision is a separate hours-scale operator decision (ticket 29
  prerequisites); no qualification is re-claimed at this revision beyond
  the recorded run at `0f41d92`.
- **Windows CI:** GitHub Actions run `49646838536` (push of `4d1ef4e` to
  `main`) succeeded in both jobs; the `windows-acceptance` job on
  `windows-latest` ran the narrowed Windows-safe suite selection including
  the `WindowsPreflightAcceptanceTest` fail-fast methods, under the
  maintainer-amended scope recorded in ticket 29 and
  `docs/testing/platform-evidence.md`. No real-Windows strict-durability
  or offline claim is made.

## Requirement-to-test traceability ledger

`./gradlew clean acceptance` reruns every prior suite from a clean build on
every gate, which is how each milestone gate re-proves the earlier ones.
The clause-level record is the per-ticket evidence tables under
`.scratch/ozimdb-implementation/issues/` (enforced by
`TicketEvidenceAcceptanceTest`: every ticked box names a proving suite that
exists, every ticket names its governing decisions, every claimed Gradle
command names a declared task). The ledger below maps each milestone gate
(decision 14) to its owning implementation tickets and principal proving
suites; the crash coverage index (`docs/testing/crash-matrix-coverage.md`)
maps all 87 crash-matrix rows to suites and Integrity Modes row by row.

| Milestone gate | Owning tickets | Principal proving suites / evidence |
|---|---|---|
| Foundation | 01–03 | `BuildSkeletonAcceptanceTest`, `ApiManifestAcceptanceTest`, `ModuleDescriptorContractAcceptanceTest`, `PackageDocumentationAcceptanceTest`, `WindowsPreflightAcceptanceTest` |
| Durable Core | 04–12a (incl. 10a–10d, 10, 11) | `CrashMatrixAcceptanceTest`, `LeaseSubprocessAcceptanceTest`, `SwmrAcceptanceTest`, `CheckpointLifecycleAcceptanceTest`, `CheckpointGenerationAcceptanceTest`, `RecoveryConfirmationAcceptanceTest`, golden codec vectors (`ScalarValueVectorAcceptanceTest`) |
| Graph/Schema | 12–17 | `GraphSchemaAcceptanceTest`, `SchemaEvolutionAcceptanceTest`, `HydrationAcceptanceTest`, `MigrationPathAcceptanceTest`, `HardeningAcceptanceTest` |
| Query/Index | 17–20 | `QueryScanAcceptanceTest`, `ComparatorIndexAcceptanceTest`, `CompositeIndexAcceptanceTest`, `FullTextIndexAcceptanceTest`, `IndexEvolutionAcceptanceTest`, `IndexRebuildAcceptanceTest` |
| History/Audit | 21–26 | `FullHistoryVerificationAcceptanceTest`, `OfflineReconstructionAcceptanceTest`, `OfflineExportAcceptanceTest`, `OfflineRestoreAcceptanceTest`, `IntegrityExtensionAcceptanceTest`, `CliAcceptanceTest` |
| Hardening | 27, 28, 29, 30 | `IntegratedHardeningAcceptanceTest`, `ReleasePackagingAcceptanceTest`, `DocumentationConsistencyAcceptanceTest`, `QualifiedEvidenceAcceptanceTest`, `CiAcceptanceGuardrailTest`, `BenchmarkFamilyAcceptanceTest`, `FinalEvidenceAcceptanceTest`, this bundle |

Suite names are pinned against the compiled acceptance sources by
`TicketEvidenceAcceptanceTest` wherever a ticket evidence table names them;
this ledger names the principal suites only, and each ticket's own evidence
table remains the complete per-requirement record.

## What is not claimed

- No numerical performance target, baseline value, or CI regression
  threshold exists; the retained baselines are measurements, not gates.
- No strict-local qualification is claimed at the baseline revision beyond
  the recorded trial run at `0f41d92` (see above); no Windows durability or
  real-Windows offline claim is made.
- Raw JMH part files are retained on the generating host and pinned by
  digest in the committed manifests; they are not committed themselves.
- The Full bundle as executed covers every family × Integrity Mode at the
  shared fixture scale (~10–20 objects). Decision 13's scale profiles
  (Small/Medium/Large), concurrency profiles, storage profiles, and
  near/far checkpoint distances are not parameterized in the benchmarks;
  the retained baselines make no claim at those scales or profiles.
