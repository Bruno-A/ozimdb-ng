# Coding Standards

The judgement calls the reviewer enforces. Everything mechanical already has a
deterministic check; the last section says which, so review attention does not
spend itself re-checking by eye.

## Contract first

An accepted contract outranks the code. When an implementation must diverge, the
same change amends the contract (or the addendum that refines it) and says why.
A change to the public error taxonomy amends
`docs/api/public-api-contract.md` in that same change: a ticket comment records
the divergence, it does not amend the contract. Name the clause a descriptor or
signature implements when the link is not obvious.

## Public API

- A public member's javadoc names every failure a caller can observe, including
  the unchecked exceptions of `org.ozim.db.api.exception`. Changing what an
  operation can throw is a javadoc change.
- The public surface grows only together with a regenerated baseline and a
  cleared `additions: []` assertion in the same change.
- Engine-owned values keep non-public constructors and accessors. The engine
  reads and creates them through `org.ozim.db.api.internal.ApiInternals`; no
  public member exists for engine convenience.
- A diagnostic a user must act on carries the action, not only the failure name:
  `opens <package> to ozimdb.api`, `require the ozimdb aggregate`.

## Durability outcomes

- A durable operation reports a definitive failure only when the failure
  happened before the bytes that make the outcome observable were written. Once
  those bytes are written, the outcome is ambiguous whatever the later force,
  rename, or sync did, so the operation reports the ambiguous code and poisons
  the handle. The force sites around one append are separate outcomes: the
  failure of a force before the terminal bytes are written leaves the terminal
  absent, and the failure of a force after them leaves the terminal present but
  unproved.
- A failure that provably had no effect is definitive; a failure whose effect
  cannot be proved is ambiguous. The two never share a code.
- A handle that failed definitively re-reports that same definitive cause and
  never reports the code reserved for a closed handle; a poisoned handle keeps
  the original failure as the cause of every later blocked operation.
- A new publication or lease seam lands with its outcome table in the
  governing addendum: one row per boundary (seam operation × pre-effect /
  post-effect), each cell fault-injection-tested at that boundary. The
  durability rules above state the semantics; the table is how a seam proves
  it classified every boundary it introduces (retro 2026-12-15: tickets
  24/25's export/restore and offline-lease seams needed both crash cells
  written for them by review).
- Validate-then-stage: in registration and commit flows, every check that can
  reject the batch runs before any part of it is staged, so a late failure
  cannot publish a partial batch (ticket 16's retained-path check originally
  ran interleaved with staging and broke multi-class atomicity).

## Modules

- A descriptor changes only with the contract clause that authorises the change.
- An internal module exports a package only to the module that consumes it, and
  each qualified export names its single consumer. One accepted exception exists:
  `org.ozim.db.internal.storage.seam` is qualified-exported to both
  `ozimdb.internal.engine` and `ozimdb.test.support`, because
  [ADR 0014](docs/adr/0014-durable-storage-seam-ownership.md) makes the
  deterministic fault driver the seam's second real consumer. The exception is
  bounded to that package; any further two-consumer export needs its own accepted
  decision.
- Library modules declare no `opens`. Opening is mediated by the API and belongs
  to the application's descriptor.
- A production source approaching the 700-line ceiling is split by
  responsibility in the same change that would push it past roughly 600
  lines (extract a collaborator), not trimmed after the layout check fails
  at the gate: the extraction is design work and reads better unhurried.
  Count the lines of any touched source past roughly 600 in the slice that
  grows it — ticket 15 pushed one to 750 before the extraction landed.
  Enumerate the touched production sources from the diff, bridge files
  included: ticket 16 counted the schema/engine files it split and missed
  `ApiInternals` (686 lines before its bridges grew it past the ceiling).

## Tests

- A test asserts behaviour at a public or JPMS seam, never at internals. A JPMS
  fixture is a real named module on a real module path.
- Every checked ticket requirement has a named assertion in the acceptance suite;
  a checkbox without one is unproven.
- Derive negative cases from the governed decisions' normative sentences
  (must-not, only-when, never), not only from the ticket's checklist bullets:
  ticket 15's spec review found cross-wired record pairing and
  dispatch-locality gaps that checklist-derived tests missed. Enumerate the
  matrix rows against the classification inputs, especially where flattening
  or canonicalisation erases the distinguishing evidence: ticket 16's spec
  review found hierarchy field moves invisible in flattened descriptors.
- A suite joins the Windows CI job only after a green `windows-latest` run
  at the same revision proves it needs no durable open: inspection misses
  opens hidden in `@BeforeAll` fixtures and in child-JVM fixture drivers,
  and one opening method disqualifies its whole class unless selected by
  method (retro 2026-12-15: the integrity-extension fixtures and one
  builder `open()` test slipped through inspection).
- A change touching hydration, capture, or accessor resolution runs
  `NamedModuleHydrationAcceptanceTest` and `ModuleOpeningAcceptanceTest`
  targeted in the same slice: classpath suites cannot see JPMS opening
  regressions (ticket 15's field-read re-encoder broke closed-package public
  records until the named-module suite ran).
- A change to a seam or fault-vocabulary type updates every pinned contract list
  that names it (exact enum or set assertions in the acceptance suites) in the
  same change, and runs the owning package's suite before the full gate.
- A change that alters which error code a scenario surfaces searches the
  acceptance suites for pinned assertions by property key
  (`result.property("...")` expecting the old code) and runs those suites
  targeted: ticket 16's gate found two stale `SCHEMA_VERSION_CONFLICT` pins
  (adapter version, tracer drift) that targeted runs had not covered.
- A targeted run proves it ran the intended suite: with several `--tests`
  patterns the build passes if any one matches, so a wrong-package pattern
  silently runs nothing (ticket 16's layout run named `org.ozimdb.storage`
  while the test lives in `org.ozimdb.buildsupport`). Take the fully-qualified
  name from the file path and check the results XML test count is non-zero.
  The acceptance task enforces the zero-match half mechanically
  (`verifyAcceptanceTestPatterns` fails when a `--tests` pattern matches no
  compiled class); the XML count check still proves the intended suite ran
  with the intended count.
- A required test fails loudly when its prerequisite is missing. It never skips,
  samples down, or demotes itself to a warning.
- A between-instant in a test is derived from observed timestamps
  (`first.plus(Duration.between(first, second).dividedBy(2))`), never by
  averaging clock components (epoch seconds and nanoseconds separately): the
  average can land outside the interval it meant to split (retro 2026-12-15,
  ticket 24's merger-caught flake).
- A rule enforced at one layer (codec encode/decode, registration-time static
  validation, log/checkpoint replay validation) is checked at every other layer
  that accepts the same artifact before the change is accepted; review
  enumerates the accepting layers for any new validation.
- A mode-scoped assertion names the mode it does not apply to and why; an early
  return inside a shared loop reads as a pass.
- A fixture that takes an option with a default echoes the value it actually
  ran in, and the suite asserts the echo: an option silently dropped back to
  its default (`mode=NONE`) otherwise passes in every mode while proving one.
- Retained evidence stays byte-for-byte reproducible: no timestamps, absolute
  paths, or hashes in generated manifests. Benchmark baseline manifests are
  the exception: their SHA-256 pins are the retention record the benchmark
  decisions require.
- Evidence parsers fail closed: a missing or mistyped field throws, never
  defaults to a benign value (an `instanceof Boolean` check that reads
  missing as clean is a false green waiting for a renamed field; parse
  through the throwing helper).
- Verify a pinned dependency's capability in the artifact itself
  (`--help`, `javap`, jar contents) before designing around a flag or API,
  and probe with the smallest invocation first: ticket 30 designed around a
  JMH `-ci` option that pinned JMH 1.37 does not have (the interval is
  hardcoded in `Result`), and the correction reached the maintainer as a
  decision on a false premise.
- A long evidence run (VM trials, full benchmark bundles) is bound to one
  committed revision: freeze the code before launching. A mid-run rig or
  verifier fix needs an explicit provenance decision — rerun the affected rows
  at the same baseline with the deviation disclosed in the ticket, or rerun
  everything — never a silent edit under a running gate.
- VM-snapshot semantics differ from host process-kill semantics for unforced
  writes: a frame still in the guest page cache is discarded with RAM at the
  snapshot, where a killed host process leaves the cache intact. Tune park
  boundaries in the rig itself (host tuning proves runner mechanics only), and
  force or settle guest state that must survive the snapshot point.

## Examples and test support

- Examples compile from the Foundation on, and behave from their own milestone.
  They require the aggregate, open to `ozimdb.api`, and never name an internal
  module.
- Test-support contracts stay outside the production graph. No production module
  requires `ozimdb.test.support`.

## Already enforced by automation

The named check owns each of these; do not re-review them by eye.

- Banned JVM workarounds (`Unsafe`, `jdk.internal`, `sun.reflect`,
  `--add-opens`): `BuildSkeletonAcceptanceTest`.
- Overflow-shaped bounds comparisons (`position + length > limit`):
  `BoundsArithmeticAcceptanceTest`.
- Production sources over 700 lines: `JavaSourceLayoutAcceptanceTest`.
- API additions and removals, closed enums: `checkApiCompatibility` and
  `ApiManifestAcceptanceTest`. The Gradle task alone passes with additions
  (they are additive-compatible); `additions: []` is enforced by
  `ApiManifestAcceptanceTest` reading the task's report, so verify additions
  there or in the report file, never from the task's exit alone.
- Descriptor shapes, exports, uses/provides, unintended `opens`:
  `ModuleDescriptorContractAcceptanceTest` and `module-manifest.json`.
- Package documentation keywords: `PackageDocumentationAcceptanceTest`.
- Deterministic manifests: `ModuleManifestAcceptanceTest` and
  `ApiManifestAcceptanceTest`.
- Evidence retention: `verifyAcceptanceEvidence`.
- The acceptance task declaring every artifact it hands to a suite as an input:
  `verifyAcceptanceInputs`.
- A `MutationLogFailure` constant nothing throws, and an engine branch over a
  constant nothing throws: `MutationLogFailureTaxonomyAcceptanceTest`.
- An implementation ticket that names no governing decision, or a governing
  decision that does not exist: `TicketEvidenceAcceptanceTest`.
- Dependency checksums on fresh download/resolution: STRICT
  `verification-metadata.xml` (a warm local cache does not re-verify; the
  fresh-cache CI build is the proof — run `--refresh-dependencies` locally
  before pushing lockfile changes, see `AGENTS.md`).
