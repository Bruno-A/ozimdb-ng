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
- `qualifiedAcceptance` reruns acceptance, then verifies the qualified real-platform trial evidence against the pinned profile in `docs/testing/qualified-profile.json` and writes `build/evidence/qualified-acceptance.json` and `build/evidence/unsupported-platforms.json`. It fails listing every gap until each applicable cell holds at least three independent passed VM-snapshot trials at the same clean Git revision; see `docs/testing/qualified-linux-profile.md` and `tools/qualified-vm/run_trials.py`.
- `benchmarkFull` runs three independent JMH forks and writes raw JSON/text results plus `build/evidence/benchmark-full-evidence.json`.

Acceptance evidence includes:

- `environment.json` — Git revision, Gradle/wrapper/JDK details, target release, and requested tasks
- `build-model.json` — task wiring, source sets, dependency policy, and benchmark isolation
- `test-results/` — machine-readable JUnit XML
- `benchmark-smoke.json` and `benchmark-smoke-evidence.json`
- `benchmark-smoke.txt` — raw JMH text output
- `acceptance.json` — final gate summary
- `qualified-acceptance.json` and `unsupported-platforms.json` — the qualified-profile verdict and the platforms carrying no durability claim

Build-cache output reuse is disabled so `clean acceptance` rebuilds from source.

## Module layout

| Project | Purpose |
|---|---|
| `ozimdb-api` | Public Java/JPMS API packages and the internal engine bootstrap |
| `ozimdb-internal-engine` | Internal engine composition and the sole engine provider |
| `ozimdb-internal-schema` | Schema/accessor implementation boundary |
| `ozimdb-internal-storage` | Durable storage boundary |
| `ozimdb-internal-query` | Query implementation boundary |
| `ozimdb-internal-history` | History implementation boundary |
| `ozimdb-internal-crypto` | Cryptographic integrity boundary |
| `ozimdb` | Non-exporting public aggregate |
| `ozimdb-cli` | Command-line entry-point module |
| `ozimdb-test-support` | Non-public test infrastructure and fault-driver contracts |
| `ozimdb-examples` | Example source module |
| `ozimdb-benchmarks` | Benchmark-only source set and JMH workload |

## Opening a database

`Database.open` and `DatabaseBuilder.open` run the same pipeline:

1. validate the configuration,
2. run the static platform preflight, which fails closed on Windows with
   `DURABILITY_UNSUPPORTED` before any directory, lease, probe, or write,
3. resolve exactly one engine provider through the single explicit service
   bootstrap, failing with `INVALID_CONFIGURATION` when zero or several
   providers are resolvable,
4. apply the declared module-opening policy, delegating a valid opening to the
   internal schema module and failing with `MODULE_NOT_OPEN` when a declared
   package is not open to `ozimdb.api`,
5. delegate to the engine, which classifies the path, acquires the Directory
   Lease, probes the filesystem under that lease, and publishes the durable
   genesis checkpoint and initial `MANIFEST` before returning a handle.

A consumer requires the `ozimdb` aggregate module and never an internal
implementation module. Sessions and their read/write transactions are
implemented: a read transaction pins one immutable committed snapshot, writers
serialize fairly behind `writerTimeout`, a write transaction keeps a private
overlay, and sessions and transactions are thread-confined. Safe creation,
reopen of a valid database, and close are implemented.
