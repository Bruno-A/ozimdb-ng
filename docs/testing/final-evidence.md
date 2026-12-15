# Final Evidence Inventory: What the Repository Proves and What Remains Operator Work

Status: ticket 30 (Full benchmark baselines and final cumulative gate), under
[Benchmark Workloads](../../.scratch/ozimdb-mvp/issues/13-benchmark-workloads.md),
[Milestone Acceptance Gates](../../.scratch/ozimdb-mvp/issues/14-milestone-acceptance-gates.md),
and [Offline History Contract](../../.scratch/ozimdb-mvp/issues/10-offline-history-contract.md).
This inventory separates evidence the repository generates and verifies from
evidence only operator runs on real hardware can produce. It does not claim
that the final gate is accepted: the governing contract completes the
implementation only when every milestone gate passes, the full evidence bundle
is retained, and every claimed strict-local platform is separately qualified,
and two of those conditions are not met at this revision.

## Evidence machinery that exists in the repository

- `verifyAcceptanceEvidence` runs inside `./gradlew clean acceptance` and
  fails closed unless the environment manifest (Git revision and branch,
  dirty flag, Gradle/JDK toolchain, target release, kernel, OS release, CPU
  model, filesystem type/device/mount options, JVM input arguments), the
  build model (task wiring, source sets, dependency confinement, benchmark
  profile pins), the API and module manifests, the API compatibility verdict
  against the Foundation baseline, the crash-matrix ledger (every case in all
  three Integrity Modes), the collected JUnit XML results, and the benchmark
  Smoke JSON and raw JMH text are all present and machine-readable.
- `TicketEvidenceAcceptanceTest` requires every ticked implementation-ticket
  box to name a proving acceptance suite that exists on disk, every ticket to
  name its governing decisions, and every Gradle command a ticket claims to
  name a declared task.
- The crash coverage index (`docs/testing/crash-matrix-coverage.md`) maps all
  87 crash-matrix rows to their proving suites and Integrity Modes.
- `QualifiedEvidenceAcceptanceTest` pins the one claimed strict-local profile
  (`docs/testing/qualified-profile.json`), proves the profile document names
  the same subset, and asserts the exclusion list (Windows strict durable
  open/export/restore, tmpfs, network filesystems, FUSE, removable storage,
  unqualified virtual storage, Podman-container rigs).
- `CiAcceptanceGuardrailTest` pins the `windows-acceptance` GitHub job and its
  Windows-safe suite list (see `docs/testing/platform-evidence.md`).
- The implementation handoff (`docs/delivery/implementation-handoff.md`)
  carries one paragraph per landed ticket with its gate result.

## Benchmark evidence: measured scope, and why no Full baseline is claimed

The JMH benchmark list names 20 methods across 10 families (transaction,
recovery, crash-tail recovery, checkpoint, storage, graph write, schema
evolution, query/index, offline history, and the Foundation skeleton). At the
integration tip the ticket-30 change was taken from, `./gradlew benchmarkSmoke`
(1 fork, 1 warmup and 1 measurement iteration of 1 s per method) completed in
48 s wall time and retained 20 JMH JSON entries plus raw text; several families
validate logical digests in setup or in the measured body, and none asserts a
performance value.

The Full profile (3 forks, 5 warmup and 10 measurement iterations of 1 s, GC
profiling) has a timed-iteration floor of 900 s (15 min) per run before setup,
fork-startup, and GC-profiling overhead: roughly 16–18 min per run, 48–54 min
for the three independent runs a baseline requires. No Full run was executed
for this ticket, for two recorded reasons:

1. Duration in-session: three runs plus the clean acceptance gate and the
   qualified-acceptance check do not fit the session budget this inventory was
   produced in.
2. Harness shape: the `benchmarkFull` task passes the single selector
   `org.ozimdb.benchmarks` to JMH, so scenario order is the fixed benchmark
   list order on every run; no benchmark declares an Integrity Mode, scale,
   concurrency, or storage-profile parameter (the Smoke entries carry no JMH
   params and the shared fixture uses the default mode), so there is no mode
   order to vary; each run overwrites the same
   `build/evidence/benchmark-full.json` and `benchmark-full.txt`; and the
   `benchmark-full-evidence.json` manifest records only mode, status, forks,
   iteration counts, GC profiling, the confidence interval, and result paths —
   no fixture seed, logical digest, scenario order, harness version, or Git
   revision of its own (the revision is in the separate environment manifest).

Three identical stock repetitions would therefore retain files without proving
the order-varied, mode-matrix baselines the Benchmark Workloads decision
requires. A baseline run needs an operator session at a frozen committed
revision that (a) varies and records scenario order, (b) exercises the
Integrity Mode matrix the decision lists for commit, checkpoint, storage,
recovery, index, and offline workloads, (c) forces each of the three runs to
execute rather than be up-to-date, and (d) retains each run's raw JSON/text,
environment manifest, parameters, and digests without overwriting the previous
run. No numerical target or CI regression threshold is introduced by this
ticket: slowness alone still does not fail any gate, and thresholds remain a
separate empirical decision after credible baselines exist.

## Traceability gaps against a complete final bundle

- No single committed final-evidence bundle file exists. The generated bundle
  lives under `build/evidence/` (gitignored) per gate run; the committed
  record is the per-ticket evidence tables, the crash coverage index, the
  qualified-profile pin, and the handoff paragraphs. This document is an
  inventory pointer, not that bundle.
- There is no clause-level requirement-to-test matrix enumerating every
  normative sentence of the governing decisions against its proving suite;
  coverage is the per-ticket evidence tables plus targeted suites named in
  ticket comments.
- The benchmark-full manifest gaps listed above (seed, digests, order, harness
  version) mean Full-run retention cannot yet be verified fail-closed the way
  `verifyAcceptanceEvidence` verifies the Smoke bundle.
- Qualified trial records live under the gitignored `qualified-evidence/trials/`
  directory, which does not exist in a fresh worktree; the verifier cannot run
  there until the directory is created, and the records it would check belong
  to the ticket-11 revision, not the current one.

## Operator prerequisites carried over from ticket 29

Neither run below was performed by the ticket-30 change, and both remain
prerequisites for the corresponding claims (full detail in
`docs/testing/platform-evidence.md`):

1. **Qualified Linux rerun at a frozen revision** — commit the code first and
   run on a clean tree: `./gradlew clean acceptance`, then
   `python3 tools/qualified-vm/run_trials.py stage`, `setup`, `canary`, `all`
   (369 trials: 41 rows × 3 Integrity Modes × 3 independent VM-snapshot
   trials, hours-scale, on VirtualBox 7.0.16 with the `ozimdb-qualified`
   guest), finishing with `./gradlew qualifiedAcceptance` at that same clean
   revision. The recorded 369 trials belong to the ticket-11 revision
   `5695b68`; the rig prerequisites (VirtualBox and guest) are present on this
   host and the canary mechanics passed against the old baseline guest, which
   proves runner mechanics only.
2. **Windows CI run** — push the branch carrying
   `.github/workflows/acceptance.yml` to GitHub (or merge it) and let the
   `windows-acceptance` job run on `windows-latest`, retaining its uploaded
   evidence artifact. This checkout has no configured Git remote, so no real
   Windows execution exists yet.

Until both runs exist at the revision being claimed — together with the three
Full baseline runs above — the honest status is: deterministic in-repository
gates pass, the qualified-evidence pin still names `5695b68`, no strict-local
qualification is claimed at the current revision, and the final cumulative
gate is not accepted.
