package org.ozim.db.internal.schema.runtime;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.ozim.db.api.Oid;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;

/**
 * Proves that every actual directed cycle in a managed graph contains a
 * supported POJO shell.
 *
 * <p>The validation graph contains managed-object nodes; structural
 * containers and present {@code Optional} values are transparent edge
 * carriers. Removing every supported POJO node must leave an acyclic graph:
 * a POJO elsewhere in the same strongly connected component does not
 * legalize an internal record-only or container-only subcycle. Container-only
 * cycles cannot be represented in stored intermediate form, so at capture
 * time they are rejected during traversal; this validator covers the
 * managed-object cycles of both capture staging and stored graphs.</p>
 */
final class GraphCycleValidator {

    private GraphCycleValidator() {
    }

    /**
     * Validates the graph reachable from {@code root}.
     *
     * @param root the reachable root OID
     * @param operation the public operation name for diagnostics
     * @param objectOf resolves one OID to its intermediate object, or
     *        {@code null} when the OID has no visible object
     * @param isRecord classifies one OID as a record construction (not a
     *        supported POJO shell)
     * @param classIdOf resolves one OID to its durable Class ID, or
     *        {@code null} when unknown
     * @throws SchemaException with {@code UNSUPPORTED_GRAPH_CYCLE} when a
     *         cycle without a supported POJO shell is reachable
     */
    static void requireSupportedCycles(
            Oid root,
            String operation,
            Function<Oid, IRObject> objectOf,
            Function<Oid, Boolean> isRecord,
            Function<Oid, ClassId> classIdOf) {
        Map<Oid, Set<Oid>> edges = reachableEdges(root, objectOf);
        List<Oid> cycle = findRecordOnlyCycle(edges, isRecord);
        if (cycle == null) {
            return;
        }
        Oid start = cycle.get(0);
        ClassId classId = classIdOf == null ? null : classIdOf.apply(start);
        if (classId == null) {
            IRObject startObject = objectOf.apply(start);
            classId = startObject == null ? null : startObject.classId();
        }
        throw new SchemaException(
                ErrorCode.UNSUPPORTED_GRAPH_CYCLE,
                operation,
                new SchemaException.Context(
                        start, classId, null, null, null, null, null, null, null, null, null,
                        null, null, null, null, null, null, null, null, null, cycle, null),
                "The graph reachable from OID " + root.value() + " contains a cycle "
                        + describe(cycle) + " with no supported POJO shell; "
                        + "record-only cycles cannot be captured or constructed",
                null);
    }

    private static String describe(List<Oid> cycle) {
        StringBuilder description = new StringBuilder();
        for (Oid oid : cycle) {
            if (description.length() > 0) {
                description.append(" -> ");
            }
            description.append(oid.value());
        }
        return description.toString();
    }

    private static Map<Oid, Set<Oid>> reachableEdges(Oid root, Function<Oid, IRObject> objectOf) {
        Map<Oid, Set<Oid>> edges = new LinkedHashMap<>();
        Deque<Oid> pending = new ArrayDeque<>();
        pending.add(root);
        Set<Oid> seen = new HashSet<>();
        seen.add(root);
        while (!pending.isEmpty()) {
            Oid oid = pending.removeFirst();
            Set<Oid> targets = new TreeSet<>();
            IRObject object = objectOf.apply(oid);
            if (object != null) {
                for (IRValue value : object.fields().values()) {
                    collectReferences(value, targets);
                }
            }
            edges.put(oid, targets);
            for (Oid target : targets) {
                if (seen.add(target)) {
                    pending.addLast(target);
                }
            }
        }
        return edges;
    }

    static void collectReferences(IRValue value, Set<Oid> targets) {
        if (value instanceof IRValue.OidReference reference) {
            targets.add(reference.oid());
        } else if (value instanceof IRValue.ArrayValue array) {
            for (IRValue element : array.values()) {
                collectReferences(element, targets);
            }
        } else if (value instanceof IRValue.ListValue list) {
            for (IRValue element : list.values()) {
                collectReferences(element, targets);
            }
        } else if (value instanceof IRValue.SetValue set) {
            for (IRValue element : set.values()) {
                collectReferences(element, targets);
            }
        } else if (value instanceof IRValue.MapValue map) {
            for (Map.Entry<IRValue, IRValue> entry : map.values().entrySet()) {
                collectReferences(entry.getKey(), targets);
                collectReferences(entry.getValue(), targets);
            }
        } else if (value instanceof IRValue.OptionalValue optional) {
            collectReferences(optional.value(), targets);
        }
    }

    private static List<Oid> findRecordOnlyCycle(Map<Oid, Set<Oid>> edges, Function<Oid, Boolean> isRecord) {
        Map<Oid, Integer> state = new HashMap<>();
        Deque<Oid> stack = new ArrayDeque<>();
        for (Oid oid : new TreeSet<>(edges.keySet())) {
            if (!Boolean.TRUE.equals(isRecord.apply(oid))) {
                continue;
            }
            List<Oid> cycle = visit(oid, edges, isRecord, state, stack);
            if (cycle != null) {
                return cycle;
            }
        }
        return null;
    }

    private static List<Oid> visit(
            Oid oid,
            Map<Oid, Set<Oid>> edges,
            Function<Oid, Boolean> isRecord,
            Map<Oid, Integer> state,
            Deque<Oid> stack) {
        Integer mark = state.get(oid);
        if (mark != null) {
            if (mark == 2) {
                List<Oid> cycle = new ArrayList<>();
                boolean onCycle = false;
                for (Oid entry : stack) {
                    if (entry.equals(oid)) {
                        onCycle = true;
                    }
                    if (onCycle) {
                        cycle.add(entry);
                    }
                }
                cycle.add(oid);
                return cycle;
            }
            return null;
        }
        state.put(oid, 2);
        stack.addLast(oid);
        for (Oid target : edges.getOrDefault(oid, Set.of())) {
            if (!Boolean.TRUE.equals(isRecord.apply(target))) {
                continue;
            }
            List<Oid> cycle = visit(target, edges, isRecord, state, stack);
            if (cycle != null) {
                return cycle;
            }
        }
        stack.removeLast();
        state.put(oid, 1);
        return null;
    }
}
