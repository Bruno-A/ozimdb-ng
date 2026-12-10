# 13: Record/POJO hydration and API-mediated JPMS opening

**What to build:** Public records and POJOs hydrate through their exact constructors and fields, including named-module applications, while preserving managed identity.

**Blocked by:** 12 — Durable schema descriptors, bindings, and canonical value codec.

**Governed by:** [JPMS Reflection Hydration](../../ozimdb-mvp/issues/02-jpms-reflection-hydration.md), [Hydration Spike](../../ozimdb-mvp/issues/06-hydration-spike.md), [Schema Hydration Metadata](../../ozimdb-mvp/issues/26-schema-hydration-metadata.md), [Named-Module Accessor Extraction](../../ozimdb-mvp/issues/29-named-module-accessor-extraction.md).

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [ ] Records use exact canonical constructors; POJOs use accessible no-arg construction followed by persisted-field writes.
- [ ] Transaction-scoped identity maps preserve shared managed references and OID identity without using domain `equals`/`hashCode`.
- [ ] `ModuleOpeningPolicy` delegates private-state opening to the internal schema module; missing opens produce actionable `MODULE_NOT_OPEN` errors.
- [ ] Named-module tests cover exported/private packages, correct/wrong/missing opens, classloaders/module layers, and absence of internal-module or JVM-flag workarounds.
- [ ] Startup re-registration reconstructs runtime bindings without persisting accessor names; classloader conflicts fail atomically.
- [ ] Hydration failure returns no partial root/list/map and leaves unaffected reads usable.

## Comments

- 2026-12-10: Follow-up from the ticket 06 code review. After reopen, `LogReplay` reconstructs the retained descriptors and objects but installs no Runtime Java Bindings, so `ReadTransaction.get` correctly fails `CLASS_NOT_REGISTERED` until an explicit re-registration. The only registration path is `WriteTransaction.schemas()`, and a rebind-only commit has no net mutation, so it is forced to `EMPTY_TRANSACTION`; the tracer's reopen evidence therefore re-registers inside a write transaction that also mutates. This ticket's startup re-registration must provide a path that publishes the Runtime Java Bindings after reopen so an ordinary read transaction can hydrate the durable state. Ticket 06's design is otherwise correct and its `ClassBinding`/`FieldBinding` shape is what this ticket rebuilds.
