package org.ozim.db.internal.engine;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.QueryException;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;

/**
 * SQL three-valued evaluation of bound predicates over persisted intermediate values.
 *
 * <p>A null persisted field yields {@code UNKNOWN} for every ordinary comparison and for
 * full text (the tokenizer is never invoked with null); {@code AND}, {@code OR}, and
 * {@code NOT} preserve the standard truth tables without collapsing {@code UNKNOWN} to
 * {@code FALSE}. {@code WHERE} retains only rows whose complete predicate is {@code TRUE}.</p>
 */
final class ThreeValuedLogic {

    enum Tri {
        TRUE,
        FALSE,
        UNKNOWN;

        static Tri and(Tri left, Tri right) {
            if (left == FALSE || right == FALSE) {
                return FALSE;
            }
            if (left == TRUE && right == TRUE) {
                return TRUE;
            }
            return UNKNOWN;
        }

        static Tri or(Tri left, Tri right) {
            if (left == TRUE || right == TRUE) {
                return TRUE;
            }
            if (left == FALSE && right == FALSE) {
                return FALSE;
            }
            return UNKNOWN;
        }

        static Tri not(Tri value) {
            return switch (value) {
                case TRUE -> FALSE;
                case FALSE -> TRUE;
                case UNKNOWN -> UNKNOWN;
            };
        }

        static Tri of(boolean value) {
            return value ? TRUE : FALSE;
        }
    }

    private ThreeValuedLogic() {
    }

    /** Returns the persisted value of one field of one row; an absent field reads as null. */
    static IRValue fieldValue(IRObject object, FieldId fieldId) {
        IRValue value = object.fields().get(fieldId);
        return value == null ? IRValue.NullValue.INSTANCE : value;
    }

    /** Evaluates one bound predicate against one persisted row. */
    static Tri evaluate(BoundPredicate predicate, IRObject row) {
        if (predicate instanceof BoundPredicate.Comparison comparison) {
            return evaluateComparison(comparison, row);
        }
        if (predicate instanceof BoundPredicate.NullTest nullTest) {
            boolean isNull = fieldValue(row, nullTest.fieldId()) instanceof IRValue.NullValue;
            return Tri.of(isNull == nullTest.expectNull());
        }
        if (predicate instanceof BoundPredicate.FullText fullText) {
            return evaluateFullText(fullText, row);
        }
        if (predicate instanceof BoundPredicate.Not not) {
            return Tri.not(evaluate(not.operand(), row));
        }
        if (predicate instanceof BoundPredicate.Junction junction) {
            Tri left = evaluate(junction.left(), row);
            Tri right = evaluate(junction.right(), row);
            return junction.and() ? Tri.and(left, right) : Tri.or(left, right);
        }
        throw new IllegalStateException("Unknown bound predicate: " + predicate);
    }

    private static Tri evaluateComparison(BoundPredicate.Comparison comparison, IRObject row) {
        IRValue stored = fieldValue(row, comparison.fieldId());
        if (stored instanceof IRValue.NullValue) {
            return Tri.UNKNOWN;
        }
        return switch (comparison.operator()) {
            case "eq" -> Tri.of(
                    PersistedComparators.persistedEquals(comparison.type(), stored, comparison.operand()));
            case "ne" -> Tri.of(
                    !PersistedComparators.persistedEquals(comparison.type(), stored, comparison.operand()));
            case "gt" -> Tri.of(compare(comparison, stored) > 0);
            case "ge" -> Tri.of(compare(comparison, stored) >= 0);
            case "lt" -> Tri.of(compare(comparison, stored) < 0);
            case "le" -> Tri.of(compare(comparison, stored) <= 0);
            default -> throw new IllegalStateException("Unknown operator " + comparison.operator());
        };
    }

    private static int compare(BoundPredicate.Comparison comparison, IRValue stored) {
        return PersistedComparators.compare(comparison.type(), stored, comparison.operand());
    }

    private static Tri evaluateFullText(BoundPredicate.FullText fullText, IRObject row) {
        IRValue stored = fieldValue(row, fullText.fieldId());
        if (stored instanceof IRValue.NullValue) {
            return Tri.UNKNOWN;
        }
        if (!(stored instanceof IRValue.StringValue document)) {
            return Tri.UNKNOWN;
        }
        Set<String> documentTokens = new HashSet<>(tokenize(fullText.tokenizer(), document.value()));
        if (fullText.allTerms()) {
            return Tri.of(documentTokens.containsAll(fullText.queryTokens()));
        }
        for (String token : fullText.queryTokens()) {
            if (documentTokens.contains(token)) {
                return Tri.TRUE;
            }
        }
        return Tri.FALSE;
    }

    static List<String> tokenize(Tokenizer tokenizer, String text) {
        List<String> tokens;
        try {
            tokens = tokenizer.tokenize(text);
        } catch (RuntimeException failure) {
            throw new QueryException(
                    ErrorCode.INVALID_QUERY,
                    "fullText",
                    "The tokenizer " + tokenizer.id() + " failed to tokenize a document",
                    failure);
        }
        if (tokens == null) {
            throw new QueryException(
                    ErrorCode.INVALID_QUERY, "fullText", "The tokenizer returned a null token list");
        }
        for (String token : tokens) {
            if (token == null) {
                throw new QueryException(
                        ErrorCode.INVALID_QUERY, "fullText", "The tokenizer returned a null token");
            }
        }
        return tokens;
    }
}
