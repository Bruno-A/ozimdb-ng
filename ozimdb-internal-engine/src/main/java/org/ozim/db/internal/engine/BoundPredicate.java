package org.ozim.db.internal.engine;

import java.util.List;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.internal.PredicateNode;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * A predicate already bound to exact durable field identity in one pinned schema generation.
 *
 * <p>Binding converts the public predicate tree into this form at {@code where(...)} time:
 * every field reference resolves to one {@code FieldId} and persisted type, every operand to
 * its persisted intermediate value, and every full-text predicate to its resolved tokenizer
 * and query tokens. Evaluation consumes only these bound values.</p>
 */
sealed interface BoundPredicate
        permits BoundPredicate.Comparison,
                BoundPredicate.NullTest,
                BoundPredicate.FullText,
                BoundPredicate.Not,
                BoundPredicate.Junction {

    /**
     * One ordinary comparison.
     *
     * @param fieldId the bound field identity
     * @param type the pinned persisted field type
     * @param operator the typed comparison operator
     * @param operand the persisted comparison operand
     */
    record Comparison(FieldId fieldId, SchemaType type, PredicateNode.Operator operator, IRValue operand)
            implements BoundPredicate {}

    /**
     * One total null test.
     *
     * @param fieldId the bound field identity
     * @param expectNull whether the test expects a null field value
     */
    record NullTest(FieldId fieldId, boolean expectNull) implements BoundPredicate {}

    /**
     * One full-text predicate with its query tokens already tokenized.
     *
     * @param fieldId the bound field identity
     * @param tokenizer the resolved tokenizer
     * @param queryTokens the deduplicated query tokens, in first-use order
     * @param allTerms whether every query token must occur in the document
     */
    record FullText(FieldId fieldId, Tokenizer tokenizer, List<String> queryTokens, boolean allTerms)
            implements BoundPredicate {}

    /**
     * One logical negation.
     *
     * @param operand the negated bound predicate
     */
    record Not(BoundPredicate operand) implements BoundPredicate {}

    /**
     * One logical conjunction or disjunction.
     *
     * @param left the left operand
     * @param right the right operand
     * @param and whether this is a conjunction
     */
    record Junction(BoundPredicate left, BoundPredicate right, boolean and)
            implements BoundPredicate {}
}
