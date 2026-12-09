/**
 * The scalar runtime binding and hydration surface of the schema milestone.
 *
 * <p>Registration turns one explicit {@code SchemaDefinition} into a durable
 * {@code SchemaDescriptor} plus a runtime binding of accessors. Capture reads a
 * mutable POJO through those accessors, and hydration constructs a fresh POJO
 * shell and writes its persisted fields. Only scalar leaves and no-arg POJOs are
 * supported here: references, containers, records, adapters, renames, and
 * migration paths arrive with their own tickets.</p>
 *
 * <p>This package is qualified-exported to {@code ozimdb.internal.engine} only.
 * It never declares or relies on an {@code opens} directive; a named-module
 * application opens its model package to {@code ozimdb.api} instead.</p>
 */
package org.ozim.db.internal.schema.runtime;
