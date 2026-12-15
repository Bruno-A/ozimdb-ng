package org.ozim.db.api.query;

import java.util.List;

/**
 * An immutable, snapshot-bound query over one registered model type.
 *
 * <p>Transactions create concrete query implementations. Repeated {@link #where} calls combine
 * with AND, repeated {@link #orderBy} calls append lexicographic keys, and execution applies
 * exact filtering of the rows whose complete predicate is {@code TRUE} before sorting and
 * pagination, so filtered-out rows never consume offset or limit slots. Sort keys compare
 * persisted values with the fixed persisted comparators: nulls sort first ascending and last
 * descending, and an implicit {@code Oid ASC} is appended as the final tie-breaker, including
 * when no sort is supplied, so pagination is deterministic. Only the selected page is
 * hydrated; a hydration failure on that page returns no partial list, and off-page rows are
 * never constructed. Field references bind eagerly at {@code where} and {@code orderBy}
 * against the captured schema generation; execution evaluates persisted values only and
 * never invokes a field accessor. A row stored below the captured current version whose
 * migration chain involves an executable upcaster is migrated at the intermediate level
 * for predicate and sort evaluation (without constructing it), so an upcaster that
 * rewrites a surviving field changes matching and order; purely automatic evolution
 * leaves stored evaluation exact. Every operation is confined to the creating transaction's
 * owning thread, which is checked before lifecycle state.</p>
 *
 * @param <T> the result model type
 */
public interface Query<T> {

    /**
     * Returns a query with the predicate combined using AND, binding every field reference in
     * it against the captured schema generation immediately.
     *
     * @throws org.ozim.db.api.exception.QueryException with {@code INVALID_QUERY} if
     *     {@code predicate} is null, was not created through the public query API, or names an
     *     unregistered or zero-token full-text tokenizer; with {@code FIELD_NOT_PERSISTED} when
     *     a field reference resolves to no persisted field; with
     *     {@code AMBIGUOUS_FIELD_BINDING} or {@code INVALID_SCHEMA_DEFINITION} when a field
     *     reference does not resolve uniquely to this query root; with
     *     {@code INCOMPATIBLE_FIELD_TYPE} when an operand or a range operation does not match
     *     the persisted field type; or with {@code UNSUPPORTED_FIELD_ACCESSOR} when a field
     *     reference was not created by {@code FieldRef.field(...)}
     * @throws org.ozim.db.api.exception.TransactionException with
     *     {@code AMBIGUOUS_ATTACHMENT} when a reference comparison operand is not attached to
     *     the query transaction or session under exactly one OID
     * @throws org.ozim.db.api.exception.LifecycleException with {@code TRANSACTION_CLOSED}
     *     after the creating transaction closed, or with
     *     {@code THREAD_CONFINEMENT_VIOLATION} when called from another thread (checked first)
     */
    Query<T> where(Predicate<? super T> predicate);

    /**
     * Returns a query with the sort keys appended in the supplied order, binding every sort
     * field against the captured schema generation immediately.
     *
     * @throws IllegalArgumentException if the array or a sort key is null
     * @throws org.ozim.db.api.exception.QueryException with {@code FIELD_NOT_PERSISTED} when a
     *     sort field resolves to no persisted field, with {@code AMBIGUOUS_FIELD_BINDING} or
     *     {@code INVALID_SCHEMA_DEFINITION} when it does not resolve uniquely to this query
     *     root, with {@code INCOMPATIBLE_FIELD_TYPE} when the field type has no ordered
     *     comparator, or with {@code UNSUPPORTED_FIELD_ACCESSOR} when a sort field was not
     *     created by {@code FieldRef.field(...)}
     * @throws org.ozim.db.api.exception.LifecycleException with {@code TRANSACTION_CLOSED}
     *     after the creating transaction closed, or with
     *     {@code THREAD_CONFINEMENT_VIOLATION} when called from another thread (checked first)
     */
    Query<T> orderBy(Sort<T>... sorts);

    /**
     * Returns a query with the supplied zero-based offset.
     *
     * @throws IllegalArgumentException if {@code offset} is negative
     * @throws org.ozim.db.api.exception.LifecycleException with {@code TRANSACTION_CLOSED}
     *     after the creating transaction closed, or with
     *     {@code THREAD_CONFINEMENT_VIOLATION} when called from another thread (checked first)
     */
    Query<T> offset(long offset);

    /**
     * Returns a query with the supplied maximum result count. Zero is valid and selects an
     * empty page, which constructs no objects when executed.
     *
     * @throws IllegalArgumentException if {@code limit} is negative
     * @throws org.ozim.db.api.exception.LifecycleException with {@code TRANSACTION_CLOSED}
     *     after the creating transaction closed, or with
     *     {@code THREAD_CONFINEMENT_VIOLATION} when called from another thread (checked first)
     */
    Query<T> limit(long limit);

    /**
     * Executes the query and returns an immutable result page.
     *
     * <p>Only rows whose complete predicate is {@code TRUE} under three-valued logic are
     * retained; sorting and pagination precede hydration, so only the selected page is
     * constructed. The returned list stays valid after later commits and after the creating
     * transaction closes.</p>
     *
     * @return the selected, hydrated results
     * @throws org.ozim.db.api.exception.QueryException with {@code INVALID_QUERY} when a
     *     full-text tokenizer fails or returns invalid tokens during execution
     * @throws org.ozim.db.api.exception.SchemaException when hydration of a selected-page
     *     object fails (for example {@code CONSTRUCTOR_REJECTED},
     *     {@code CONSTRUCTOR_NORMALIZATION_UNSUPPORTED}, {@code UNSUPPORTED_GRAPH_CYCLE},
     *     {@code ADAPTER_ROUNDTRIP_MISMATCH}, {@code MIGRATION_REQUIRED},
     *     {@code UPCASTER_MISSING}, or {@code MIGRATION_FAILED}), or when a row that
     *     predicate or sort evaluation must migrate to the captured current version has
     *     no connecting chain ({@code MIGRATION_REQUIRED}), no bound executable
     *     ({@code UPCASTER_MISSING}), or a failing step ({@code MIGRATION_FAILED});
     *     no partial list is returned
     * @throws org.ozim.db.api.exception.LifecycleException with {@code TRANSACTION_CLOSED}
     *     after the creating transaction closed, or with
     *     {@code THREAD_CONFINEMENT_VIOLATION} when called from another thread
     */
    List<T> list();
}
