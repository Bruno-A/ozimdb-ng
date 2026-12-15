# Platform Evidence: Claimed Profile, Exclusions, and Windows Posture

Status: ticket 29 (Qualified platform evidence and Windows CI posture), under
[Milestone Acceptance Gates](../../.scratch/ozimdb-mvp/issues/14-milestone-acceptance-gates.md),
[Java 17 Durability Semantics](../../.scratch/ozimdb-mvp/issues/01-java17-durability-semantics.md),
and [Windows Directory Durability Posture](../../.scratch/ozimdb-mvp/issues/15-windows-directory-durability.md).
This document separates what is proven in the repository from what only an
operator run on real hardware can prove. Nothing here claims qualification at a
revision the trials were not recorded at.

## The one claimed strict-local profile

The strict-local claim covers exactly one named profile, pinned machine-readably
in [qualified-profile.json](qualified-profile.json) and stated row by row in
[qualified-linux-profile.md](qualified-linux-profile.md): Linux x86-64, the pinned
OpenJDK 17 patch, the pinned kernel and CPU, ext4 on the guest virtual disk, and
`strictLocal`, driven by the VirtualBox rig with `--hostiocache=off`.
`QualifiedEvidenceAcceptanceTest` proves the document and the JSON name the same
subset (41 applicable rows, 123 cells, three independent trials per cell), and
`verifyQualifiedEvidence` checks every trial record against the pin, the Git
revision, and a clean tree before `qualifiedAcceptance` may report `qualified`.
The environment manifest records the runtime patch, OS, kernel, CPU, filesystem
type/device/mount options, heap/GC, JVM flags, Git revision, and Durability
Profile the pin is checked against.

A trial run at a later revision is not evidence for this revision: the 369
recorded trials belong to the ticket-11 baseline, and `qualifiedAcceptance`
fails on that pin alone at every later revision, by design. Re-claiming the
profile at a new revision is the operator run below, never an edit to old
records.

## Excluded from every strict durability claim

The following carry no strict-local claim and are listed in
`qualified-profile.json`, in the qualified profile document, and in every
`unsupported-platforms.json` the verifier writes:

- Windows strict durable open, export, and State Restore;
- tmpfs;
- network filesystems;
- FUSE;
- removable storage;
- unqualified virtual storage;
- Podman-container rigs (a container stop is a killed-process test, not
  power-loss evidence: the host kernel and page cache survive it).

Killed JVMs are not power-loss evidence on any profile. Deterministic fault
injection and real-platform qualification are separate layers; neither
substitutes for the other.

## Windows posture

Strict durability is excluded on Windows. `Database.open` fails in the platform
preflight, before the database directory, Directory Lease, capability probe, or
any authoritative file exists, with `DurabilityException` /
`DURABILITY_UNSUPPORTED` and reason `WINDOWS_DIRECTORY_SYNC_UNAVAILABLE`;
`export` and `restore` fail the same way before any temporary or destination
file is created. There is no Windows, administrative, or best-effort profile,
no elevation request, and no volume-wide flush workaround. Read-only offline
open, verification, reconstruction, and materialization carry no durability
claim.

The `windows-acceptance` job in `.github/workflows/acceptance.yml` runs that
posture on a real Windows host: it compiles everything and runs the suites that
do not require strict durable open (API construction and contract suites,
schema/codec vectors, query/index/integrity construction, crypto vectors), plus
the two `WindowsPreflightAcceptanceTest` fail-fast methods, which on a real
Windows host prove durable open fails before side effects without faking
`os.name`. `CiAcceptanceGuardrailTest` pins the job and its suite list.

Two deliberate exclusions inside that job, recorded so they are not mistaken
for passes:

- The third `WindowsPreflightAcceptanceTest` method fakes a supported platform
  and really opens a database. On a real Windows host the directory
  synchronization that open needs is exactly what Windows cannot provide, so
  that method remains a Linux-host proof and is not selected on Windows.
- Suites whose fixtures really open a database are not selected on Windows:
  the integrity-extension suite (its log-fixture child JVMs create real
  databases) and the one builder test that calls `open()` (selected by
  method everywhere else; on Windows the platform preflight fires before
  provider resolution, so its Linux expectation cannot hold there).
- The read-only offline suites are not selected on Windows. Their fixtures
  create source databases through strict durable open, so on a real Windows
  host they would fail at fixture creation, before reaching the offline
  behaviour they name. Running them on Windows needs source databases built
  from bytes without a durable open. Until that exists, the Windows read-only
  behaviour is proven on Linux under a faked `os.name` (tickets 24–26) at both
  the API and CLI seams, and no real-Windows execution claim is made for it.

## Operator runs (not repository evidence)

These runs produce evidence external to the repository. They are prerequisites
for the corresponding claims, in this order, and neither was performed by the
ticket-29 change itself:

1. **Qualified Linux rerun at a frozen revision.** Commit the code first and
   run on a clean tree: `./gradlew clean acceptance` (the rig stages its jars
   and log-fixture classes from that build), then
   `python3 tools/qualified-vm/run_trials.py stage`,
   `python3 tools/qualified-vm/run_trials.py setup` (re-baselines the guest
   at HEAD; the guest must present the pinned OpenJDK 17 patch, kernel, CPU,
   and ext4 device the pin names, or the pin must be re-established for a new
   guest baseline before trials), `python3 tools/qualified-vm/run_trials.py canary`
   (forced state must survive the snapshot cycle and cache-only state must
   not; no trial counts until the canary passes), and
   `python3 tools/qualified-vm/run_trials.py all` (369 trials: 41 rows × 3
   Integrity Modes × 3 independent VM-snapshot trials, hours-scale), finishing
   with `./gradlew qualifiedAcceptance` at that same clean revision. Requires
   VirtualBox 7.0.16 with the `ozimdb-qualified` guest and host I/O cache off.
   A mid-run rig or verifier fix needs an explicit provenance decision —
   rerun the affected rows at the same baseline with the deviation disclosed,
   or rerun everything — never a silent edit under a running gate. Remember
   the semantics gap the rig is tuned around: a VM snapshot discards the guest
   page cache with RAM, where a killed host process leaves the cache intact,
   so unforced frames can leave torn or zero regions the host-kill image did
   not have (the per-row verdicts in `qualified-linux-profile.md` carry this).
2. **Windows CI run.** Push the branch carrying the workflow to GitHub (or
   merge it) and let the `windows-acceptance` job run on `windows-latest`;
   retain its uploaded evidence artifact. Passing proves compilation, the
   Windows-safe suites, and fail-fast/no-side-effect durable open on a real
   Windows host. It proves no Windows durability claim and no real-Windows
   offline execution claim, for the reasons above.

Until both runs exist at the revision being claimed, the honest status is:
profile pin and exclusion list complete in the repository, Windows CI posture
defined and pinned in the repository, qualification at the current revision
not claimed.
