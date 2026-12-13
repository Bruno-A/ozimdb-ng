/**
 * The schema runtime binding, registration, capture, and hydration surface.
 *
 * <p>Registration turns one explicit {@code SchemaDefinition} into a durable
 * {@code SchemaDescriptor} plus a runtime binding of accessors, resolving
 * recursive types, flattened superclass fields, and adapter identities
 * against the retained catalog and the same registration batch. Capture
 * reads a managed graph through those bindings into class-independent
 * intermediate objects; hydration constructs fresh shells, fills them
 * through the exact backing fields, and restores shared and cyclic identity.
 * Records arrive with ticket 13, renames and schema evolution with ticket
 * 16, and migration execution with ticket 17.</p>
 *
 * <p>This package is qualified-exported to {@code ozimdb.internal.engine} only.
 * It never declares or relies on an {@code opens} directive; a named-module
 * application opens its model package to {@code ozimdb.api} instead.</p>
 */
package org.ozim.db.internal.schema.runtime;
