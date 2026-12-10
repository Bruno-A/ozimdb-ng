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
