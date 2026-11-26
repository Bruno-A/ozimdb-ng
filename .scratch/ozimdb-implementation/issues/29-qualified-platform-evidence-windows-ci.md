# 29: Qualified platform evidence and Windows CI posture

**What to build:** Every claimed strict-local platform has independent real-storage evidence, and Windows CI proves the documented exclusion/read-only behavior.

**Blocked by:** 26 — CLI, Windows offline posture, and History/Audit gate.

**Status:** ready-for-agent

**Milestone:** Hardening

- [ ] Each claimed Linux x86-64 runtime/filesystem/device profile has a complete environment and Durability Profile manifest.
- [ ] Every applicable integrated real-platform matrix cell has at least three independent power-loss or qualified VM-snapshot trials; killed JVMs are not substituted.
- [ ] Windows CI compiles and runs API, schema, query, crypto, and read-only offline suites; durable open/export/restore prove fail-fast and no side effects.
- [ ] tmpfs, network filesystems, removable storage, unqualified virtual storage, and Windows strict durability are explicitly excluded from claims.
