package org.ozim.db.api.query;

import org.ozim.db.api.exception.QueryException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.api.internal.RawAccessorToken;

/** Package-private immutable field-reference implementation. */
final class FieldRefs {

    private FieldRefs() {}

    static <T, V> FieldRef<T, V> field(FieldAccessor<T, V> accessor) {
        if (accessor == null) {
            throw new IllegalArgumentException("Field accessor cannot be null");
        }
        RawAccessorToken token;
        try {
            token = ApiInternals.captureAccessor(accessor, "field");
        } catch (SchemaException failure) {
            throw new QueryException(
                    failure.code(), failure.operation(), failure.getMessage(), failure.getCause());
        }
        return new Basic<>(accessor, token);
    }

    static final class Basic<T, V> implements FieldRef<T, V> {
        private final FieldAccessor<T, V> accessor;
        private final RawAccessorToken token;

        private Basic(FieldAccessor<T, V> accessor, RawAccessorToken token) {
            this.accessor = accessor;
            this.token = token;
        }

        FieldAccessor<T, V> accessor() {
            return accessor;
        }

        RawAccessorToken token() {
            return token;
        }

        @Override
        public Predicate<T> eq(V expected) {
            return Predicates.comparison(this, Predicates.Operator.EQ, expected);
        }

        @Override
        public Predicate<T> ne(V expected) {
            return Predicates.comparison(this, Predicates.Operator.NE, expected);
        }

        @Override
        public Predicate<T> gt(V expected) {
            return Predicates.comparison(this, Predicates.Operator.GT, expected);
        }

        @Override
        public Predicate<T> ge(V expected) {
            return Predicates.comparison(this, Predicates.Operator.GE, expected);
        }

        @Override
        public Predicate<T> lt(V expected) {
            return Predicates.comparison(this, Predicates.Operator.LT, expected);
        }

        @Override
        public Predicate<T> le(V expected) {
            return Predicates.comparison(this, Predicates.Operator.LE, expected);
        }

        @Override
        public Predicate<T> isNull() {
            return new Predicates.NullTest<>(this, true);
        }

        @Override
        public Predicate<T> isNotNull() {
            return new Predicates.NullTest<>(this, false);
        }

        @Override
        public Sort<T> asc() {
            return new Sort<>(this, Sort.Direction.ASC);
        }

        @Override
        public Sort<T> desc() {
            return new Sort<>(this, Sort.Direction.DESC);
        }
    }
}
