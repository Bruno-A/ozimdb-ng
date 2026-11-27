package org.ozim.db.api.query;

/** Package-private immutable field-reference implementation. */
final class FieldRefs {

    private FieldRefs() {}

    static <T, V> FieldRef<T, V> field(FieldAccessor<T, V> accessor) {
        if (accessor == null) {
            throw new IllegalArgumentException("Field accessor cannot be null");
        }
        return new Basic<>(accessor);
    }

    static final class Basic<T, V> implements FieldRef<T, V> {
        private final FieldAccessor<T, V> accessor;

        private Basic(FieldAccessor<T, V> accessor) {
            this.accessor = accessor;
        }

        FieldAccessor<T, V> accessor() {
            return accessor;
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
