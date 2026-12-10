# 01: Reproducible Gradle/Java 17/JPMS build skeleton

**What to build:** A developer can clone the repository and run a reproducible Java 17 build, tests, and acceptance tasks without IDE or developer-local state.

**Blocked by:** None (can start immediately).

**Governed by:** [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md), [Public API and Modules](../../ozimdb-mvp/issues/12-public-api-and-modules.md).

**Status:** ready-for-agent

**Milestone:** Foundation

- [x] A pinned Gradle Kotlin DSL wrapper is committed and all Java compilation uses `--release 17`.
- [x] Dependency verification/locks are enabled; JUnit 5 is the only mandatory third-party dependency and JMH remains benchmark-only.
- [x] API, internal engine/schema/storage/query/history/crypto, CLI, test-support, example, and benchmark source sets compile.
- [x] `clean acceptance`, `qualifiedAcceptance`, and `benchmarkFull` tasks exist with the required wiring and evidence output.
- [x] Clean builds retain machine-readable results and an environment manifest without reused outputs or local configuration.
- [x] The build uses no `Unsafe`, deprecated JVM internals, or `--add-opens`.

## Comments

- 2026-11-27: Implemented the reproducible Gradle/Java 17/JPMS skeleton. `./gradlew clean acceptance`, `./gradlew qualifiedAcceptance`, and `./gradlew benchmarkFull` pass. Qualified evidence remains explicitly `not-qualified` until the later platform gate.

- 2026-12-10: Evidence table. Every ticked requirement names the suite that proves it; the guardrail is `TicketEvidenceAcceptanceTest`.

| Requirement | Evidence |
| --- | --- |
| A pinned Gradle Kotlin DSL wrapper is committed and all Java compilation uses `--release 17`. | `BuildSkeletonAcceptanceTest` |
| Dependency verification/locks are enabled; JUnit 5 is the only mandatory third-party dependency and JMH remains benchmark-only. | `BuildSkeletonAcceptanceTest` |
| API, internal engine/schema/storage/query/history/crypto, CLI, test-support, example, and benchmark source sets compile. | `BuildSkeletonAcceptanceTest`, `ExamplesCompilationAcceptanceTest` |
| `clean acceptance`, `qualifiedAcceptance`, and `benchmarkFull` tasks exist with the required wiring and evidence output. | `BuildSkeletonAcceptanceTest` |
| Clean builds retain machine-readable results and an environment manifest without reused outputs or local configuration. | `BuildSkeletonAcceptanceTest`, `ModuleManifestAcceptanceTest` |
| The build uses no `Unsafe`, deprecated JVM internals, or `--add-opens`. | `BuildSkeletonAcceptanceTest` |
