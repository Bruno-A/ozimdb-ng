# OZimDB

OZimDB is an embedded object database for Java 17. It persists Java object
graphs in a JVM-owned local directory with durable history and
snapshot-consistent reads: SWMR transactions, schema registration and
evolution, typed queries and indexes, three integrity modes, offline
reconstruction/export/State Restore, and a `verify`/`export`/`restore` CLI.
The public contract is [docs/api/public-api-contract.md](docs/api/public-api-contract.md),
the domain vocabulary is [GLOSSARY.md](GLOSSARY.md), and the architectural
decisions are the numbered series under [docs/adr/](docs/adr).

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

- `clean acceptance` compiles every module and source set, runs the black-box acceptance tests and the benchmark Smoke workload, verifies retained evidence, and writes `build/evidence/acceptance.json`. Benchmark Smoke runs without numerical performance assertions: slowness alone never fails the gate before numerical thresholds are separately approved.
- `qualifiedAcceptance` reruns acceptance, then verifies the qualified real-platform trial evidence against the pinned profile in `docs/testing/qualified-profile.json` and writes `build/evidence/qualified-acceptance.json` and `build/evidence/unsupported-platforms.json`. It fails listing every gap until each applicable cell holds at least three independent passed VM-snapshot trials at the same clean Git revision; see `docs/testing/qualified-linux-profile.md` and `tools/qualified-vm/run_trials.py`.
- `benchmarkFull -PbenchmarkRun=1|2|3` runs one Full baseline run on a clean working tree (three JMH forks, every benchmark family under all three Integrity Modes, scenario-group and mode order rotated by run index; the run fails fast on a dirty tree) and writes raw JSON/text results per part plus `build/evidence/benchmark-full-evidence-run<N>.json` and a per-run environment snapshot. Three runs at one clean revision form a retained baseline set; see `docs/testing/final-evidence.md`.

Acceptance evidence includes:

- `environment.json` — Git revision, Gradle/wrapper/JDK details, target release, and requested tasks
- `build-model.json` — task wiring, source sets, dependency policy, and benchmark isolation
- `test-results/` — machine-readable JUnit XML
- `benchmark-smoke.json` and `benchmark-smoke-evidence.json`
- `benchmark-smoke.txt` — raw JMH text output
- `acceptance.json` — final gate summary
- `api-manifest.json`, `module-manifest.json`, and `api-compatibility.json` — the deterministic public API and module lists and the compatibility verdict against the Foundation baseline
- `qualified-acceptance.json` and `unsupported-platforms.json` — the qualified-profile verdict and the platforms carrying no durability claim

Build-cache output reuse is disabled so `clean acceptance` rebuilds from source.

Release artifacts are reproducibly packaged from the fixed source and
toolchain (pinned Gradle wrapper, Java 17 `--release 17`, strictly verified
and locked dependencies): every shipped module jar has sorted entries, one
normalized timestamp on every entry, and a manifest carrying only
`Manifest-Version`. The shipped modules' lockfiles report no third-party
runtime dependency; JUnit 5 is confined to the acceptance classpaths and
JMH to the benchmark classpaths.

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
| `ozimdb-examples` | The seven examples, each run in acceptance against the public API |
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
reopen of a valid database, and close are implemented, together with schema
registration and evolution, graph persistence and hydration, queries and
indexes, the three integrity modes, and the offline history surface
(verification, reconstruction, materialization, export, and State Restore).

## Examples

All seven examples compile and run in acceptance on a real module path,
requiring only the `ozimdb` aggregate and opening only to `ozimdb.api`, with
no internal-module or JVM opening workarounds:

1. Basic CRUD with explicit transactions (`BasicCrudExample`)
2. Query and index use (`QueryAndIndexExample`)
3. Schema evolution with an Upcaster (`SchemaEvolutionUpcasterExample`)
4. Supported cyclic graph persistence (`CyclicGraphExample`)
5. Signed integrity configuration and verification (`SignedIntegrityExample`)
6. Offline verify, reconstruct, export, and State Restore (`OfflineHistoryExample`)
7. A modular application with a qualified-open callsite and a
   `ModuleOpeningPolicy` model opening (`ModularApplicationExample`)

## CLI

The `ozimdb.cli` module (`org.ozim.db.cli.Main`) is a thin subprocess over
the shared offline API: `verify` prints the deterministic Verification
Report JSON, `export` publishes only through the API and keeps stdout empty,
and `restore` prints the deterministic Restore Result JSON. Exit codes are
fixed by public contract §10.4: `0` success, `1` unexpected internal
failure, `2` usage error, `3` source/integrity/target failure, and `4`
output/destination/publication failure (including Windows
`DURABILITY_UNSUPPORTED`).

## Platform support

The only durability profile is `strictLocal()`. The strict-local claim is
limited to Linux x86-64 with a pinned OpenJDK 17 patch and a named qualified
local filesystem/device profile; the qualified profile, its trial evidence,
and the unsupported-platform list are recorded in
`docs/testing/qualified-linux-profile.md` and `build/evidence/`. Windows
strict durable open, export, and restore fail fast with
`DURABILITY_UNSUPPORTED` before any filesystem side effect, while read-only
offline verification, reconstruction, and materialization remain available
without a durability claim. tmpfs, network filesystems, FUSE, removable
storage, and unqualified virtual storage carry no strict durability claim.
The retained qualified trial evidence is bound to the revision it was
recorded at, so `qualifiedAcceptance` at a later revision reports the new
revision as unevidenced until the rig reruns.

## Known limitations

- Record-only and container-only cycles are unsupported; every guaranteed
  cycle must contain a supported POJO shell. Persisted final POJO fields
  are unsupported at registration.
- Structural containers (`List`, `Set`, `Map`, arrays, `Optional`) carry no
  durable identity: container aliasing is not preserved.
- There is no SecurityManager compatibility guarantee, no SQL or text query
  language, no network or client-server mode, no multi-process writers, no
  unique constraints, and no Java native serialization.
- Current state and indexes are memory-resident; datasets larger than the
  JVM heap and destructive mutation-log compaction are out of scope.
- No numerical performance targets or CI regression thresholds exist yet;
  benchmark Smoke in clean acceptance makes no numerical assertions, and
  Full-bundle baselines are empirical post-implementation work.
