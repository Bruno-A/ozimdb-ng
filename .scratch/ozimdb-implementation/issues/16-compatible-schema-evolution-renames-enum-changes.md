# 16: Compatible schema evolution, renames, and enum changes

**What to build:** Existing databases tolerate compatible model changes lazily while preserving historical schemas and requiring explicit migration for unsafe changes.

**Blocked by:** 12 — Durable schema descriptors, bindings, and canonical value codec; 13 — Record/POJO hydration and API-mediated JPMS opening; 14 — Structural containers, managed identity, cycles, and delete integrity; 15 — Omission, final-field, constructor, and adapter fidelity.

**Status:** ready-for-agent

**Milestone:** Graph/Schema

- [ ] Added fields receive Java defaults, removed fields are ignored on current reads but retained historically, and `int` to `long` widening is transparent.
- [ ] Explicit class/field renames retain stable IDs and update current bindings without rewriting historical descriptors.
- [ ] Enum additions are compatible; enum renames/removals require migration and preserve historical raw names.
- [ ] Reference-target, hierarchy, adapter identity/version, collection-kind, and other unsafe changes fail with `MIGRATION_REQUIRED` unless an explicit path is supplied.
- [ ] Reads use snapshot-pinned schema versions; evolved objects move to the latest schema only on their next explicit write.
