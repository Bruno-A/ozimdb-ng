# Hydration Spike

Type: prototype
Status: resolved
Blocked by: 02

## Question

What minimal throwaway prototype best demonstrates record and POJO hydration, shared references, cycles, record replacement, and named-module behavior under the agreed Java 17 constraints?

## Answer

Accepted by Bruno on 2026-11-24.

Use **POJO-shell-first hydration with an identity map and lazy canonical record construction** as the validated feasibility shape:

1. Preallocate POJO shells through their public no-arg constructors and register them by OID before constructing records.
2. Populate mutable POJO fields; references resolve through the identity map.
3. Construct records on demand through their exact canonical constructors, registering the finished instance by OID. A record may safely reference an already-allocated POJO shell.

The prototype demonstrated:

- Record and private-field POJO hydration through core reflection.
- Shared references resolving to one Java instance within a hydration.
- Mixed POJO/record cycles and POJO/POJO cycles closing without recursion failures.
- **Record replacement** interpreted as the same OID materializing a new immutable record instance in a later snapshot, while the earlier snapshot remains unchanged. This does not decide the public update or conflict API.
- API-mediated module opening: the model opens its package to the API module, which delegates with `Module.addOpens` to the prototype hydration module; production hydration is owned by `ozimdb.internal.schema`, which needs no static read edge to the model.
- Fail-closed diagnostics for direct record-only cycles and private POJO fields in an exported-but-closed package.
- Public records hydrating successfully from an exported-but-closed package without deep opening.

Artifact: `prototypes/hydration-spike/` at commit `28f40178fed3c77e4a68efc16da2d02ca03105ec` on `prototype/hydration-spike`. Run `./prototypes/hydration-spike/run.sh` on that branch.

Verified on OpenJDK `17.0.21.1`, compiled with `--release 17`, using named modules and the module path, with no `--add-opens` and no `sun.misc.Unsafe`.

This resolves the prototype question only. [Record-Only Cycle Policy](16-record-only-cycle-policy.md), [Final POJO Field Policy](17-final-pojo-field-policy.md), [Constructor Invariant Policy](18-constructor-invariant-policy.md), and [Public API and Modules](12-public-api-and-modules.md) now define the production boundary. The fixture deliberately avoids final POJO fields and constructor validation, and its module names remain illustrative.
