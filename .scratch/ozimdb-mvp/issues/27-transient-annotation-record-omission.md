# Transient Annotation and Record Omission

Type: grilling
Status: resolved
Blocked by: 05, 12, 17, 18

## Question

What exact public `@Transient` contract should OZimDB define—annotation package and target, programmatic-versus-annotation precedence, inherited and synthetic-field behavior, and whether omitting a record component is rejected or requires an explicit canonical-constructor default rule?

## Answer

Accepted by Bruno on 2026-11-26.

### Public annotation

OZimDB defines one optional marker annotation:

```java
package org.ozim.db.api.schema;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT})
public @interface Transient {}
```

Rules:

- `org.ozim.db.api.schema.Transient` is the only annotation with OZimDB omission semantics.
- `java.beans.Transient`, Jakarta/JPA/CDI/Jackson annotations, and third-party markers have no effect unless the application also declares the member through OZimDB's programmatic omission API.
- `FIELD` applies to the exact backing field.
- `METHOD` applies only when the annotated method is the exact registered accessor. Setter or unrelated-method annotations have no effect.
- `RECORD_COMPONENT` applies to the exact record component. Java 17 propagation of applicable annotations to the component field/accessor is normalized as one logical omission marker.
- `TYPE_USE`, `PARAMETER`, and class-level targets are not supported.
- The annotation is not `@Inherited`; method annotations are not inherited across overrides.
- Domain annotations remain optional. Annotation-free models are first-class.

### Opt-in field selection

Schema registration is explicitly opt-in:

- `field(...)` selects a persisted member.
- An unselected POJO member is omitted.
- `transientField(...)` is an optional explicit omission marker and conflict detector.
- `adapter(...)` and `rename(...)` apply only to a valid persisted-member declaration. Applying either to an omitted member is `INVALID_SCHEMA_DEFINITION`.
- Static and synthetic members are always omitted and cannot be explicitly persisted.

Omitted accessors and adapters are never invoked.

### Explicit POJO backing-field binding

A POJO `FieldAccessor` identifies a getter, not its backing `java.lang.reflect.Field`. OZimDB does not infer backing fields from getter names, field names, JavaBeans conventions, bytecode bodies, declaration order, or return types.

POJO declarations therefore use additive `Field`-aware overloads:

```java
public Builder<T> field(Field field, FieldAccessor<T, ?> accessor);
public Builder<T> field(FieldId fieldId, Field field, FieldAccessor<T, ?> accessor);
public Builder<T> transientField(Field field, FieldAccessor<T, ?> accessor);
public Builder<T> rename(FieldId fieldId, Field field, FieldAccessor<T, ?> accessor);
```

`Field` is `java.lang.reflect.Field` from `java.base`; no module dependency is added.

Validation rules:

- The supplied `Field` must be non-null and declared by the registered concrete class or one of its registered superclasses.
- The field type must be compatible with the accessor's resolved return type under the accepted generic/covariant binding rules.
- The field/accessor association is an explicit caller declaration. OZimDB does not prove that the getter reads that field; fidelity re-encoding remains the runtime check.
- Inherited fields use the exact declaring superclass `Field`.
- Hidden/shadowed fields, ambiguous bridges, covariant ambiguity, and multiple candidate fields fail rather than choosing by name or order.
- Existing accessor-only `field` and `rename` overloads remain for record components. The accessor-only `transientField` overload is retained for source compatibility but has no valid MVP use: record omission is rejected and POJO omission requires an exact backing `Field`. Using an accessor-only POJO declaration without that `Field` fails with `INVALID_SCHEMA_DEFINITION`.

Records use their exact `RecordComponent` and component accessor; no separate backing-field declaration is required.

### Omission sources and precedence

Omission is fail-closed. Contradictory explicit configuration is rejected atomically rather than silently overriding a marker.

| Source | Effect |
|---|---|
| Static field | Always omitted; explicit persistence is invalid |
| Synthetic field | Always omitted; explicit persistence is invalid |
| Java `transient` field | Always omitted; explicit persistence is invalid |
| `@Transient` on exact backing field | Omitted; explicit persistence is invalid |
| `@Transient` on exact registered accessor | Omitted for that concrete binding; explicit persistence is invalid |
| `@Transient` on exact record component/field/accessor | Record omission marker; rejected because record omission is unsupported |
| `transientField(...)` | Omitted; combining it with `field(...)` for the same binding is invalid |
| Unselected POJO member | Omitted |
| Unselected record component | Invalid record definition |

Multiple consistent omission signals simply omit the member; they are not conflicts with each other. Any explicit `field`, `rename`, or `adapter` configuration that contradicts omission fails with `INVALID_SCHEMA_DEFINITION`.

### Inheritance, overrides, and propagation

Omission is evaluated independently for each exact concrete flattened binding.

- Field modifiers and field annotations come from the exact declaring field.
- A base field's Java `transient` modifier or `@Transient` annotation remains effective when that same field is flattened into a subclass.
- Accessor annotations come from the exact registered accessor and are local to that concrete binding. A base getter annotation is not inherited by an unannotated override.
- A subclass override may omit an otherwise persistable inherited field only when the underlying field itself is not hard-excluded and the exact override is explicitly marked transient.
- Programmatic omission declarations are per concrete `SchemaDefinition`; they are not inherited implicitly.
- Hidden/shadowed fields, ambiguous bridge/non-bridge methods, and unresolved generic/covariant mappings fail with `AMBIGUOUS_FIELD_BINDING` or `INVALID_SCHEMA_DEFINITION`.
- Interface default getters matter only when they are the exact explicitly registered accessor. Interface fields are static and always ignored.
- Record annotation propagation is deduplicated by component. An explicitly declared record accessor does not receive component-annotation propagation, so the engine also inspects the `RecordComponent` and backing field directly.

### Record-component omission

The MVP rejects omission of every current record component.

Omission includes:

- Not selecting the component in the record's `SchemaDefinition`.
- Calling `transientField(...)` for the component.
- Applying `@Transient` to the component, its backing field, or its accessor.

All current record components must be persisted. A violation fails registration or offline binding validation with `INVALID_SCHEMA_DEFINITION` and identifies every omitted component.

No JVM-default omission rule, application-default provider, constructor-default SPI, descriptor flag, or offline option is introduced. The canonical constructor always receives every component from persisted/post-Upcaster values.

This does not change ordinary schema evolution:

- Adding a new persisted record component in a later Schema Version uses the existing Java-default rule (`0`, `false`, `\u0000`, or `null`); a constructor that rejects the default requires an explicit Upcaster.
- Removing a component from the current Java record is ordinary field removal; historical descriptors and values remain retained.
- Reordering components has no persisted field-order meaning, but the exact canonical constructor and explicit component mapping must still agree.

### Graph, query, index, and adapter effects

Omitted members are absent from the Durable Schema Descriptor and Runtime Java Binding's persisted-field set.

- No getter or adapter is invoked.
- No graph edge, cycle path, deletion reference, array/container traversal, or OID allocation is contributed.
- An omitted self-referential container or reference is never traversed.
- Query predicates, sorters, and index definitions cannot bind an omitted accessor and fail eagerly with `FIELD_NOT_PERSISTED`.
- Existing snapshots keep their pinned descriptors and bindings.
- Making a persisted POJO field transient is field removal and automatically drops affected indexes whole; making an omitted field persisted is field addition with a new FieldId and requires an explicit new index definition. Transactional ordering is fixed by [Index Evolution Under Field Removal or Rename](28-index-evolution-field-removal-rename.md).

### Schema evolution and historical data

Annotation metadata and omission reasons are runtime-only; the durable fact is field presence or absence in a descriptor.

- Persisted POJO field → omitted: field removal; historical values remain in old descriptors and objects.
- Omitted POJO field → persisted: field addition with a new `FieldId`; a removed Field ID is never resurrected.
- Moving an omission marker between field/getter without changing the persisted set creates no Schema Version.
- Renaming an omitted member has no durable field-rename effect.
- Adding `@Transient` never redacts or deletes historical raw data, Export Document values, or State Restore input.
- A rebind that changes the persisted member set is structural evolution, not a capability-only rebind.

### Offline behavior

The selected Historical State's Durable Schema Descriptor is authoritative for the persisted field set.

- `SchemaBindings.field(...)` must map exactly the retained persisted fields.
- Current annotations never silently drop a retained durable field.
- Mapping a retained field to a current Java-transient, `@Transient`, synthetic, or programmatically omitted POJO member fails with `INVALID_SCHEMA_DEFINITION`.
- Extra unselected POJO members are ignored; missing or extra persisted mappings are invalid.
- The current record component set must match the target descriptor exactly. Missing, extra, or transient-marked components fail all-or-nothing materialization.
- Raw reconstruction, export, and State Restore remain class-independent and unaffected by current omission capability.

### Errors and diagnostics

No new core or offline error code is added.

- `INVALID_SCHEMA_DEFINITION`: conflicting field/transient declarations, adapter/rename on omitted members, explicit persistence of static/synthetic/transient members, POJO accessor without exact backing Field, record-component omission, and offline binding mismatch.
- `AMBIGUOUS_FIELD_BINDING`: hidden, overridden, bridge, covariant, or otherwise ambiguous concrete binding.
- `FIELD_NOT_PERSISTED`: query/index binding attempts for omitted members.
- `FINAL_POJO_FIELD_UNSUPPORTED`: a final POJO field that remains persisted after omission resolution.
- `MODULE_NOT_OPEN`: missing reflective access required to inspect or restore the exact member.
- Existing constructor and normalization codes remain authoritative for added-component defaults and hydration fidelity.

Diagnostics deterministically include operation/phase, `ClassId`, `FieldId` when assigned, component name/index, declaring class and inherited path, exact `Field` and accessor identity, omission sources, conflicting builder declarations, source/target Schema Versions, exact Java type/module/classloader, and cause. Registration reports all deterministic conflicts in one atomic failure where practical.

### Version-1 and API impact

The only public surface addition is the annotation plus additive `Field`-aware builder overloads. Existing signatures remain source/binary-compatible.

No change is made to:

- `SchemaDescriptor` or `FieldDescriptor` shape.
- `SchemaType` or `IRValue`.
- Storage records, checkpoint blocks, manifests, or Export Document fields.
- Error-code enums.
- Container identity or value grammar.

Omission is represented only by the resulting persisted field set. `java.lang.reflect.Field` and annotation instances are runtime binding inputs and are never serialized or persisted.

### Required conformance coverage

- Annotation FQCN, runtime retention, exact targets, JPMS export, optional use, and lack of third-party annotation effects.
- Opt-in POJO selection, unselected-member omission, explicit omission markers, and all conflict combinations.
- Exact POJO `Field`/accessor validation, inherited fields, overrides, hidden fields, bridges, covariant returns, interface defaults, multiple classloaders, and absence of name/bytecode inference.
- Static, synthetic, Java-transient, field-annotated, accessor-annotated, and programmatic omission; finality checked afterward.
- Record annotation propagation/deduplication, explicit accessors, non-selection, `transientField`, every component type, varargs, added-component defaults, and removed-component history.
- Omitted throwing getters/adapters, self-referential containers, references, cycles, and deletion integrity proving no traversal occurs.
- Eager `FIELD_NOT_PERSISTED`, snapshot pinning, index-field removal handoff, and no accessor execution during query/index binding.
- Persisted↔omitted evolution, new Field IDs on re-addition, annotation-placement-only stability, historical raw/export retention, and State Restore behavior.
- Offline exact mappings, current annotation conflicts, record-shape mismatch, all-or-nothing failure, and continued raw reconstruction/export.