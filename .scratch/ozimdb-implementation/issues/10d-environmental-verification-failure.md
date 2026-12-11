# 10d: The verification path reports an environmental failure

**What to build:** A read or provider failure during verification is reported as an environmental failure, never as fabricated corruption, and a segment that ends in a trailing zero region is an invalid record rather than a recoverable crash tail.

**Blocked by:** 10a — The storage seam takes the Integrity Mode.

**Governed by:** [Crash Test Matrix](../../ozimdb-mvp/issues/11-crash-test-matrix.md), [Java 17 Durability Semantics](../../ozimdb-mvp/issues/01-java17-durability-semantics.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [x] An injected read or provider failure during verification reports the environmental failure and never a corruption finding, a valid result, or a silent skip.
- [x] The seam-ownership decision is amended in the same change if the verification path needs a new durable-storage operation to carry the injected failure.
- [x] A segment that ends in a trailing zero region is an invalid record and is never treated as a recoverable crash tail or truncated silently.
- [x] `LogScanAcceptanceTest`, the suite the coverage index names for CO-17, runs the trailing-zero-region scenario in all three Integrity Modes.
- [x] The crash-matrix coverage index records CO-16 and CO-17 as three-mode evidence.

## Comments

- 2026-12-10: Split out of ticket 10 during the crash-matrix coverage sweep. These two rows are the only ones with no storage-level evidence at all: the verification path reads its artifacts outside the durable-storage seam, so no fixture can inject a read failure today, and no fixture builds a trailing zero region. The slice is blocked on 10a because it adds its scenarios to the same mutation-log fixture.

- 2026-12-11: The verification path now reads through the durable-storage seam. `DurableStorage` gains a `read` operation — deliberately not a durable operation for ordering purposes, since it changes no durable state — and the mutation-log scan, the authoritative-pair load, the identical-final checkpoint adoption, and the capability probe's read-back all read through it. The recording seam never logs a successful read and the fault driver records only its injected `BEFORE_READ` failure, so every durable-operation ordering assertion is unchanged. `LeaseAwareStorage` routes a `LOCK` read to the lease's dedicated channel, as it already did for write, truncate, and force, so the seam never opens a second descriptor on the lock artifact. [ADR 0014](../../../docs/adr/0014-durable-storage-seam-ownership.md) and the [Foundation signature addendum §9](../../../docs/api/foundation-signature-addendum.md) are amended in the same change; the qualified exports are unchanged and no public API surface moves.

- 2026-12-11: The read-failure scenario injects a before-read failure into the scan of a clean log in every mode, and the scan reports `IO_ERROR` — the environmental failure — in each mode: never a corruption finding, never a valid scan, never a silent skip. The same mapping carries the provider failure the matrix names beside the read failure, because the scan's digest provider already reports `IO_ERROR` when the runtime provides no SHA-256. `FaultDriverContractAcceptanceTest` proves the driver boundary itself, and `TestSupportIsolationAcceptanceTest` pins `BEFORE_READ` in the accepted fault-event contract.

- 2026-12-11: A segment ending in a trailing zero region is now classified `INVALID_FRAME` at the frame boundary in every case: the scan checks the short-tail branch before treating fewer than four remaining bytes as a partial final frame, and a zero frame length over an all-zero remainder reports the trailing zero region instead of the minimum-frame finding. The mutation-log fixture builds both a sixteen-byte and a three-byte zero region after the last committed frame, and `LogScanAcceptanceTest` asserts the invalid record in all three modes; `CrashTailRepairAcceptanceTest` adds the three-byte region to its fatal cases, proving `openRecovering` rejects it and leaves every source byte unchanged — no recoverable crash tail, no silent truncation.

- 2026-12-11: The [crash-matrix coverage index](../../../docs/testing/crash-matrix-coverage.md) records CO-16 and CO-17 as three-mode evidence. Its summary now reads eighty-seven rows with three-mode evidence and none with `NONE`-only evidence, so the Durable Core sweep is complete.

- 2026-12-11: Code-review follow-up. The two-axis review of `aecb166` found the production mapping correct but the CO-16 evidence attribution overstated, so the follow-up closes the gaps it named on the Spec axis: `CreationFaultAcceptanceTest` now injects a before-read failure into a reopen and proves the authoritative-pair load reports public `IO_ERROR` in all three modes and retries cleanly with the manifest unchanged; the mutation-log fixture's last corruption case removes the SUN digest provider in its child JVM and the scan reports `IO_ERROR`; `DirectoryLease.read()` fails closed on a short read instead of returning a truncated array; and the duplicated trailing-zero finding in `LogScanner` is one helper. The review also questioned routing the capability-probe and checkpoint-adoption reads through the seam; that widening stays — every seam-adjacent read goes through the one injectable boundary — and [ADR 0014](../../../docs/adr/0014-durable-storage-seam-ownership.md) now says so. `./gradlew clean acceptance` and `./gradlew qualifiedAcceptance` pass (379 acceptance tests).

- 2026-12-11: `./gradlew clean acceptance` and `./gradlew qualifiedAcceptance` pass (377 acceptance tests).

- 2026-12-11: Evidence table. Every ticked requirement names the suite that proves it; the guardrail is `TicketEvidenceAcceptanceTest`.

| Requirement | Evidence |
| --- | --- |
| An injected read or provider failure during verification reports the environmental failure and never a corruption finding, a valid result, or a silent skip. | `LogScanAcceptanceTest`, `CreationFaultAcceptanceTest`, `FaultDriverContractAcceptanceTest` |
| The seam-ownership decision is amended in the same change if the verification path needs a new durable-storage operation to carry the injected failure. | `TestSupportIsolationAcceptanceTest`, `LogScanAcceptanceTest` |
| A segment that ends in a trailing zero region is an invalid record and is never treated as a recoverable crash tail or truncated silently. | `LogScanAcceptanceTest`, `CrashTailRepairAcceptanceTest` |
| `LogScanAcceptanceTest`, the suite the coverage index names for CO-17, runs the trailing-zero-region scenario in all three Integrity Modes. | `LogScanAcceptanceTest` |
| The crash-matrix coverage index records CO-16 and CO-17 as three-mode evidence. | `LogScanAcceptanceTest`, `CreationFaultAcceptanceTest`, `CrashTailRepairAcceptanceTest`, `FaultDriverContractAcceptanceTest` |
