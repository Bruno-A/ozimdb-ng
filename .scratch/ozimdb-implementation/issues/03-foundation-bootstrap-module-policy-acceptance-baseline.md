# 03: Foundation bootstrap, module policy, and acceptance baseline

**What to build:** A modular consumer resolves the engine through the public aggregate, uses API-mediated opening policy, and receives the Windows strict-durability preflight failure without filesystem side effects.

**Blocked by:** 02 — Exact public API, immutable values, builders, and errors.

**Governed by:** [Public API and Modules](../../ozimdb-mvp/issues/12-public-api-and-modules.md), [Windows Directory Durability Posture](../../ozimdb-mvp/issues/15-windows-directory-durability.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** Foundation

- [x] Module descriptors exactly match the accepted public exports, qualified internal exports, service uses/provides, and non-exporting aggregate.
- [x] Exactly one engine provider is required; zero or multiple providers fail with `INVALID_CONFIGURATION`, and no second service bootstrap exists.
- [x] JPMS tests cover exported/opened packages, unnamed modules, API-mediated model opening, missing/wrong-target opens, and absence of unsafe workarounds.
- [x] Test-support fault-driver contracts compile without leaking into public API; JMH stays benchmark-only and all example sources compile.
- [x] Windows strict open fails with `DURABILITY_UNSUPPORTED` before directory, lease, probe, or authoritative writes.
- [x] Clean acceptance passes and retains Foundation API, module, compatibility, and environment evidence.

## Comments

- 2026-12-06: Implemented the Foundation bootstrap. `ozimdb.api` gained the internal bootstrap package (`EngineProvider`, `EngineBootstrap`, `PlatformPreflight`, `ModuleOpening`, `ReflectiveTarget`, `ApiInternals`), the qualified export to `ozimdb.internal.engine`, and the single `uses`; `ozimdb.internal.engine` provides the sole `EngineProviderImpl`. `DatabaseBuilder.open()` now validates, runs the static platform preflight, resolves exactly one provider, applies the module-opening policy, and delegates to the engine. The engine reads the configuration and creates the engine-owned values through the same-module bridge, so the public API surface stays unchanged and the API manifest keeps zero additions.
- 2026-12-06: The JPMS acceptance tests run real named modules on a real module path in child JVMs: the descriptor contract, zero/one/multiple provider resolution, the Windows preflight (simulated with `-Dos.name` so the file system side-effect assertions stay real), the API-mediated opening with missing and wrong-target opens, the unnamed-module no-op, and the internal bridge. The module manifest now records `opens`, and the examples module ships the seven accepted examples.
- 2026-12-06: `ozimdb-test-support` gained the deterministic fault-driver contracts (injection modes, the durable-boundary events, visible and durable states, the narrow durable-storage seam, and the decorating driver) and depends only on the API. The owner of the production durable-storage seam stays open: the accepted descriptors fix the qualified exports, so the storage module cannot export a seam to the test modules yet. The Durable Core milestone owns that wiring.
- 2026-12-06: `./gradlew clean acceptance` and `./gradlew qualifiedAcceptance` pass. Qualified platform evidence remains explicitly `not-qualified` until the later platform gate. Durable creation, genesis publication, and the Directory Lease belong to ticket 05.

- 2026-12-10: Evidence table. Every ticked requirement names the suite that proves it; the guardrail is `TicketEvidenceAcceptanceTest`.

| Requirement | Evidence |
| --- | --- |
| Module descriptors exactly match the accepted public exports, qualified internal exports, service uses/provides, and non-exporting aggregate. | `ModuleDescriptorContractAcceptanceTest`, `ModuleManifestAcceptanceTest` |
| Exactly one engine provider is required; zero or multiple providers fail with `INVALID_CONFIGURATION`, and no second service bootstrap exists. | `EngineBootstrapAcceptanceTest` |
| JPMS tests cover exported/opened packages, unnamed modules, API-mediated model opening, missing/wrong-target opens, and absence of unsafe workarounds. | `ModuleOpeningAcceptanceTest`, `ConfigModuleOpeningPolicyAcceptanceTest`, `BuildSkeletonAcceptanceTest` |
| Test-support fault-driver contracts compile without leaking into public API; JMH stays benchmark-only and all example sources compile. | `TestSupportIsolationAcceptanceTest`, `FaultDriverContractAcceptanceTest`, `ExamplesCompilationAcceptanceTest` |
| Windows strict open fails with `DURABILITY_UNSUPPORTED` before directory, lease, probe, or authoritative writes. | `WindowsPreflightAcceptanceTest` |
| Clean acceptance passes and retains Foundation API, module, compatibility, and environment evidence. | `BuildSkeletonAcceptanceTest`, `ApiManifestAcceptanceTest`, `ModuleManifestAcceptanceTest` |
