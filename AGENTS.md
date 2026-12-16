## Agent skills

### Issue tracker

Issues are tracked as local markdown files under `.scratch/`. See `docs/agents/issue-tracker.md`.

### Triage labels

The five canonical triage roles use their default label names. See `docs/agents/triage-labels.md`.

### Domain docs

Domain documentation uses a single-context layout. See `docs/agents/domain.md`.

### Serena (MCP / JDT.LS)

Serena is declared in `opencode.json` (local server on 127.0.0.1:9121, started with `serena-up ozimdb-ng`). In this harness, use Serena for symbol and reference queries; use the built-in read/edit tools for file contents and edits (REPL string escaping made Serena edits unreliable, tested 2026-12-11). Known limitation: `find_implementations` returns `[]` for the `org.ozim.db.api.internal` interfaces (`EngineProvider`, `ReflectiveTarget`) — a JDT.LS-side empty answer, not a Serena indexing problem. Use `find_referencing_symbols` instead: it includes the implementing class and its `implements` clause. Generic name_paths need their type parameters (`Predicate<T>`). This paragraph is the authoritative summary; Serena memory `jdtls-find-implementations-limitation` (`.serena/memories/`, local) keeps only the proof, controls, and retest procedure behind it.

## Coding standards

Review-enforced judgement calls live in `CODING_STANDARDS.md`; mechanical rules have checks.

## Contracts

The accepted behaviour lives in the decision tree under `.scratch/ozimdb-mvp/`: `spec.md` is the consolidated contract and `issues/` holds the per-decision tickets. The exact public surface — packages, signatures, error codes, and the mapping from an internal failure to a public `ErrorCode` — is in [docs/api/public-api-contract.md](docs/api/public-api-contract.md). Read the decision tickets that govern the behaviour you are changing, not only the implementation ticket.

## Module map

Production modules live at the repository root, one directory per module (`ozimdb-api`, `ozimdb-internal-schema`, `ozimdb-internal-engine`, `ozimdb-internal-storage`, `ozimdb-internal-crypto`, `ozimdb-internal-query`, `ozimdb-internal-history`, `ozimdb-test-support`, plus aggregates `ozimdb`, `ozimdb-cli`, `ozimdb-examples`, `ozimdb-benchmarks`). The schema codec is `ozimdb-internal-schema/src/main/java/org/ozim/db/internal/schema/codec` and its runtime sits beside it under `.../runtime`; engine wiring is `ozimdb-internal-engine/src/main/java/org/ozim/db/internal/engine`. Acceptance tests live in `src/acceptanceTest/java/org/ozimdb/storage` with their inline fixture sources beside them.

## Acceptance fixtures

Acceptance fixtures, the named-module harness, and test-side seam hooks: `docs/testing/jpms-fixture-harness.md` — read before adding or changing fixture scenarios, inline fixture sources, or harness/seam hooks.

## Parallel worktrees

Set `TMPDIR=<worktree>/tmp` for Gradle/JMH runs in parallel worktrees: JMH's lock lives in the shared `java.io.tmpdir` (`/tmp/jmh.lock`) and collides across worktrees (retro 2026-12-15).

## Frozen runs

Frozen benchmark/qualified runs (`benchmarkFull` baselines, qualified VM trials) launch only on a clean tree with zero repository edits until they complete; the Full benchmark parts fail fast on a dirty tree (retro 2026-12-16, ticket 30).

## Dependencies

Before pushing a dependency or lockfile change (`gradle/verification-metadata.xml`, `gradle.lockfile`, a version in `build.gradle.kts`), run `./gradlew --refresh-dependencies compileAcceptanceTestJava`: STRICT dependency verification only bites on fresh download/resolution, and the warm local cache masks missing entries that CI then fails on (retro 2026-12-15, `junit-bom` POM).

## Git workflow

This is an early-phase greenfield project. Work and commit directly on `main` unless the user requests a different branch.
