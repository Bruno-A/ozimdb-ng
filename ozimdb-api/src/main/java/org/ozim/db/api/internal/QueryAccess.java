package org.ozim.db.api.internal;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.query.FieldRef;
import org.ozim.db.api.query.Predicate;

/**
 * The implementation behind {@code ApiInternals}' query accessors: extraction of the raw
 * accessor token a {@code FieldRef} captured at construction and of the predicate tree a
 * predicate carries.
 *
 * <p>The predicate implementations are package-private members of the query package in the
 * same module, so extraction reads their construction evidence reflectively; it never
 * invokes a field accessor.</p>
 */
final class QueryAccess {

    private QueryAccess() {
    }

    /**
     * Returns the raw accessor token captured by one field reference.
     *
     * @param field the field reference created by {@code FieldRef.field(...)}
     * @return the captured raw token
     */
    static RawAccessorToken fieldRefToken(FieldRef<?, ?> field) {
        return (RawAccessorToken) ApiInternals.call(field.getClass(), field, "token", RawAccessorToken.class);
    }

    /**
     * Converts one predicate built through the public API into its node tree.
     *
     * @param predicate the predicate to convert
     * @return the root node
     * @throws IllegalStateException when the predicate was not built by the public query API
     */
    static PredicateNode predicateNode(Predicate<?> predicate) {
        Class<?> type = predicate.getClass();
        if (!type.getName().startsWith("org.ozim.db.api.query.Predicates$")) {
            throw new IllegalStateException(
                    "The predicate was not created through the public query API: " + type.getName());
        }
        return switch (type.getSimpleName()) {
            case "Comparison" -> new PredicateNode.Comparison(
                    (FieldRef<?, ?>) read(type, predicate, "field"),
                    ((Enum<?>) read(type, predicate, "operator")).name().toLowerCase(Locale.ROOT),
                    read(type, predicate, "expected"));
            case "NullTest" -> new PredicateNode.NullTest(
                    (FieldRef<?, ?>) read(type, predicate, "field"),
                    (Boolean) read(type, predicate, "expectNull"));
            case "FullText" -> new PredicateNode.FullText(
                    (FieldRef<?, ?>) read(type, predicate, "field"),
                    (Tokenizer) read(type, predicate, "tokenizer"),
                    (Boolean) read(type, predicate, "allTerms"),
                    terms(type, predicate));
            case "Not" -> new PredicateNode.Not(
                    predicateNode((Predicate<?>) read(type, predicate, "operand")));
            case "Junction" -> new PredicateNode.Junction(
                    predicateNode((Predicate<?>) read(type, predicate, "left")),
                    predicateNode((Predicate<?>) read(type, predicate, "right")),
                    (Boolean) read(type, predicate, "isAnd"));
            default -> throw new IllegalStateException(
                    "The predicate was not created through the public query API: " + type.getName());
        };
    }

    @SuppressWarnings("unchecked")
    private static List<String> terms(Class<?> type, Predicate<?> predicate) {
        return (List<String>) read(type, predicate, "terms");
    }

    private static Object read(Class<?> type, Object target, String methodName) {
        try {
            Method method = type.getDeclaredMethod(methodName);
            method.setAccessible(true);
            return method.invoke(target);
        } catch (ReflectiveOperationException exception) {
            Throwable cause = exception instanceof InvocationTargetException invocation
                    ? invocation.getCause()
                    : exception;
            throw new IllegalStateException(
                    "Cannot read the predicate evidence of " + type.getName() + "." + methodName, cause);
        }
    }
}
