package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.internal.PredicateNode;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * Proven-contradiction detection over the conjuncts of one {@code AND} node.
 *
 * <p>The detector is conservative: it reports a contradiction only where the
 * conjuncts can never be {@code TRUE} together under the same persisted
 * equality and order semantics execution uses — {@code P AND NOT P}, a null
 * test against its inverse or against an ordinary comparison/full text on
 * the same field, two distinct equalities, an equality equal to a {@code ne}
 * operand or outside its range bounds, and range intervals whose merged
 * lower bound exceeds the merged upper bound (or meets it with an exclusive
 * side). Any comparison that cannot be evaluated proves nothing and the
 * planner falls back to probing or scanning instead.</p>
 */
final class PlannerContradictions {

    private PlannerContradictions() {
    }

    static boolean isContradiction(List<BoundPredicate> conjuncts) {
        for (int left = 0; left < conjuncts.size(); left++) {
            for (int right = left + 1; right < conjuncts.size(); right++) {
                if (contradicts(conjuncts.get(left), conjuncts.get(right))) {
                    return true;
                }
            }
        }
        Map<FieldId, List<BoundPredicate>> byField = new LinkedHashMap<>();
        for (BoundPredicate conjunct : conjuncts) {
            FieldId fieldId = leafFieldId(conjunct);
            if (fieldId != null) {
                byField.computeIfAbsent(fieldId, ignored -> new ArrayList<>()).add(conjunct);
            }
        }
        for (List<BoundPredicate> group : byField.values()) {
            if (fieldGroupContradicts(group)) {
                return true;
            }
        }
        return false;
    }

    private static boolean contradicts(BoundPredicate left, BoundPredicate right) {
        if (left instanceof BoundPredicate.Not not && semanticallyEqual(not.operand(), right)) {
            return true;
        }
        return right instanceof BoundPredicate.Not not && semanticallyEqual(not.operand(), left);
    }

    private static boolean fieldGroupContradicts(List<BoundPredicate> group) {
        boolean hasNull = false;
        boolean hasNotNull = false;
        List<BoundPredicate.Comparison> comparisons = new ArrayList<>();
        for (BoundPredicate member : group) {
            if (member instanceof BoundPredicate.NullTest nullTest) {
                if (nullTest.expectNull()) {
                    hasNull = true;
                } else {
                    hasNotNull = true;
                }
            } else if (member instanceof BoundPredicate.Comparison comparison) {
                comparisons.add(comparison);
            }
        }
        if (hasNull && hasNotNull) {
            return true;
        }
        if (hasNull) {
            for (BoundPredicate member : group) {
                if (member instanceof BoundPredicate.Comparison
                        || member instanceof BoundPredicate.FullText) {
                    return true;
                }
            }
        }
        List<BoundPredicate.Comparison> equalities = new ArrayList<>();
        List<BoundPredicate.Comparison> inequalities = new ArrayList<>();
        List<BoundPredicate.Comparison> ranges = new ArrayList<>();
        for (BoundPredicate.Comparison comparison : comparisons) {
            switch (comparison.operator()) {
                case EQ -> equalities.add(comparison);
                case NE -> inequalities.add(comparison);
                case GT, GE, LT, LE -> ranges.add(comparison);
            }
        }
        for (int left = 0; left < equalities.size(); left++) {
            for (int right = left + 1; right < equalities.size(); right++) {
                if (!persistedEquals(equalities.get(left), equalities.get(right))) {
                    return true;
                }
            }
        }
        for (BoundPredicate.Comparison equality : equalities) {
            for (BoundPredicate.Comparison inequality : inequalities) {
                if (persistedEquals(equality, inequality)) {
                    return true;
                }
            }
            for (BoundPredicate.Comparison range : ranges) {
                if (violates(equality, range)) {
                    return true;
                }
            }
        }
        return mergedRangeEmpty(ranges);
    }

    private static boolean mergedRangeEmpty(List<BoundPredicate.Comparison> ranges) {
        if (ranges.isEmpty()) {
            return false;
        }
        SchemaType type = ranges.get(0).type();
        IRValue lower = null;
        boolean lowerExclusive = false;
        IRValue upper = null;
        boolean upperExclusive = false;
        for (BoundPredicate.Comparison range : ranges) {
            boolean isLower = range.operator() == PredicateNode.Operator.GT
                    || range.operator() == PredicateNode.Operator.GE;
            boolean exclusive = range.operator() == PredicateNode.Operator.GT
                    || range.operator() == PredicateNode.Operator.LT;
            if (isLower) {
                if (lower == null) {
                    lower = range.operand();
                    lowerExclusive = exclusive;
                } else {
                    Integer comparison = compareOrNull(type, range.operand(), lower);
                    if (comparison == null) {
                        return false;
                    }
                    if (comparison > 0) {
                        lower = range.operand();
                        lowerExclusive = exclusive;
                    } else if (comparison == 0) {
                        lowerExclusive = lowerExclusive || exclusive;
                    }
                }
            } else {
                if (upper == null) {
                    upper = range.operand();
                    upperExclusive = exclusive;
                } else {
                    Integer comparison = compareOrNull(type, range.operand(), upper);
                    if (comparison == null) {
                        return false;
                    }
                    if (comparison < 0) {
                        upper = range.operand();
                        upperExclusive = exclusive;
                    } else if (comparison == 0) {
                        upperExclusive = upperExclusive || exclusive;
                    }
                }
            }
        }
        if (lower == null || upper == null) {
            return false;
        }
        Integer comparison = compareOrNull(type, lower, upper);
        if (comparison == null) {
            return false;
        }
        return comparison > 0 || (comparison == 0 && (lowerExclusive || upperExclusive));
    }

    private static boolean violates(
            BoundPredicate.Comparison equality, BoundPredicate.Comparison range) {
        Integer comparison = compareOrNull(
                equality.type(), equality.operand(), range.operand());
        if (comparison == null) {
            return false;
        }
        return switch (range.operator()) {
            case GT -> comparison <= 0;
            case GE -> comparison < 0;
            case LT -> comparison >= 0;
            case LE -> comparison > 0;
            case EQ, NE -> false;
        };
    }

    private static boolean persistedEquals(
            BoundPredicate.Comparison left, BoundPredicate.Comparison right) {
        try {
            return PersistedComparators.persistedEquals(
                    left.type(), left.operand(), right.operand());
        } catch (RuntimeException failure) {
            return left.operand().equals(right.operand());
        }
    }

    private static Integer compareOrNull(SchemaType type, IRValue left, IRValue right) {
        try {
            return PersistedComparators.compare(type, left, right);
        } catch (RuntimeException failure) {
            return null;
        }
    }

    private static FieldId leafFieldId(BoundPredicate predicate) {
        if (predicate instanceof BoundPredicate.Comparison comparison) {
            return comparison.fieldId();
        }
        if (predicate instanceof BoundPredicate.NullTest nullTest) {
            return nullTest.fieldId();
        }
        if (predicate instanceof BoundPredicate.FullText fullText) {
            return fullText.fieldId();
        }
        return null;
    }

    private static boolean semanticallyEqual(BoundPredicate left, BoundPredicate right) {
        if (left.equals(right)) {
            return true;
        }
        if (left instanceof BoundPredicate.Comparison a
                && right instanceof BoundPredicate.Comparison b) {
            return a.fieldId().equals(b.fieldId())
                    && a.operator().equals(b.operator())
                    && persistedEquals(a, b);
        }
        if (left instanceof BoundPredicate.NullTest a && right instanceof BoundPredicate.NullTest b) {
            return a.fieldId().equals(b.fieldId()) && a.expectNull() == b.expectNull();
        }
        if (left instanceof BoundPredicate.FullText a && right instanceof BoundPredicate.FullText b) {
            return a.fieldId().equals(b.fieldId())
                    && a.allTerms() == b.allTerms()
                    && new LinkedHashSet<>(a.queryTokens()).equals(new LinkedHashSet<>(b.queryTokens()))
                    && tokenizerIdsEqual(a, b);
        }
        if (left instanceof BoundPredicate.Not a && right instanceof BoundPredicate.Not b) {
            return semanticallyEqual(a.operand(), b.operand());
        }
        if (left instanceof BoundPredicate.Junction a && right instanceof BoundPredicate.Junction b) {
            return a.and() == b.and()
                    && ((semanticallyEqual(a.left(), b.left()) && semanticallyEqual(a.right(), b.right()))
                            || (semanticallyEqual(a.left(), b.right())
                                    && semanticallyEqual(a.right(), b.left())));
        }
        return false;
    }

    private static boolean tokenizerIdsEqual(
            BoundPredicate.FullText left, BoundPredicate.FullText right) {
        try {
            TokenizerId leftId = left.tokenizer().id();
            TokenizerId rightId = right.tokenizer().id();
            return leftId == null ? rightId == null : leftId.equals(rightId);
        } catch (RuntimeException failure) {
            return left.tokenizer() == right.tokenizer();
        }
    }
}
