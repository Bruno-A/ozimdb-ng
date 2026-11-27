# OZimDB

OZimDB is an embedded object database for Java 17. This repository currently contains the reproducible Gradle/JPMS build skeleton; database behavior is implemented by the subsequent tickets.

## Requirements

- A Git checkout
- JDK 17 installed and discoverable by Gradle
- No IDE-specific configuration or developer-local Gradle setup

The Gradle 8.14.6 wrapper is pinned and checksum-verified. All Java compilation uses `--release 17`. Dependency resolution is strictly verified and locked; JUnit 5 is test-only and JMH is benchmark-only.

## Build and acceptance

```bash
./gradlew clean acceptance
./gradlew qualifiedAcceptance
./gradlew benchmarkFull
```

- `clean acceptance` compiles every module and source set, runs the black-box acceptance tests and benchmark smoke workload, verifies retained evidence, and writes `build/evidence/acceptance.json`.
- `qualifiedAcceptance` reruns acceptance and writes `build/evidence/qualified-acceptance.json`. At the skeleton stage its status is explicitly `not-qualified`; real platform qualification belongs to later gates.
- `benchmarkFull` runs three independent JMH forks and writes raw JSON/text results plus `build/evidence/benchmark-full-evidence.json`.

Acceptance evidence includes:

- `environment.json` — Git revision, Gradle/wrapper/JDK details, target release, and requested tasks
- `build-model.json` — task wiring, source sets, dependency policy, and benchmark isolation
- `test-results/` — machine-readable JUnit XML
- `benchmark-smoke.json` and `benchmark-smoke-evidence.json`
- `benchmark-smoke.txt` — raw JMH text output
- `acceptance.json` — final gate summary

Build-cache output reuse is disabled so `clean acceptance` rebuilds from source.

## Module layout

| Project | Purpose |
|---|---|
| `ozimdb-api` | Public Java/JPMS API packages |
| `ozimdb-internal-engine` | Internal engine composition |
| `ozimdb-internal-schema` | Schema/accessor implementation boundary |
| `ozimdb-internal-storage` | Durable storage boundary |
| `ozimdb-internal-query` | Query implementation boundary |
| `ozimdb-internal-history` | History implementation boundary |
| `ozimdb-internal-crypto` | Cryptographic integrity boundary |
| `ozimdb` | Non-exporting public aggregate |
| `ozimdb-cli` | Command-line entry-point module |
| `ozimdb-test-support` | Non-public test infrastructure |
| `ozimdb-examples` | Example source module |
| `ozimdb-benchmarks` | Benchmark-only source set and JMH workload |
