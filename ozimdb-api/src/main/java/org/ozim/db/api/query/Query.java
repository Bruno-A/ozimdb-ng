package org.ozim.db.api.query;

import java.util.List;

/**
 * An immutable, snapshot-bound query over one registered model type.
 *
 * <p>Transactions create concrete query implementations. Repeated {@link #where} calls combine
 * with AND, repeated {@link #orderBy} calls append lexicographic keys, and execution applies
 * filtering before sorting and pagination. Foundation declarations do not provide query
 * execution.</p>
 *
 * @param <T> the result model type
 */
public interface Query<T> {

    /**
     * Returns a query with the predicate combined using AND.
     *
     * @throws org.ozim.db.api.exception.QueryException if {@code predicate} is null
     */
    Query<T> where(Predicate<? super T> predicate);

    /**
     * Returns a query with the sort keys appended in the supplied order.
     *
     * @throws IllegalArgumentException if the array or a sort key is null
     */
    Query<T> orderBy(Sort<T>... sorts);

    /**
     * Returns a query with the supplied zero-based offset.
     *
     * @throws IllegalArgumentException if {@code offset} is negative
     */
    Query<T> offset(long offset);

    /**
     * Returns a query with the supplied maximum result count.
     *
     * @throws IllegalArgumentException if {@code limit} is negative
     */
    Query<T> limit(long limit);

    /**
     * Executes the query and returns an immutable result page.
     *
     * @return the selected, hydrated results
     */
    List<T> list();
}
