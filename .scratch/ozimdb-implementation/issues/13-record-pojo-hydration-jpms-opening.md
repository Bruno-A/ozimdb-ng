# 13: Record/POJO hydration and API-mediated JPMS opening

**What to build:** Public records and POJOs hydrate through their exact constructors and fields, including named-module applications, while preserving managed identity.

**Blocked by:** 12 — Durable schema descriptors, bindings, and canonical value codec.

**Governed by:** [JPMS Reflection Hydration](../../ozimdb-mvp/issues/02-jpms-reflection-hydration.md), [Hydration Spike](../../ozimdb-mvp/issues/06-hydration-spike.md), [Schema Hydration Metadata](../../ozimdb-mvp/issues/26-schema-hydration-metadata.md), [Named-Module Accessor Extraction](../../ozimdb-mvp/issues/29-named-module-accessor-extraction.md).

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [x] Records use exact canonical constructors; POJOs use accessible no-arg construction followed by persisted-field writes.
- [x] Transaction-scoped identity maps preserve shared managed references and OID identity without using domain `equals`/`hashCode`.
- [x] `ModuleOpeningPolicy` delegates private-state opening to the internal schema module; missing opens produce actionable `MODULE_NOT_OPEN` errors.
- [x] Named-module tests cover exported/private packages, correct/wrong/missing opens, classloaders/module layers, and absence of internal-module or JVM-flag workarounds.
- [x] Startup re-registration reconstructs runtime bindings without persisting accessor names; classloader conflicts fail atomically.
- [x] Hydration failure returns no partial root/list/map and leaves unaffected reads usable.

## Comments

- 2026-12-10: Follow-up from the ticket 06 code review. After reopen, `LogReplay` reconstructs the retained descriptors and objects but installs no Runtime Java Bindings, so `ReadTransaction.get` correctly fails `CLASS_NOT_REGISTERED` until an explicit re-registration. The only registration path is `WriteTransaction.schemas()`, and a rebind-only commit has no net mutation, so it is forced to `EMPTY_TRANSACTION`; the tracer's reopen evidence therefore re-registers inside a write transaction that also mutates. This ticket's startup re-registration must provide a path that publishes the Runtime Java Bindings after reopen so an ordinary read transaction can hydrate the durable state. Ticket 06's design is otherwise correct and its `ClassBinding`/`FieldBinding` shape is what this ticket rebuilds.

- 2026-12-14: Implemented record/POJO hydration with API-mediated JPMS opening and startup re-registration. Registration validates construction shape without executing constructors: records require every component exactly once and their exact canonical constructor shape, concrete POJOs require an accessible no-arg constructor and writable persisted fields, and inaccessible shape in a named module fails with actionable `MODULE_NOT_OPEN` (record components are exempt from the final-POJO-field rejection; POJOs keep it). `GraphHydration` is now graph-wide two-phase — reachable objects are discovered, POJO shells are preallocated into the OID identity map, records are constructed lazily through their exact canonical constructors in record-dependency order, and POJO fields are filled last — so shared references keep one instance by OID (never domain equality), POJO-broken record cycles close, record-only cycles fail closed with `UNSUPPORTED_GRAPH_CYCLE`, and constructor rejection (`CONSTRUCTOR_REJECTED`) returns no partial root while unaffected reads in the same snapshot stay usable. Read transactions now also cache one hydrated instance per OID per transaction, mirroring the write overlay. `DatabaseBuilder.schema(SchemaDefinition)` is the one additive public member (baseline regenerated in the same change): at open, after replay and before log recovery, startup definitions resolve rebind-only against the retained catalog (`StartupRegistration`), publishing in-memory Runtime Java Bindings with no durable record and no consumed transaction; drift keeps `SCHEMA_VERSION_CONFLICT`, while a missing retained descriptor, a Class ID retained for another name, duplicate startup types, or two definitions resolving to one Class ID from different classloaders/module layers fail the open atomically with the lease released. Contract amendments land in the same change: `public-api-contract.md` (builder surface, startup semantics, record-selection note), foundation addendum §9.6, and the delivery handoff paragraph. Deferred by design: full cycle/delete validation (14), omission markers, accessor-only record matching, and constructor normalization fidelity (15). A negative startup-layer `MODULE_NOT_OPEN` probe is not pinned separately because module openings are JVM-global and irreversible in one process, so the shared registration probe is proven at write-transaction registration instead. Deviation from the closing checklist: `./gradlew qualifiedAcceptance` fails on the revision pin alone — the 369 qualified trials are recorded at `5695b68` and any later revision is unevidenced by design; rerunning the rig is a separate operator run (ticket 29), so Durable Core qualification is not re-claimed at this revision.

- 2026-12-14: `./gradlew clean acceptance` passes with 455 tests and `./gradlew checkApiCompatibility` reports no additions (part of the acceptance gate, baseline regenerated with the one additive `DatabaseBuilder.schema` member in the same change).

- 2026-12-14: Evidence table. Every ticked requirement names its proving suite(s).

| Requirement | Evidence |
| --- | --- |
| Records use exact canonical constructors; POJOs use accessible no-arg construction followed by persisted-field writes. | `HydrationAcceptanceTest`, `NamedModuleHydrationAcceptanceTest` |
| Transaction-scoped identity maps preserve shared managed references and OID identity without using domain `equals`/`hashCode`. | `HydrationAcceptanceTest`, `GraphSchemaAcceptanceTest` |
| `ModuleOpeningPolicy` delegates private-state opening to the internal schema module; missing opens produce actionable `MODULE_NOT_OPEN` errors. | `NamedModuleHydrationAcceptanceTest`, `ModuleOpeningAcceptanceTest` |
| Named-module tests cover exported/private packages, correct/wrong/missing opens, classloaders/module layers, and absence of internal-module or JVM-flag workarounds. | `NamedModuleHydrationAcceptanceTest`, `ModuleOpeningAcceptanceTest` |
| Startup re-registration reconstructs runtime bindings without persisting accessor names; classloader conflicts fail atomically. | `HydrationAcceptanceTest`, `NamedModuleHydrationAcceptanceTest` |
| Hydration failure returns no partial root/list/map and leaves unaffected reads usable. | `HydrationAcceptanceTest` |
