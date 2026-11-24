# JPMS Reflection Hydration

Type: research
Status: resolved
Blocked by:

## Question

Which Java 17 reflection strategies can hydrate records through canonical constructors and POJOs through accessible no-arg constructors in named modules without `--add-opens` or `sun.misc.Unsafe`, and what module declarations and public API constraints must callers follow?

## Answer

Use core reflection as the baseline hydration mechanism:

- Records: resolve ordered component types with `getRecordComponents()`, locate the exact canonical constructor, and invoke it with `Constructor.newInstance`.
- POJOs: invoke the concrete class's no-arg constructor, then populate persisted instance fields with `Field.set`.
- Require public registered types and public constructors as the normal contract. Private POJO fields require a qualified module-level `opens` directive; `exports` alone is insufficient.
- Prefer opening model packages to the public API module, then delegate the opening to the internal hydration module with `Module.addOpens`.
- Core reflection does not require a static read edge to every application module. `privateLookupIn` does require readability plus an opened package, so method handles are an optional optimization rather than an encapsulation bypass.
- Never fall back to `Unsafe`, `--add-opens`, or silent field omission when access is unavailable; fail registration with an actionable module/package diagnostic.

The research exposed three policy decisions now tracked separately: direct record-only immutable cycles have no constructor-only hydration solution, final POJO fields need an explicit policy, and current constructor validation or normalization can reject or alter historical values. Actual module names and delegation wiring remain part of **Public API and Modules**.

Research artifact: `research/jpms-reflection-hydration.md` at `b2d0f9510ba8495a3e7172d02e2abcc23cb3c66d` on `research/jpms-reflection-hydration`.
