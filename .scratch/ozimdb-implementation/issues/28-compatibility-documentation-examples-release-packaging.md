# 28: Compatibility, documentation, examples, and release packaging

**What to build:** Consumers receive a compatible, documented, reproducibly packaged release with all seven examples passing.

**Blocked by:** 26 — CLI, Windows offline posture, and History/Audit gate.

**Governed by:** [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md), [Public API and Modules](../../ozimdb-mvp/issues/12-public-api-and-modules.md), [Benchmark Workloads](../../ozimdb-mvp/issues/13-benchmark-workloads.md).

**Status:** ready-for-agent

**Milestone:** Hardening

- [ ] Public API compatibility passes against the Foundation baseline; no unintended exports or runtime dependencies appear.
- [ ] Package docs, platform support, known limitations, GLOSSARY, ADRs, specification, and CLI/report documentation are mutually consistent.
- [ ] All seven compile-tested examples pass, including modular callsite/model opening without internal-module or JVM opening workarounds.
- [ ] Release artifacts, module lists, dependency reports, and reproducibility checks pass from fixed source/toolchain.
- [ ] Clean acceptance, including benchmark Smoke, passes without numerical performance assertions.
