# 11: Qualified Linux Durable Core gate and Smoke evidence

**What to build:** An operator can make the initial strict-local durability claim for one explicitly named Linux x86-64 runtime/filesystem/device profile.

**Blocked by:** 10 — Durable Core deterministic crash matrix and subprocess lease gate; 10a, 10b, 10c, 10d — the crash-matrix coverage slices that complete it.

**Governed by:** [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md), [Java 17 Durability Semantics](../../ozimdb-mvp/issues/01-java17-durability-semantics.md), [Windows Directory Durability Posture](../../ozimdb-mvp/issues/15-windows-directory-durability.md), [Benchmark Workloads](../../ozimdb-mvp/issues/13-benchmark-workloads.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Evidence records exact OpenJDK 17 patch, OS, CPU, filesystem, device, mount options, heap/GC, flags, Git revision, and Durability Profile.
- [ ] Every applicable real-platform matrix cell has at least three independent real power-loss or qualified VM-snapshot trials; killed-JVM tests are not accepted as power-loss evidence.
- [ ] Windows strict-open tests prove fail-fast and no filesystem side effects.
- [ ] Durable Core evidence includes the crash ledger, API/module report, benchmark Smoke output, environment manifest, and unsupported-platform list.

## Comments

- 2026-12-12: The gate machinery landed; the trial run has not. The claimed profile is one VirtualBox guest stack (Ubuntu 24.04.3, kernel 6.8.0-155-generic, OpenJDK 17.0.21.1, ext4 on the guest virtual disk, host I/O cache off), pinned in `docs/testing/qualified-profile.json` and stated row by row in `docs/testing/qualified-linux-profile.md`: 41 of 87 rows are power-loss reachable (123 cells, 369 trials minimum), each excluded row with its basis. Podman containers are recorded as not a rig (ADR 0015): they share the host kernel and page cache, so a container stop is a killed-process test. `qualifiedAcceptance` now runs `verifyQualifiedEvidence`, which checks every trial record's pin fields (including kernel, CPU, device, and harness), recovered state (`LOCK` retained, snapshot present, no visible state after a failed open), count per cell, distinct trial IDs, Git revision, clean tree, and the Windows preflight result in the test results; it writes `qualified-acceptance.json` and `unsupported-platforms.json` before failing with every gap, so an incomplete run retains evidence and never passes. The environment manifest gained kernel, OS release, CPU, filesystem type/device/mount options, and JVM input arguments/collectors, with absolute paths sanitized for reproducibility. The rig (`tools/qualified-vm/run_trials.py`) snapshots the guest disk at the workload's parked boundary, discards saved RAM state for a cold boot, and checks the recovered state against each row's permitted-image set; specs for 40 of the 41 applicable rows are host-tuned in `QualifiedFixtureAcceptanceTest` (the commit-force case runs in all three modes; the rest are occurrence tuning in `NONE` with the reasoning recorded there). The canary passes (forced data survives the cycle, cache-only and tmpfs state do not), and one full trial (TX-05/NONE) passed end to end during development at the then-current revision. Remaining: run the full trial set at a committed revision (`stage`, `setup`, `all`, then `./gradlew clean acceptance` and `./gradlew qualifiedAcceptance`) and tick the boxes with that evidence; RT-06 has no engine-level spec because an oversized record needs the narrow-segment storage-level workload, and `all` reports it as a required row without a spec rather than skipping it silently. `./gradlew clean acceptance` passes (414 tests); `./gradlew qualifiedAcceptance` fails listing the missing trials, as designed.
