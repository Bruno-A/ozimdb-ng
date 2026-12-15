package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.ozim.db.api.Oid;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.index.IndexKind;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.internal.PredicateNode;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaType;

/**
 * The deterministic planner of tickets 20–21.
 *
 * <p>Candidate narrowing follows the Query Planner Contract's algebra with no
 * statistics: an applicable leaf probes a single-field, leading composite, or
 * matching-tokenizer full-text index; {@code AND} intersects its conjuncts
 * (a composite probe first consumes a contiguous leading equality/null prefix
 * plus at most one following range, every duplicate usable index of the chosen
 * shape participating); {@code OR} unions only when every branch is complete,
 * otherwise it contributes the full row set; {@code NOT} contributes the full
 * row set except for the safe normalization below (double negation and
 * null-test inversion), which the planner owns — normalization rewrites a
 * private copy for candidate generation only, the original predicate remains
 * the exact residual. Proven contradictions (see {@link PlannerContradictions})
 * are the empty candidate set. Every candidate set is a superset of the rows
 * where its predicate is {@code TRUE}, the exact three-valued residual still
 * runs over the candidates, and a descriptor that is absent from the pinned
 * catalog or whose fields are absent or ineligible in the pinned descriptor
 * is never probed, so pending and stale definitions fall back to scan.</p>
 */
final class IndexPlanner {

    /** The deterministic plan operations, each with its seam wire name. */
    enum Operation {
        SCAN("scan"),
        INDEX_PROBE("index-probe"),
        COMPOSITE_PROBE("composite-probe"),
        FULLTEXT_PROBE("fulltext-probe"),
        INDEX_INTERSECTION("index-intersection"),
        INDEX_UNION("index-union"),
        EMPTY("empty");

        private final String wire;

        Operation(String wire) {
            this.wire = wire;
        }

        String wire() {
            return wire;
        }
    }

    /** The recorded scan-fallback reasons, each with its seam wire name. */
    enum Fallback {
        NO_PREDICATE("no-predicate"),
        NO_INDEX("no-index"),
        UNSUPPORTED_PREDICATE("unsupported-predicate"),
        UNSUPPORTED_COMPOSITE("unsupported-composite"),
        TOKENIZER_MISMATCH("tokenizer-mismatch"),
        PENDING_INDEX("pending-index"),
        INCOMPLETE_OR("incomplete-or"),
        CONTRADICTION("contradiction"),
        MIGRATION("migration");

        private final String wire;

        Fallback(String wire) {
            this.wire = wire;
        }

        String wire() {
            return wire;
        }
    }

    /** The outcome of one planning pass over the pinned rows. */
    record Plan(Set<Oid> candidates, List<Long> usedIndexIds, List<Fallback> fallbackReasons,
            Operation operation) {
    }

    private IndexPlanner() {
    }

    static Plan plan(
            ClassId root,
            Function<FieldId, SchemaType> fieldTypeOf,
            BoundPredicate predicate,
            Map<Oid, IRObject> rows,
            List<IndexDescriptor> indexes,
            Set<IndexId> pendingIndexes) {
        if (predicate == null) {
            LinkedHashSet<Fallback> fallbacks = new LinkedHashSet<>(List.of(Fallback.NO_PREDICATE));
            return new Plan(new TreeSet<>(rows.keySet()), List.of(), List.copyOf(fallbacks), Operation.SCAN);
        }
        Evaluator evaluator = new Evaluator(root, fieldTypeOf, rows, indexes, pendingIndexes);
        Result result = evaluator.evaluate(normalize(predicate));
        return new Plan(
                result.candidates(), List.copyOf(result.used()), List.copyOf(result.fallbacks()), result.operation());
    }

    /**
     * Safe normalization for candidate generation only: double negation is
     * removed and {@code NOT(isNull)} / {@code NOT(isNotNull)} invert. No
     * De Morgan expansion and no {@code P OR NOT P} simplification is applied.
     */
    static BoundPredicate normalize(BoundPredicate predicate) {
        if (predicate instanceof BoundPredicate.Not not) {
            BoundPredicate operand = not.operand();
            if (operand instanceof BoundPredicate.Not inner) {
                return normalize(inner.operand());
            }
            if (operand instanceof BoundPredicate.NullTest nullTest) {
                return new BoundPredicate.NullTest(nullTest.fieldId(), !nullTest.expectNull());
            }
            return new BoundPredicate.Not(normalize(operand));
        }
        if (predicate instanceof BoundPredicate.Junction junction) {
            return new BoundPredicate.Junction(
                    normalize(junction.left()), normalize(junction.right()), junction.and());
        }
        return predicate;
    }

    private record Result(Set<Oid> candidates, boolean complete, TreeSet<Long> used,
            LinkedHashSet<Fallback> fallbacks, Operation operation) {

        static Result scan(TreeSet<Oid> all, Fallback reason) {
            return new Result(
                    new TreeSet<>(all), false, new TreeSet<>(),
                    new LinkedHashSet<>(List.of(reason)), Operation.SCAN);
        }

        static Result exact(Set<Oid> candidates, TreeSet<Long> used, Operation operation) {
            return new Result(new TreeSet<>(candidates), true, used, new LinkedHashSet<>(), operation);
        }

        static Result contradiction() {
            return new Result(
                    new TreeSet<>(), true, new TreeSet<>(),
                    new LinkedHashSet<>(List.of(Fallback.CONTRADICTION)), Operation.EMPTY);
        }
    }

    private record CompositeProbe(Set<Integer> consumed, Set<Oid> candidates) {
    }

    private static final class Evaluator {
        private final ClassId root;
        private final Function<FieldId, SchemaType> fieldTypeOf;
        private final Map<Oid, IRObject> rows;
        private final List<IndexDescriptor> indexes;
        private final Set<IndexId> pendingIndexes;
        private final TreeSet<Oid> all;

        Evaluator(
                ClassId root,
                Function<FieldId, SchemaType> fieldTypeOf,
                Map<Oid, IRObject> rows,
                List<IndexDescriptor> indexes,
                Set<IndexId> pendingIndexes) {
            this.root = root;
            this.fieldTypeOf = fieldTypeOf;
            this.rows = rows;
            this.indexes = indexes.stream()
                    .sorted(Comparator.comparingLong(descriptor -> descriptor.indexId().value()))
                    .toList();
            this.pendingIndexes = pendingIndexes == null ? Set.of() : pendingIndexes;
            this.all = new TreeSet<>(rows.keySet());
        }

        private boolean isPending(IndexDescriptor descriptor) {
            return pendingIndexes.contains(descriptor.indexId());
        }

        Result evaluate(BoundPredicate node) {
            if (node instanceof BoundPredicate.Comparison comparison) {
                return evaluateComparison(comparison);
            }
            if (node instanceof BoundPredicate.NullTest nullTest) {
                return evaluateNullTest(nullTest);
            }
            if (node instanceof BoundPredicate.FullText fullText) {
                return evaluateFullText(fullText);
            }
            if (node instanceof BoundPredicate.Not) {
                return Result.scan(all, Fallback.UNSUPPORTED_PREDICATE);
            }
            if (node instanceof BoundPredicate.Junction junction) {
                return junction.and() ? evaluateAnd(junction) : evaluateOr(junction);
            }
            throw new IllegalStateException("Unknown bound predicate: " + node);
        }

        private Result evaluateAnd(BoundPredicate.Junction junction) {
            List<BoundPredicate> conjuncts = new ArrayList<>();
            flatten(junction, true, conjuncts);
            if (PlannerContradictions.isContradiction(conjuncts)) {
                return Result.contradiction();
            }
            Set<Oid> candidates = null;
            TreeSet<Long> used = new TreeSet<>();
            LinkedHashSet<Fallback> fallbacks = new LinkedHashSet<>();
            boolean[] covered = new boolean[conjuncts.size()];
            boolean anyComposite = false;
            for (IndexDescriptor descriptor : indexes) {
                if (descriptor.kind() != IndexKind.COMPOSITE || !descriptor.classId().equals(root)
                        || isPending(descriptor)) {
                    continue;
                }
                if (!compositeTypesUsable(descriptor)) {
                    continue;
                }
                CompositeProbe probe = compositeProbe(descriptor, conjuncts);
                if (probe == null) {
                    continue;
                }
                anyComposite = true;
                used.add(descriptor.indexId().value());
                for (int index : probe.consumed()) {
                    covered[index] = true;
                }
                candidates = intersect(candidates, probe.candidates());
            }
            boolean complete = true;
            for (int index = 0; index < conjuncts.size(); index++) {
                if (covered[index]) {
                    continue;
                }
                Result child = evaluate(conjuncts.get(index));
                used.addAll(child.used());
                fallbacks.addAll(child.fallbacks());
                candidates = intersect(candidates, child.candidates());
                if (!child.complete()) {
                    complete = false;
                }
            }
            if (candidates == null) {
                candidates = new TreeSet<>(all);
            }
            Operation operation;
            if (used.isEmpty()) {
                operation = Operation.SCAN;
            } else if (anyComposite && allCovered(covered)) {
                operation = Operation.COMPOSITE_PROBE;
            } else {
                operation = Operation.INDEX_INTERSECTION;
            }
            return new Result(new TreeSet<>(candidates), complete, used, fallbacks, operation);
        }

        private Result evaluateOr(BoundPredicate.Junction junction) {
            List<BoundPredicate> branches = new ArrayList<>();
            flatten(junction, false, branches);
            List<Result> children = new ArrayList<>(branches.size());
            for (BoundPredicate branch : branches) {
                children.add(evaluate(branch));
            }
            LinkedHashSet<Fallback> fallbacks = new LinkedHashSet<>();
            for (Result child : children) {
                fallbacks.addAll(child.fallbacks());
            }
            if (children.stream().anyMatch(child -> !child.complete())) {
                fallbacks.add(Fallback.INCOMPLETE_OR);
                return new Result(new TreeSet<>(all), false, new TreeSet<>(), fallbacks, Operation.SCAN);
            }
            TreeSet<Oid> union = new TreeSet<>();
            TreeSet<Long> used = new TreeSet<>();
            for (Result child : children) {
                union.addAll(child.candidates());
                used.addAll(child.used());
            }
            return new Result(union, true, used, fallbacks, Operation.INDEX_UNION);
        }

        private Result evaluateComparison(BoundPredicate.Comparison comparison) {
            if (comparison.operator() == PredicateNode.Operator.NE) {
                return Result.scan(all, Fallback.UNSUPPORTED_PREDICATE);
            }
            List<IndexDescriptor> singles = matchingSingle(comparison.fieldId());
            if (!singles.isEmpty()) {
                Result probed = probeLeaf(comparison, singles, Operation.INDEX_PROBE);
                if (probed != null) {
                    return probed;
                }
            }
            if (comparison.operator() == PredicateNode.Operator.EQ) {
                List<IndexDescriptor> composites = matchingCompositeFirst(comparison.fieldId());
                if (!composites.isEmpty()) {
                    Result probed = probeLeaf(comparison, composites, Operation.COMPOSITE_PROBE);
                    if (probed != null) {
                        return probed;
                    }
                }
            }
            return Result.scan(all, leafFallbackReason(comparison.fieldId()));
        }

        private Result evaluateNullTest(BoundPredicate.NullTest nullTest) {
            List<IndexDescriptor> singles = matchingSingle(nullTest.fieldId());
            if (!singles.isEmpty()) {
                Result probed = probeLeaf(nullTest, singles, Operation.INDEX_PROBE);
                if (probed != null) {
                    return probed;
                }
            }
            List<IndexDescriptor> composites = matchingCompositeFirst(nullTest.fieldId());
            if (!composites.isEmpty()) {
                Result probed = probeLeaf(nullTest, composites, Operation.COMPOSITE_PROBE);
                if (probed != null) {
                    return probed;
                }
            }
            return Result.scan(all, leafFallbackReason(nullTest.fieldId()));
        }

        private Result evaluateFullText(BoundPredicate.FullText fullText) {
            TokenizerId queryTokenizer;
            try {
                queryTokenizer = fullText.tokenizer().id();
            } catch (RuntimeException failure) {
                return Result.scan(all, Fallback.TOKENIZER_MISMATCH);
            }
            if (queryTokenizer == null) {
                return Result.scan(all, Fallback.TOKENIZER_MISMATCH);
            }
            List<IndexDescriptor> usable = new ArrayList<>();
            boolean anyOnField = false;
            boolean anyMatchingTokenizer = false;
            boolean anyPendingOnField = false;
            for (IndexDescriptor descriptor : indexes) {
                if (descriptor.kind() != IndexKind.FULL_TEXT
                        || !descriptor.classId().equals(root)
                        || descriptor.fieldIds().isEmpty()
                        || !descriptor.fieldIds().get(0).equals(fullText.fieldId())) {
                    continue;
                }
                anyOnField = true;
                if (isPending(descriptor)) {
                    anyPendingOnField = true;
                    continue;
                }
                if (queryTokenizer.equals(descriptor.tokenizerId())) {
                    anyMatchingTokenizer = true;
                    if (fieldTypeOf.apply(fullText.fieldId()) == SchemaType.SimpleType.STRING) {
                        usable.add(descriptor);
                    }
                }
            }
            if (!usable.isEmpty()) {
                Result probed = probeLeaf(fullText, usable, Operation.FULLTEXT_PROBE);
                if (probed != null) {
                    return probed;
                }
                return Result.scan(all, Fallback.TOKENIZER_MISMATCH);
            }
            if (anyPendingOnField || anyMatchingTokenizer) {
                return Result.scan(all, Fallback.PENDING_INDEX);
            }
            if (anyOnField) {
                return Result.scan(all, Fallback.TOKENIZER_MISMATCH);
            }
            return Result.scan(all, Fallback.NO_INDEX);
        }

        private Result probeLeaf(
                BoundPredicate leaf, List<IndexDescriptor> descriptors, Operation operation) {
            try {
                TreeSet<Oid> candidates = new TreeSet<>();
                for (Map.Entry<Oid, IRObject> row : rows.entrySet()) {
                    if (ThreeValuedLogic.evaluate(leaf, row.getValue()) == ThreeValuedLogic.Tri.TRUE) {
                        candidates.add(row.getKey());
                    }
                }
                TreeSet<Long> used = new TreeSet<>();
                for (IndexDescriptor descriptor : descriptors) {
                    used.add(descriptor.indexId().value());
                }
                return Result.exact(candidates, used, operation);
            } catch (RuntimeException failure) {
                return null;
            }
        }

        private CompositeProbe compositeProbe(
                IndexDescriptor descriptor, List<BoundPredicate> conjuncts) {
            Set<Integer> consumed = new LinkedHashSet<>();
            int defining = 0;
            for (FieldId fieldId : descriptor.fieldIds()) {
                boolean hasEquality = false;
                boolean hasRange = false;
                boolean hasNull = false;
                List<Integer> ordinary = new ArrayList<>();
                for (int index = 0; index < conjuncts.size(); index++) {
                    BoundPredicate conjunct = conjuncts.get(index);
                    if (conjunct instanceof BoundPredicate.Comparison comparison
                            && comparison.fieldId().equals(fieldId)) {
                        ordinary.add(index);
                        if (comparison.operator() == PredicateNode.Operator.EQ) {
                            hasEquality = true;
                        } else if (comparison.operator() != PredicateNode.Operator.NE) {
                            hasRange = true;
                        }
                    } else if (conjunct instanceof BoundPredicate.NullTest nullTest
                            && nullTest.fieldId().equals(fieldId)) {
                        ordinary.add(index);
                        hasNull = true;
                    }
                }
                if (hasEquality || hasNull) {
                    defining++;
                    consumed.addAll(ordinary);
                    continue;
                }
                if (hasRange) {
                    if (defining == 0) {
                        return null;
                    }
                    consumed.addAll(ordinary);
                    break;
                }
                break;
            }
            if (defining == 0 || consumed.isEmpty()) {
                return null;
            }
            try {
                TreeSet<Oid> candidates = new TreeSet<>();
                for (Map.Entry<Oid, IRObject> row : rows.entrySet()) {
                    boolean matches = true;
                    for (int index : consumed) {
                        if (ThreeValuedLogic.evaluate(conjuncts.get(index), row.getValue())
                                != ThreeValuedLogic.Tri.TRUE) {
                            matches = false;
                            break;
                        }
                    }
                    if (matches) {
                        candidates.add(row.getKey());
                    }
                }
                return new CompositeProbe(consumed, candidates);
            } catch (RuntimeException failure) {
                return null;
            }
        }

        private boolean compositeTypesUsable(IndexDescriptor descriptor) {
            if (descriptor.fieldIds().size() < 2) {
                return false;
            }
            for (FieldId fieldId : descriptor.fieldIds()) {
                SchemaType type = fieldTypeOf.apply(fieldId);
                if (type == null || !PersistedComparators.isOrderedEligible(type)) {
                    return false;
                }
            }
            return true;
        }

        private List<IndexDescriptor> matchingSingle(FieldId fieldId) {
            List<IndexDescriptor> matching = new ArrayList<>();
            for (IndexDescriptor descriptor : indexes) {
                if (descriptor.kind() == IndexKind.SINGLE_FIELD
                        && !isPending(descriptor)
                        && descriptor.classId().equals(root)
                        && descriptor.fieldIds().size() == 1
                        && descriptor.fieldIds().get(0).equals(fieldId)) {
                    matching.add(descriptor);
                }
            }
            return matching;
        }

        private List<IndexDescriptor> matchingCompositeFirst(FieldId fieldId) {
            List<IndexDescriptor> matching = new ArrayList<>();
            for (IndexDescriptor descriptor : indexes) {
                if (descriptor.kind() == IndexKind.COMPOSITE
                        && !isPending(descriptor)
                        && descriptor.classId().equals(root)
                        && !descriptor.fieldIds().isEmpty()
                        && descriptor.fieldIds().get(0).equals(fieldId)
                        && compositeTypesUsable(descriptor)) {
                    matching.add(descriptor);
                }
            }
            return matching;
        }

        private Fallback leafFallbackReason(FieldId fieldId) {
            for (IndexDescriptor descriptor : indexes) {
                if (isPending(descriptor) && descriptor.classId().equals(root)
                        && descriptor.fieldIds().contains(fieldId)) {
                    return Fallback.PENDING_INDEX;
                }
            }
            for (IndexDescriptor descriptor : indexes) {
                if (descriptor.kind() == IndexKind.COMPOSITE
                        && descriptor.classId().equals(root)
                        && descriptor.fieldIds().contains(fieldId)) {
                    return Fallback.UNSUPPORTED_COMPOSITE;
                }
            }
            return Fallback.NO_INDEX;
        }

        private static void flatten(
                BoundPredicate predicate, boolean and, List<BoundPredicate> out) {
            if (predicate instanceof BoundPredicate.Junction junction && junction.and() == and) {
                flatten(junction.left(), and, out);
                flatten(junction.right(), and, out);
            } else {
                out.add(predicate);
            }
        }

        private static Set<Oid> intersect(Set<Oid> candidates, Set<Oid> next) {
            if (candidates == null) {
                return new TreeSet<>(next);
            }
            candidates.retainAll(next);
            return candidates;
        }

        private static boolean allCovered(boolean[] covered) {
            for (boolean value : covered) {
                if (!value) {
                    return false;
                }
            }
            return true;
        }
    }
}
