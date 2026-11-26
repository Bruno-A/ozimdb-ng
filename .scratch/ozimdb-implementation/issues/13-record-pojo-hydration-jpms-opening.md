# 13: Record/POJO hydration and API-mediated JPMS opening

**What to build:** Public records and POJOs hydrate through their exact constructors and fields, including named-module applications, while preserving managed identity.

**Blocked by:** 12 — Durable schema descriptors, bindings, and canonical value codec.

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [ ] Records use exact canonical constructors; POJOs use accessible no-arg construction followed by persisted-field writes.
- [ ] Transaction-scoped identity maps preserve shared managed references and OID identity without using domain `equals`/`hashCode`.
- [ ] `ModuleOpeningPolicy` delegates private-state opening to the internal schema module; missing opens produce actionable `MODULE_NOT_OPEN` errors.
- [ ] Named-module tests cover exported/private packages, correct/wrong/missing opens, classloaders/module layers, and absence of internal-module or JVM-flag workarounds.
- [ ] Startup re-registration reconstructs runtime bindings without persisting accessor names; classloader conflicts fail atomically.
- [ ] Hydration failure returns no partial root/list/map and leaves unaffected reads usable.
