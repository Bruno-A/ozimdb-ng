# 01: Reproducible Gradle/Java 17/JPMS build skeleton

**What to build:** A developer can clone the repository and run a reproducible Java 17 build, tests, and acceptance tasks without IDE or developer-local state.

**Blocked by:** None (can start immediately).

**Status:** ready-for-agent

**Milestone:** Foundation

- [x] A pinned Gradle Kotlin DSL wrapper is committed and all Java compilation uses `--release 17`.
- [x] Dependency verification/locks are enabled; JUnit 5 is the only mandatory third-party dependency and JMH remains benchmark-only.
- [x] API, internal engine/schema/storage/query/history/crypto, CLI, test-support, example, and benchmark source sets compile.
- [x] `clean acceptance`, `qualifiedAcceptance`, and `benchmarkFull` tasks exist with the required wiring and evidence output.
- [x] Clean builds retain machine-readable results and an environment manifest without reused outputs or local configuration.
- [x] The build uses no `Unsafe`, deprecated JVM internals, or `--add-opens`.

## Comments

- 2026-11-27: Implemented the reproducible Gradle/Java 17/JPMS skeleton. `clean acceptance`, `qualifiedAcceptance`, and `benchmarkFull` pass. Qualified evidence remains explicitly `not-qualified` until the later platform gate.
