# Coding Standards

The judgement calls the reviewer enforces. Everything mechanical already has a
deterministic check; the last section says which, so review attention does not
spend itself re-checking by eye.

## Contract first

An accepted contract outranks the code. When an implementation must diverge, the
same change amends the contract (or the addendum that refines it) and says why.
Name the clause a descriptor or signature implements when the link is not
obvious.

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

## Tests

- A test asserts behaviour at a public or JPMS seam, never at internals. A JPMS
  fixture is a real named module on a real module path.
- Every checked ticket requirement has a named assertion in the acceptance suite;
  a checkbox without one is unproven.
- A required test fails loudly when its prerequisite is missing. It never skips,
  samples down, or demotes itself to a warning.
- Retained evidence stays byte-for-byte reproducible: no timestamps, absolute
  paths, or hashes in generated manifests.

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
  `ApiManifestAcceptanceTest`.
- Descriptor shapes, exports, uses/provides, unintended `opens`:
  `ModuleDescriptorContractAcceptanceTest` and `module-manifest.json`.
- Package documentation keywords: `PackageDocumentationAcceptanceTest`.
- Deterministic manifests: `ModuleManifestAcceptanceTest` and
  `ApiManifestAcceptanceTest`.
- Evidence retention: `verifyAcceptanceEvidence`.
