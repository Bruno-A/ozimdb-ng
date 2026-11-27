package org.ozim.db.api.query;

import java.util.Arrays;
import java.util.List;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.QueryException;
import org.ozim.db.api.index.Tokenizer;

/** Package-private immutable predicate implementations. */
final class Predicates {

    private Predicates() {}

    enum Operator {
        EQ,
        NE,
        GT,
        GE,
        LT,
        LE
    }

    static <T, V> Predicate<T> comparison(FieldRef<T, V> field, Operator operator, V expected) {
        if (expected == null) {
            throw invalidQuery(
                    operation(operator), "Comparison operand cannot be null");
        }
        return new Comparison<>(field, operator, expected);
    }

    static <T> Predicate<T> and(Predicate<? super T> left, Predicate<? super T> right) {
        return junction(left, right, true);
    }

    static <T> Predicate<T> or(Predicate<? super T> left, Predicate<? super T> right) {
        return junction(left, right, false);
    }

    private static <T> Predicate<T> junction(
            Predicate<? super T> left, Predicate<? super T> right, boolean and) {
        if (left == null || right == null) {
            throw invalidQuery(
                    and ? "and" : "or", "Predicate composition operands cannot be null");
        }
        return new Junction<>(left, right, and);
    }

    static <T> Predicate<T> not(Predicate<? super T> predicate) {
        if (predicate == null) {
            throw invalidQuery("not", "Predicate operand cannot be null");
        }
        return new Not<>(predicate);
    }

    static <T> Predicate<T> fullText(FieldRef<T, String> field, boolean allTerms, String... terms) {
        requireField(field);
        String operation = allTerms ? "fullText" : "fullTextAny";
        List<String> copiedTerms = copyTerms(operation, terms);
        validateBuiltInTokens(copiedTerms, operation);
        return new FullText<>(field, null, allTerms, copiedTerms);
    }

    static <T> Predicate<T> fullText(
            FieldRef<T, String> field, Tokenizer tokenizer, boolean allTerms, String... terms) {
        requireField(field);
        if (tokenizer == null) {
            throw new IllegalArgumentException("Tokenizer cannot be null");
        }
        String operation = allTerms ? "fullText" : "fullTextAny";
        List<String> copiedTerms = copyTerms(operation, terms);
        validateTokens(tokenizer, copiedTerms, operation);
        return new FullText<>(field, tokenizer, allTerms, copiedTerms);
    }

    static QueryException invalidQuery(String operation, String message) {
        return new QueryException(ErrorCode.INVALID_QUERY, operation, message, null);
    }

    private static void requireField(FieldRef<?, ?> field) {
        if (field == null) {
            throw new IllegalArgumentException("Full-text field cannot be null");
        }
    }

    private static List<String> copyTerms(String operation, String... terms) {
        if (terms == null || terms.length == 0) {
            throw invalidQuery(operation, "Full-text terms cannot be null or empty");
        }
        String[] copy = terms.clone();
        for (String term : copy) {
            if (term == null || term.isEmpty()) {
                throw invalidQuery(
                        operation, "Full-text terms cannot be null or empty");
            }
        }
        return List.copyOf(Arrays.asList(copy));
    }

    private static void validateBuiltInTokens(List<String> terms, String operation) {
        for (String term : terms) {
            if (term.codePoints().noneMatch(Character::isLetterOrDigit)) {
                throw invalidQuery(operation, "Full-text term tokenizes to zero tokens");
            }
        }
    }

    private static void validateTokens(Tokenizer tokenizer, List<String> terms, String operation) {
        for (String term : terms) {
            List<String> tokens = tokenizer.tokenize(term);
            if (tokens == null || tokens.isEmpty()) {
                throw invalidQuery(
                        operation, "Full-text term tokenizes to zero tokens");
            }
            for (String token : tokens) {
                if (token == null) {
                    throw invalidQuery(
                            operation, "Tokenizer returned a null token");
                }
            }
        }
    }

    private static String operation(Operator operator) {
        return switch (operator) {
            case EQ -> "eq";
            case NE -> "ne";
            case GT -> "gt";
            case GE -> "ge";
            case LT -> "lt";
            case LE -> "le";
        };
    }

    static final class Comparison<T> implements Predicate<T> {
        private final FieldRef<T, ?> field;
        private final Operator operator;
        private final Object expected;

        Comparison(FieldRef<T, ?> field, Operator operator, Object expected) {
            this.field = field;
            this.operator = operator;
            this.expected = expected;
        }

        FieldRef<T, ?> field() {
            return field;
        }

        Operator operator() {
            return operator;
        }

        Object expected() {
            return expected;
        }
    }

    static final class NullTest<T> implements Predicate<T> {
        private final FieldRef<T, ?> field;
        private final boolean expectNull;

        NullTest(FieldRef<T, ?> field, boolean expectNull) {
            this.field = field;
            this.expectNull = expectNull;
        }

        FieldRef<T, ?> field() {
            return field;
        }

        boolean expectNull() {
            return expectNull;
        }
    }

    static final class FullText<T> implements Predicate<T> {
        private final FieldRef<T, String> field;
        private final Tokenizer tokenizer;
        private final boolean allTerms;
        private final List<String> terms;

        FullText(
                FieldRef<T, String> field, Tokenizer tokenizer, boolean allTerms, List<String> terms) {
            this.field = field;
            this.tokenizer = tokenizer;
            this.allTerms = allTerms;
            this.terms = terms;
        }

        FieldRef<T, String> field() {
            return field;
        }

        Tokenizer tokenizer() {
            return tokenizer;
        }

        boolean allTerms() {
            return allTerms;
        }

        List<String> terms() {
            return terms;
        }
    }

    static final class Not<T> implements Predicate<T> {
        private final Predicate<? super T> operand;

        Not(Predicate<? super T> operand) {
            this.operand = operand;
        }

        Predicate<? super T> operand() {
            return operand;
        }
    }

    static final class Junction<T> implements Predicate<T> {
        private final Predicate<? super T> left;
        private final Predicate<? super T> right;
        private final boolean and;

        Junction(Predicate<? super T> left, Predicate<? super T> right, boolean and) {
            this.left = left;
            this.right = right;
            this.and = and;
        }

        Predicate<? super T> left() {
            return left;
        }

        Predicate<? super T> right() {
            return right;
        }

        boolean isAnd() {
            return and;
        }
    }
}
