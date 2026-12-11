# 10d: The verification path reports an environmental failure

**What to build:** A read or provider failure during verification is reported as an environmental failure, never as fabricated corruption, and a segment that ends in a trailing zero region is an invalid record rather than a recoverable crash tail.

**Blocked by:** 10a — The storage seam takes the Integrity Mode.

**Governed by:** [Crash Test Matrix](../../ozimdb-mvp/issues/11-crash-test-matrix.md), [Java 17 Durability Semantics](../../ozimdb-mvp/issues/01-java17-durability-semantics.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] An injected read or provider failure during verification reports the environmental failure and never a corruption finding, a valid result, or a silent skip.
- [ ] The seam-ownership decision is amended in the same change if the verification path needs a new durable-storage operation to carry the injected failure.
- [ ] A segment that ends in a trailing zero region is an invalid record and is never treated as a recoverable crash tail or truncated silently.
- [ ] `LogScanAcceptanceTest`, the suite the coverage index names for CO-17, runs the trailing-zero-region scenario in all three Integrity Modes.
- [ ] The crash-matrix coverage index records CO-16 and CO-17 as three-mode evidence.

## Comments

- 2026-12-10: Split out of ticket 10 during the crash-matrix coverage sweep. These two rows are the only ones with no storage-level evidence at all: the verification path reads its artifacts outside the durable-storage seam, so no fixture can inject a read failure today, and no fixture builds a trailing zero region. The slice is blocked on 10a because it adds its scenarios to the same mutation-log fixture.
