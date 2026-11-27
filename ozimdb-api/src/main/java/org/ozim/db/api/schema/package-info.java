/**
 * Schema definitions, durable descriptors, intermediate values, catalogs, and
 * migration extension points.
 *
 * <h2>Scope</h2>
 * This package is public compatibility API for Java 17. It defines opt-in
 * persisted schemas, immutable snapshots, and the closed schema/IR value
 * grammars. Foundation declarations perform pure value validation and defensive
 * copying only; reflection, registration, and live catalog binding belong to
 * later behavioral milestones.
 *
 * <h2>Compatibility</h2>
 * Public types are source- and binary-compatible within OZimDB 1.x minor
 * releases. Changes are additive; incompatible changes require a new major
 * version. Public interfaces grow through default methods or subordinate
 * interfaces. Callers must not assume enum switches are exhaustive.
 *
 * <h2>Null policy</h2>
 * Null arguments are rejected unless a descriptor component is explicitly
 * nullable. Logical null IR values use {@link org.ozim.db.api.schema.IRValue.NullValue#INSTANCE},
 * never Java null. Optional fields use that null value for {@code Optional.empty()};
 * a present optional cannot contain it.
 *
 * <h2>Threading</h2>
 * Definitions, descriptors, IR values, bindings, and catalogs are immutable and
 * safe to share between threads after construction. Registry operations and
 * catalog lookup follow the owning write/read transaction's thread-confinement
 * rules. Upcasters must be pure and deterministic.
 *
 * <h2>Lifecycle</h2>
 * These values own no resources and require no close operation. Catalogs and
 * registration results remain valid after the transaction that produced them;
 * live catalog availability and binding generations are transaction semantics.
 *
 * <h2>Extension rules</h2>
 * Schema registration is explicit through {@link org.ozim.db.api.schema.SchemaRegistry};
 * migrations implement {@link org.ozim.db.api.schema.Upcaster}. Custom value
 * conversion uses {@link org.ozim.db.api.adapter.TypeAdapter}. POJO persistence is
 * opt-in and pairs each selected getter with its exact backing {@link java.lang.reflect.Field};
 * unselected members are omitted. Java {@code transient}, {@link
 * org.ozim.db.api.schema.Transient}, and explicit programmatic-transient declarations
 * omit POJO members, while third-party annotations have no omission effect. Every
 * current record component must be persisted: record omission, including {@code
 * @Transient} on a component, backing field, or accessor, is rejected. Static and
 * synthetic fields are always omitted. Extension implementations must not perform
 * I/O or access ambient database/session state during deterministic conversion or
 * migration.
 */
package org.ozim.db.api.schema;
