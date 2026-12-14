package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.ozim.db.api.Oid;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexKind;
import java.util.function.Function;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * The deterministic single-field planner of ticket 20.
 *
 * <p>Candidate narrowing follows the Query Planner Contract's algebra restricted
 * to its single-field slice: conjuncts of the top-level {@code AND} contribute
 * the intersection of their candidate sets, an applicable single-field ordered
 * index probes its logical entries (null as a first-class key state, present
 * values in fixed comparator order, OID tie-break), and every other conjunct —
 * {@code ne}, {@code NOT}, {@code OR}, full text, or a leaf with no matching
 * index — contributes the full row set as a recorded scan fallback. Every
 * candidate set is a superset of the rows where its leaf is {@code TRUE}, and
 * the exact residual predicate still runs over the candidates, so indexed and
 * scan execution return identical rows under three-valued logic. Duplicate
 * logical indexes all participate and are recorded in ascending Index ID
 * order. Composite probes, complete-{@code OR} unions, and safe normalization
 * arrive with ticket 21; this planner never narrows through them.</p>
 */
final class IndexPlanner {

    /** The outcome of one planning pass over the pinned rows. */
    record Plan(Set<Oid> candidates, List<Long> usedIndexIds, List<String> fallbackReasons,
            String operation) {
    }

    private IndexPlanner() {
    }

    static Plan plan(
            ClassId root,
            Function<FieldId, SchemaType> fieldTypeOf,
            BoundPredicate predicate,
            Map<Oid, IRObject> rows,
            List<IndexDescriptor> indexes) {
        Set<String> fallbacks = new LinkedHashSet<>();
        if (predicate == null) {
            fallbacks.add("no-predicate");
            return new Plan(new TreeSet<>(rows.keySet()), List.of(), List.copyOf(fallbacks), "scan");
        }
        List<BoundPredicate> conjuncts = new ArrayList<>();
        flattenAnd(predicate, conjuncts);
        Map<org.ozim.db.api.index.IndexId, List<Map.Entry<Oid, IRValue>>> entriesByIndex = new HashMap<>();
        Set<Oid> candidates = null;
        TreeSet<Long> used = new TreeSet<>();
        int usable = 0;
        for (BoundPredicate conjunct : conjuncts) {
            Probe probe = probe(conjunct, root, fieldTypeOf, rows, indexes, entriesByIndex, used);
            if (probe == null) {
                fallbacks.add(fallbackReason(conjunct));
                continue;
            }
            usable++;
            if (candidates == null) {
                candidates = new TreeSet<>(probe.oids());
            } else {
                candidates.retainAll(probe.oids());
            }
        }
        if (candidates == null) {
            return new Plan(new TreeSet<>(rows.keySet()), List.of(), List.copyOf(fallbacks), "scan");
        }
        String operation = usable == 1 && conjuncts.size() == 1 ? "index-probe" : "index-intersection";
        return new Plan(candidates, List.copyOf(used), List.copyOf(fallbacks), operation);
    }

    private record Probe(Set<Oid> oids) {
    }

    private static void flattenAnd(BoundPredicate predicate, List<BoundPredicate> conjuncts) {
        if (predicate instanceof BoundPredicate.Junction junction && junction.and()) {
            flattenAnd(junction.left(), conjuncts);
            flattenAnd(junction.right(), conjuncts);
        } else {
            conjuncts.add(predicate);
        }
    }

    private static Probe probe(
            BoundPredicate conjunct,
            ClassId root,
            Function<FieldId, SchemaType> fieldTypeOf,
            Map<Oid, IRObject> rows,
            List<IndexDescriptor> indexes,
            Map<org.ozim.db.api.index.IndexId, List<Map.Entry<Oid, IRValue>>> entriesByIndex,
            TreeSet<Long> used) {
        FieldId fieldId;
        SchemaType type;
        if (conjunct instanceof BoundPredicate.Comparison comparison) {
            if (comparison.operator().equals("ne")) {
                return null;
            }
            fieldId = comparison.fieldId();
            type = comparison.type();
        } else if (conjunct instanceof BoundPredicate.NullTest nullTest) {
            fieldId = nullTest.fieldId();
            type = fieldTypeOf.apply(fieldId);
            if (type == null) {
                return null;
            }
        } else {
            return null;
        }
        List<IndexDescriptor> matching = new ArrayList<>();
        for (IndexDescriptor candidate : indexes) {
            if (candidate.kind() == IndexKind.SINGLE_FIELD
                    && candidate.classId().equals(root)
                    && candidate.fieldIds().size() == 1
                    && candidate.fieldIds().get(0).equals(fieldId)) {
                matching.add(candidate);
            }
        }
        if (matching.isEmpty()) {
            return null;
        }
        try {
            Set<Oid> union = new TreeSet<>();
            for (IndexDescriptor index : matching) {
                List<Map.Entry<Oid, IRValue>> entries = entriesByIndex.computeIfAbsent(
                        index.indexId(), id -> buildEntries(index, type, rows));
                used.add(index.indexId().value());
                for (Map.Entry<Oid, IRValue> entry : entries) {
                    if (matches(conjunct, type, entry.getValue())) {
                        union.add(entry.getKey());
                    }
                }
            }
            return new Probe(union);
        } catch (RuntimeException failure) {
            return null;
        }
    }

    private static String fallbackReason(BoundPredicate conjunct) {
        if (conjunct instanceof BoundPredicate.Comparison comparison) {
            return comparison.operator().equals("ne") ? "unsupported-predicate" : "no-index";
        }
        if (conjunct instanceof BoundPredicate.NullTest) {
            return "no-index";
        }
        return "unsupported-predicate";
    }

    private static List<Map.Entry<Oid, IRValue>> buildEntries(
            IndexDescriptor index, SchemaType type, Map<Oid, IRObject> rows) {
        FieldId fieldId = index.fieldIds().get(0);
        List<Map.Entry<Oid, IRValue>> entries = new ArrayList<>(rows.size());
        for (Map.Entry<Oid, IRObject> row : rows.entrySet()) {
            entries.add(Map.entry(row.getKey(), ThreeValuedLogic.fieldValue(row.getValue(), fieldId)));
        }
        entries.sort(entryComparator(type));
        return entries;
    }

    private static Comparator<Map.Entry<Oid, IRValue>> entryComparator(SchemaType type) {
        return (left, right) -> {
            boolean leftNull = left.getValue() instanceof IRValue.NullValue;
            boolean rightNull = right.getValue() instanceof IRValue.NullValue;
            if (leftNull && rightNull) {
                return left.getKey().compareTo(right.getKey());
            }
            if (leftNull) {
                return -1;
            }
            if (rightNull) {
                return 1;
            }
            int byValue = PersistedComparators.compare(type, left.getValue(), right.getValue());
            return byValue != 0 ? byValue : left.getKey().compareTo(right.getKey());
        };
    }

    private static boolean matches(BoundPredicate conjunct, SchemaType type, IRValue stored) {
        if (conjunct instanceof BoundPredicate.NullTest nullTest) {
            boolean isNull = stored instanceof IRValue.NullValue;
            return isNull == nullTest.expectNull();
        }
        BoundPredicate.Comparison comparison = (BoundPredicate.Comparison) conjunct;
        if (stored instanceof IRValue.NullValue) {
            return false;
        }
        return switch (comparison.operator()) {
            case "eq" -> PersistedComparators.persistedEquals(type, stored, comparison.operand());
            case "gt" -> PersistedComparators.compare(type, stored, comparison.operand()) > 0;
            case "ge" -> PersistedComparators.compare(type, stored, comparison.operand()) >= 0;
            case "lt" -> PersistedComparators.compare(type, stored, comparison.operand()) < 0;
            case "le" -> PersistedComparators.compare(type, stored, comparison.operand()) <= 0;
            default -> false;
        };
    }

}
