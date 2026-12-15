package org.ozim.db.api.internal;

import java.util.List;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.query.FieldRef;
import org.ozim.db.api.query.Predicate;

/**
 * The engine's view of one immutable predicate tree built through the public query API.
 *
 * <p>{@code QueryAccess} converts the package-private predicate implementations into these
 * nodes so the engine can bind and evaluate them without the public predicate surface gaining
 * any evaluation capability. A node carries only construction evidence: the unbound field
 * reference, the typed operator, the comparison operand, and full-text terms with their
 * explicitly supplied tokenizer, if any.</p>
 */
public sealed interface PredicateNode
        permits PredicateNode.Comparison,
                PredicateNode.NullTest,
                PredicateNode.FullText,
                PredicateNode.Not,
                PredicateNode.Junction {

    /** The comparison operators of the public predicate surface, typed for the engine. */
    enum Operator {
        EQ("eq"),
        NE("ne"),
        GT("gt"),
        GE("ge"),
        LT("lt"),
        LE("le");

        private final String symbol;

        Operator(String symbol) {
            this.symbol = symbol;
        }

        /** Returns the lowercase operator symbol used in diagnostics. */
        public String symbol() {
            return symbol;
        }

        /** Returns whether this operator is a range operator. */
        public boolean isRange() {
            return this == GT || this == GE || this == LT || this == LE;
        }
    }

    /**
     * One ordinary comparison against a non-null operand.
     *
     * @param field the unbound field reference
     * @param operator the comparison operator
     * @param expected the non-null comparison operand
     */
    record Comparison(FieldRef<?, ?> field, Operator operator, Object expected) implements PredicateNode {}

    /**
     * One total null test.
     *
     * @param field the unbound field reference
     * @param expectNull whether the test expects a null field value
     */
    record NullTest(FieldRef<?, ?> field, boolean expectNull) implements PredicateNode {}

    /**
     * One full-text predicate.
     *
     * @param field the unbound string field reference
     * @param tokenizer the explicitly supplied tokenizer, or {@code null} for the built-in one
     * @param allTerms whether every term must match
     * @param terms the copied query terms
     */
    record FullText(FieldRef<?, ?> field, Tokenizer tokenizer, boolean allTerms, List<String> terms)
            implements PredicateNode {}

    /**
     * One logical negation.
     *
     * @param operand the negated predicate node
     */
    record Not(PredicateNode operand) implements PredicateNode {}

    /**
     * One logical conjunction or disjunction.
     *
     * @param left the left operand
     * @param right the right operand
     * @param and whether this is a conjunction (otherwise a disjunction)
     */
    record Junction(PredicateNode left, PredicateNode right, boolean and) implements PredicateNode {}

    /**
     * Extracts the node tree of one predicate built through the public API.
     *
     * @param predicate the predicate to extract
     * @return the root node
     * @throws IllegalStateException when the predicate was not built by the public query API
     */
    static PredicateNode of(Predicate<?> predicate) {
        return QueryAccess.predicateNode(predicate);
    }
}
