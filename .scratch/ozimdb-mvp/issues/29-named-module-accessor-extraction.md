# Named-Module Accessor Extraction

Type: prototype
Status: resolved
Blocked by: 12, 19

## Question

Can OZimDB extract normalized SerializedLambda identity for inline FieldAccessor method references on the JPMS module path when the query callsite package is qualified-open to ozimdb.api, and what exact module directives, delegation, and failure diagnostics are required?

## Answer

Accepted by Bruno on 2026-11-26.

### Prototype evidence

Artifact: `prototypes/named-module-accessor-extraction/` at commit `fba05b1` on branch `prototype/named-module-accessor-extraction`.

Run:

```bash
./prototypes/named-module-accessor-extraction/run.sh
```

Verified with OpenJDK `17.0.21.1`, compiled using `--release 17 -Xlint:all` with no warnings. The prototype uses named modules on the module path and no `Unsafe` or `--add-opens`.

Observed results:

| Case | Result |
|---|---|
| Record component `Person::name` | Captured as `example.Person.name`, `REF_invokeVirtual`, zero captures |
| POJO getter `Customer::getName` | Captured as `example.Customer.getName`, `REF_invokeVirtual`, zero captures |
| Boolean getter `Customer::isActive` | Erased return `Z`, instantiated return `Boolean`, zero captures |
| Ordinary lambda `p -> p.name()` | Rejected as synthetic `lambda$...` |
| Captured lambda | Rejected for nonzero captured-argument count |
| Custom `FieldAccessor` implementation with private `writeReplace` | Rejected before user code is invoked |
| No callsite `opens` | `InaccessibleObjectException` → `MODULE_NOT_OPEN` |
| `opens ... to model` instead of API | Same `MODULE_NOT_OPEN` failure |

The positive record identity was:

```text
capturingClass = app.open.callsite.Accessors
implClass = example.Person
implMethod = name
implMethodSignature = ()Ljava/lang/String;
implMethodKind = REF_invokeVirtual
instantiatedMethodType = (Lexample/Person;)Ljava/lang/String;
capturedArgCount = 0
```

The prototype proves the narrow Java 17 JPMS capture mechanism. Its shallow normalizer and extra test service are not production design.

### Application module directives

A named-module consumer uses:

```java
module app {
    requires ozimdb;
    requires model;

    opens app.callsite to ozimdb.api;
}
```

Rules:

- The opened package is the package containing the invokedynamic/lambda expression, not necessarily the query root or model package.
- The callsite package need not be exported.
- `exports ... to ozimdb.api` is not a substitute for `opens`.
- Opening to `ozimdb.internal.schema` or another module is not sufficient; `ozimdb.api` is the reflective caller.
- Applications do not require or name internal implementation modules.
- Applications declare no service `uses`/`provides` directives.
- Unnamed-module/classpath applications need no JPMS opening.
- Production requires no `--add-opens`, `--add-exports`, `--add-reads`, or manual `--add-modules`.

A model module needs only its normal exports for public accessor discovery. Private-state hydration openings remain a separate concern.

### Safe API-owned capture

`ozimdb.api` owns serializable-lambda capture because the application opens the callsite package to that module.

Capture rules:

1. Reject null and validate the `FieldAccessor` functional shape.
2. Require the runtime accessor class to be both synthetic and hidden before reflection. This identifies JVM-generated serializable lambdas and prevents invoking arbitrary user `writeReplace` methods.
3. Reflect only the generated lambda's `writeReplace`.
4. Require a `SerializedLambda` result.
5. Convert it immediately into an immutable internal raw token.
6. Never retain the accessor/lambda as binding identity, read captured values, or expose them in diagnostics.

The raw token contains only identity evidence: implementation binary name, method name, erased signature, invocation kind, instantiated method type, captured-argument count, and diagnostic provenance such as capturing class. It contains no captured values, original accessor, generated lambda object, or public normalized identity.

Capturing class and generated lambda class are diagnostic-only and excluded from normalized equality.

### Existing bootstrap and schema delegation

`EngineProvider` remains the sole explicit `ServiceLoader` service. No `AccessorNormalizer` service or public extraction SPI is added.

Production flow:

1. `FieldRef.field(...)` or another API entry point captures the raw token in `ozimdb.api`.
2. The immutable handle carries the token through the internal API/engine bridge.
3. The existing exact-one-`EngineProvider` bootstrap carries it into `ozimdb.internal.engine`.
4. The engine invokes schema-owned normalization through a narrow qualified internal export.
5. `ozimdb.internal.schema` resolves the token against the exact registered owner `Class`, hierarchy, and Runtime Java Binding generation.
6. Query/schema/index binding records stable `ClassId`/`FieldId` mappings.
7. Execution consumes bound IDs and never invokes the accessor.

Module impact:

- `org.ozim.db.api.internal` remains qualified-exported only to `ozimdb.internal.engine`.
- `ozimdb.internal.schema` qualified-exports only its accessor-normalization package to `ozimdb.internal.engine`.
- `ozimdb.internal.engine` continues to provide the sole `EngineProvider`.
- No public package export or public type changes.

The prototype's dedicated normalizer service exists only to isolate the experiment and must not ship.

### Exact-class normalization

Schema normalization uses the exact registered owner class and runtime binding generation. It does not use:

- Thread-context classloading.
- Ambient `Class.forName`.
- Binary name alone.
- Static global caches.
- Capturing class or generated lambda class as identity.

The normalized identity follows Field Reference Binding: exact resolved implementation class/hierarchy, method name and erased signature, invocation kind, instantiated type including return type, zero captures, record-component or registered POJO-getter role, and inheritance path. Binding caches remain scoped by database/catalog identity, generation, exact `Class`/`Module`, owner type, and normalized accessor identity.

### Separate reflective surfaces

Callsite capture and model hydration opening are distinct:

- **Callsite package:** opened to `ozimdb.api`; API captures the lambda. Schema receives no callsite access.
- **Model/private-state package:** opened to `ozimdb.api`; API delegates `Module.addOpens` to `ozimdb.internal.schema` for hydration/member reflection.

Opening a callsite to schema is unnecessary and is not the contract. Opening a model package is irrelevant to extracting public accessor identity.

### Timing and failure taxonomy

`FieldRef.field(...)` performs immediate capture and structural validation. Exact class/field resolution occurs during schema registration; snapshot binding occurs during `where`, `orderBy`, and index definition.

| Condition | Code/category |
|---|---|
| Callsite package not open to API, or opened only to another module | `MODULE_NOT_OPEN`; `QueryException` on query construction, operation-appropriate schema/index exception on registration |
| Runtime class is not a synthetic hidden JVM lambda | `UNSUPPORTED_FIELD_ACCESSOR` |
| No `writeReplace`, non-`SerializedLambda` result, ordinary lambda, captured/bound accessor, static or constructor reference, unsupported invocation kind | `UNSUPPORTED_FIELD_ACCESSOR` |
| Bridge/generic/inheritance candidates cannot be resolved uniquely | `AMBIGUOUS_FIELD_BINDING` |
| Valid direct getter is not registered/persisted | `FIELD_NOT_PERSISTED` |
| Required implementation class cannot be resolved from the exact registered owner | `CLASS_UNAVAILABLE` |
| Accessor does not apply to the declared schema owner | `INVALID_SCHEMA_DEFINITION` |
| Return/operation type mismatch | `INCOMPATIBLE_FIELD_TYPE` |
| Zero or multiple engine providers | Existing `ConfigurationException` / `INVALID_CONFIGURATION` |
| Security-permission denial | Preserve `SecurityException` as cause and use `UNSUPPORTED_FIELD_ACCESSOR`; do not mislabel it as `MODULE_NOT_OPEN` |
| Unexpected reflective/linkage failure | Structured operation exception with original cause |

Diagnostics include operation/phase, lambda/callsite module and package, actual and expected qualified-open targets, suggested `opens <package> to ozimdb.api;`, runtime accessor class, implementation class/method/signature/kind, instantiated type, capture count, requested/exact owner types, candidate `ClassId`/`FieldId` values, inheritance path, schema/snapshot generation, exact module/classloader/layer, and cause. Captured values are never included.

### Compatibility and non-goals

No public signature, type shape, annotation, mandatory dependency, or configuration option is added. `AccessorProbe`, `AccessorIdentity`, and the prototype normalizer are not public API.

The MVP does not add:

- Bytecode body analysis or getter-purity proofs.
- Constructor/static/bound/captured accessor support.
- A second service loader bootstrap.
- Callsite opening to internal modules.
- Runtime auto-opening of callsite packages.
- `--add-opens`, `Unsafe`, implicit package scanning, or global configuration.
- Persistence of accessor identities through Java serialization.

Serialization is used only to recover current method identity; durable identity remains `ClassId`/`FieldId`.

### Required conformance coverage

- Correct `requires ozimdb` plus qualified `opens ... to ozimdb.api` on the module path.
- Non-exported open callsite, exported-only closed callsite, missing opens, and wrong-target opens.
- Record components, POJO getters, boolean boxing, interface/special/inherited/generic/covariant positives.
- Ordinary, captured, bound, static, constructor, custom-implementation, and ambiguous bridge negatives.
- Positive synthetic/hidden guard before any user `writeReplace` invocation.
- Capturing-class-independent normalized equality across different callsites.
- Exact registered-class resolution, duplicate binary names across loaders/layers, cache isolation, and no TCCL/global leakage.
- Sole-`EngineProvider` zero/multiple-provider behavior and absence of a second accessor service.
- Query execution never invoking accessors; immutable reusable `FieldRef` behavior.
- Security-permission denial with preserved cause and no fallback.
- Unnamed-module/classpath behavior without opening.
- Compile-tested modular example using only `requires ozimdb`, model requirements, and the callsite `opens` directive.