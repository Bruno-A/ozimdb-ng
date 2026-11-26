# 01: Reproducible Gradle/Java 17/JPMS build skeleton

**What to build:** A developer can clone the repository and run a reproducible Java 17 build, tests, and acceptance tasks without IDE or developer-local state.

**Blocked by:** None (can start immediately).

**Status:** ready-for-agent

**Milestone:** Foundation

- [ ] A pinned Gradle Kotlin DSL wrapper is committed and all Java compilation uses `--release 17`.
- [ ] Dependency verification/locks are enabled; JUnit 5 is the only mandatory third-party dependency and JMH remains benchmark-only.
- [ ] API, internal engine/schema/storage/query/history/crypto, CLI, test-support, example, and benchmark source sets compile.
- [ ] `clean acceptance`, `qualifiedAcceptance`, and `benchmarkFull` tasks exist with the required wiring and evidence output.
- [ ] Clean builds retain machine-readable results and an environment manifest without reused outputs or local configuration.
- [ ] The build uses no `Unsafe`, deprecated JVM internals, or `--add-opens`.
