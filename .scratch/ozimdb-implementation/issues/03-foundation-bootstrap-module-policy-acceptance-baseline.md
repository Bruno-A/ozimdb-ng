# 03: Foundation bootstrap, module policy, and acceptance baseline

**What to build:** A modular consumer resolves the engine through the public aggregate, uses API-mediated opening policy, and receives the Windows strict-durability preflight failure without filesystem side effects.

**Blocked by:** 02 — Exact public API, immutable values, builders, and errors.

**Status:** ready-for-agent

**Milestone:** Foundation

- [ ] Module descriptors exactly match the accepted public exports, qualified internal exports, service uses/provides, and non-exporting aggregate.
- [ ] Exactly one engine provider is required; zero or multiple providers fail with `INVALID_CONFIGURATION`, and no second service bootstrap exists.
- [ ] JPMS tests cover exported/opened packages, unnamed modules, API-mediated model opening, missing/wrong-target opens, and absence of unsafe workarounds.
- [ ] Test-support fault-driver contracts compile without leaking into public API; JMH stays benchmark-only and all example sources compile.
- [ ] Windows strict open fails with `DURABILITY_UNSUPPORTED` before directory, lease, probe, or authoritative writes.
- [ ] Clean acceptance passes and retains Foundation API, module, compatibility, and environment evidence.
