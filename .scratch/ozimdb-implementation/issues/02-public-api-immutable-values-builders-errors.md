# 02: Exact public API, immutable values, builders, and errors

**What to build:** A Java 17 consumer can compile against the complete accepted OZimDB API and receive deterministic validation errors before opening a database.

**Blocked by:** 01 — Reproducible Gradle/Java 17/JPMS build skeleton.

**Governed by:** [Public API and Modules](../../ozimdb-mvp/issues/12-public-api-and-modules.md).

**Status:** ready-for-agent

**Milestone:** Foundation

- [x] Public packages, signatures, sealed hierarchies, records, interfaces, enums, identifiers, exceptions, and error-code sets match the accepted public API contract.
- [x] Database, integrity, offline, hydration, restore, schema, index, and module-opening builders are immutable and defensively copy inputs.
- [x] Null, negative-duration, blank-ID, malformed decimal, duplicate adapter/tokenizer, and invalid configuration cases produce the specified exceptions and codes.
- [x] Every public package has required documentation for scope, compatibility, null policy, threading, lifecycle, and extension rules.
- [x] API compatibility and machine-readable API/module manifest tasks establish the Foundation baseline.

## Comments

- 2026-11-27: Implemented the complete Foundation public API, immutable values/builders, structured exceptions, package documentation, and deterministic API/module manifests. Added the accepted signature addendum and committed compatibility baseline at `gradle/api/ozimdb-api-baseline.json`. `./gradlew clean acceptance` passes; runtime engine bootstrap, module opening, Windows preflight, and later behavioral milestones remain owned by issue 03 and subsequent tickets.

- 2026-12-10: Evidence table. Every ticked requirement names the suite that proves it; the guardrail is `TicketEvidenceAcceptanceTest`.

| Requirement | Evidence |
| --- | --- |
| Public packages, signatures, sealed hierarchies, records, interfaces, enums, identifiers, exceptions, and error-code sets match the accepted public API contract. | `ApiManifestAcceptanceTest`, `SchemaApiShapeAcceptanceTest`, `ExceptionCategoryAcceptanceTest` |
| Database, integrity, offline, hydration, restore, schema, index, and module-opening builders are immutable and defensively copy inputs. | `CoreDatabaseBuilderAcceptanceTest`, `IntegrityContractAcceptanceTest`, `OfflineHistoryContractAcceptanceTest`, `SchemaBuilderImmutabilityAcceptanceTest`, `IndexConstructionAcceptanceTest`, `ConfigModuleOpeningPolicyAcceptanceTest` |
| Null, negative-duration, blank-ID, malformed decimal, duplicate adapter/tokenizer, and invalid configuration cases produce the specified exceptions and codes. | `SchemaValueImmutabilityAcceptanceTest`, `CoreDatabaseBuilderAcceptanceTest`, `ExceptionCategoryAcceptanceTest` |
| Every public package has required documentation for scope, compatibility, null policy, threading, lifecycle, and extension rules. | `PackageDocumentationAcceptanceTest` |
| API compatibility and machine-readable API/module manifest tasks establish the Foundation baseline. | `ApiManifestAcceptanceTest`, `ModuleManifestAcceptanceTest` |
