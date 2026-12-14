package org.ozim.db.api.query;

/**
 * An immutable, reusable, unbound reference to a model field.
 *
 * <p>Schema registration and query/index construction bind this handle to durable field identity.
 * Binding is not cached on the reference, so the same handle can be reused with another catalog
 * snapshot.</p>
 *
 * @param <T> the declaring model type
 * @param <V> the field value type
 */
public interface FieldRef<T, V> {

    /**
     * Creates an unbound field reference.
     *
     * <p>The accessor identity is captured and structurally validated immediately: only a
     * direct, unbound instance method reference (a record component accessor or a getter)
     * is accepted, so the same handle can be rebound against any later schema snapshot
     * without caching a first-use binding.</p>
     *
     * @param accessor the non-null field accessor
     * @param <T> the declaring model type
     * @param <V> the field value type
     * @return an immutable field reference
     * @throws IllegalArgumentException if {@code accessor} is null
     * @throws org.ozim.db.api.exception.QueryException with
     *     {@code UNSUPPORTED_FIELD_ACCESSOR} when the accessor is not a direct instance
     *     method reference (an ordinary or captured lambda, a bound receiver, a static or
     *     constructor reference, or a custom accessor implementation), or with
     *     {@code MODULE_NOT_OPEN} when the callsite package is not open to {@code ozimdb.api}
     */
    static <T, V> FieldRef<T, V> field(FieldAccessor<T, V> accessor) {
        return FieldRefs.field(accessor);
    }

    /**
     * Creates an equality predicate.
     *
     * @throws org.ozim.db.api.exception.QueryException if {@code expected} is null
     */
    Predicate<T> eq(V expected);

    /**
     * Creates an inequality predicate.
     *
     * @throws org.ozim.db.api.exception.QueryException if {@code expected} is null
     */
    Predicate<T> ne(V expected);

    /**
     * Creates a greater-than predicate.
     *
     * @throws org.ozim.db.api.exception.QueryException if {@code expected} is null
     */
    Predicate<T> gt(V expected);

    /**
     * Creates a greater-than-or-equal predicate.
     *
     * @throws org.ozim.db.api.exception.QueryException if {@code expected} is null
     */
    Predicate<T> ge(V expected);

    /**
     * Creates a less-than predicate.
     *
     * @throws org.ozim.db.api.exception.QueryException if {@code expected} is null
     */
    Predicate<T> lt(V expected);

    /**
     * Creates a less-than-or-equal predicate.
     *
     * @throws org.ozim.db.api.exception.QueryException if {@code expected} is null
     */
    Predicate<T> le(V expected);

    /** Creates a total null-field predicate. */
    Predicate<T> isNull();

    /** Creates a total non-null-field predicate. */
    Predicate<T> isNotNull();

    /** Creates an ascending sort key. */
    Sort<T> asc();

    /** Creates a descending sort key. */
    Sort<T> desc();
}
