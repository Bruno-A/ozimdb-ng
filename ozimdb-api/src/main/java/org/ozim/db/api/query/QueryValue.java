package org.ozim.db.api.query;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Package-private immutable construction value used before snapshot-bound execution exists.
 *
 * <p>This type is not public compatibility API and never performs execution. The query engine
 * installs its own snapshot-bound implementation at the query milestone.</p>
 */
final class QueryValue<T> implements Query<T> {

    private final Predicate<? super T> predicate;
    private final List<Sort<T>> sorts;
    private final long offset;
    private final Long limit;

    QueryValue() {
        this(null, List.of(), 0L, null);
    }

    private QueryValue(
            Predicate<? super T> predicate, List<Sort<T>> sorts, long offset, Long limit) {
        this.predicate = predicate;
        this.sorts = sorts;
        this.offset = offset;
        this.limit = limit;
    }

    @Override
    public Query<T> where(Predicate<? super T> predicate) {
        if (predicate == null) {
            throw Predicates.invalidQuery("where", "Query predicate cannot be null");
        }
        Predicate<? super T> combined =
                this.predicate == null ? predicate : Predicates.and(this.predicate, predicate);
        return new QueryValue<>(combined, sorts, offset, limit);
    }

    @Override
    @SafeVarargs
    public final Query<T> orderBy(Sort<T>... sorts) {
        if (sorts == null) {
            throw new IllegalArgumentException("Sort array cannot be null");
        }
        Sort<T>[] copy = sorts.clone();
        for (Sort<T> sort : copy) {
            if (sort == null) {
                throw new IllegalArgumentException("Sort key cannot be null");
            }
        }
        List<Sort<T>> combined = new ArrayList<>(this.sorts.size() + copy.length);
        combined.addAll(this.sorts);
        combined.addAll(Arrays.asList(copy));
        return new QueryValue<>(predicate, List.copyOf(combined), offset, limit);
    }

    @Override
    public Query<T> offset(long offset) {
        if (offset < 0) {
            throw new IllegalArgumentException("Query offset cannot be negative");
        }
        return new QueryValue<>(predicate, sorts, offset, limit);
    }

    @Override
    public Query<T> limit(long limit) {
        if (limit < 0) {
            throw new IllegalArgumentException("Query limit cannot be negative");
        }
        return new QueryValue<>(predicate, sorts, offset, limit);
    }

    @Override
    public List<T> list() {
        throw new UnsupportedOperationException(
                "Query execution requires a snapshot-bound engine implementation");
    }

    Predicate<? super T> predicate() {
        return predicate;
    }

    List<Sort<T>> sorts() {
        return sorts;
    }

    long offset() {
        return offset;
    }

    Long limit() {
        return limit;
    }
}
