/**
 * Public immutable query-construction types: field handles, predicates, sort keys, and queries.
 *
 * <h2>Scope</h2>
 * This package defines the Java 17 query surface only. Field binding, snapshot capture, planning,
 * three-valued predicate evaluation, pagination, hydration, and execution belong to the query
 * engine milestone. Predicate implementations are intentionally not consumer-evaluable.
 *
 * <h2>Compatibility</h2>
 * This exported package is source- and binary-compatible within OZimDB 1.x minor releases.
 * Changes are additive; incompatible changes require a new major version. Public interfaces grow
 * only through default methods or subordinate interfaces, and public enum constants are additive.
 *
 * <h2>Null policy</h2>
 * Null is rejected unless a method explicitly documents otherwise. Null accessors, sort keys, and
 * sort arrays raise {@link IllegalArgumentException}; negative query offsets and limits do the
 * same. Null comparison operands, null/empty full-text terms, and invalid predicate composition
 * raise {@code QueryException} with {@code INVALID_QUERY}. Foundation construction immediately
 * validates the built-in Unicode tokenizer's zero-token rule; tokenizer catalog lookup and binding
 * remain engine responsibilities. Explicit tokenizers also validate immediately.
 *
 * <h2>Threading</h2>
 * Field references, predicates, sort keys, and query construction values are immutable and safe to
 * share between threads. Accessor functions are not invoked during query execution and may have
 * their own thread-confinement requirements. Runtime queries, Sessions, and transactions remain
 * thread-confined as specified by their owning API.
 *
 * <h2>Lifecycle</h2>
 * A field reference is unbound and reusable. A transaction query captures its schema, index, and
 * tokenizer catalogs; {@code where}, {@code orderBy}, and index definition then bind eagerly to
 * that snapshot. Query results remain valid after later commits and transaction close. Foundation
 * values do not perform I/O or execution.
 *
 * <h2>Extension rules</h2>
 * {@link FieldAccessor} is serializable only for engine recovery of normalized method identity,
 * never for durable Java serialization. {@link Predicate} exposes no {@code test},
 * {@code describe}, or {@code Serializable} capability. Consumers do not implement predicate
 * evaluation, and tokenizer extensions are supplied explicitly through the index package rather
 * than discovered as services.
 */
package org.ozim.db.api.query;
