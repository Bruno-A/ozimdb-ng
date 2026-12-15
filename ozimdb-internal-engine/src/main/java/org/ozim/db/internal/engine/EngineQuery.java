package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.ozim.db.api.Oid;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.QueryException;
import org.ozim.db.api.query.Predicate;
import org.ozim.db.api.query.Query;
import org.ozim.db.api.query.Sort;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.HydrationContext;
import org.ozim.db.internal.schema.runtime.SchemaRuntime;
import org.ozim.db.internal.storage.seam.QueryPlanInjection;

/**
 * The snapshot-bound scan query of ticket 18.
 *
 * <p>Construction captures the exact root Class ID, the runtime binding generation, and the
 * current descriptor of the creating transaction. {@code where(...)} and {@code orderBy(...)}
 * bind eagerly against that generation; {@code list()} scans the captured snapshot (or, for a
 * write transaction, the live private overlay), evaluates the bound predicate with exact
 * three-valued logic over persisted values — never invoking a Java accessor — then sorts,
 * paginates, and hydrates only the selected page. Rows stored below the pinned current
 * version are migrated at the intermediate-representation level for predicate and sort
 * evaluation whenever either is present and the row's chain involves an executable
 * upcaster step, so an upcaster that rewrites a surviving field
 * changes which rows match and how they order; index probing over stored values is not a
 * safe superset then, so execution falls back to a scan (recorded {@code migration}).
 * Purely automatic evolution never rewrites a surviving value, so stored evaluation (and
 * probing) remains exact there. A
 * missing executor or chain for such a row fails the affected query. Migration for
 * evaluation constructs no Java object, so page-only hydration is preserved: off-page
 * rows are never constructed. Without a predicate or a sort no migration is evaluated and
 * the planner narrows candidates as usual. The deterministic planner otherwise narrows
 * candidates through the catalog captured at construction (single-field, composite
 * leading-prefix, and matching-tokenizer full-text probes, with recorded scan
 * fallbacks); the exact residual predicate still runs over every candidate, so
 * indexed and scan execution return identical rows.</p>
 */
final class EngineQuery<T> implements Query<T> {

    private final QuerySource source;
    private final Class<T> type;
    private final ClassId classId;
    private final QueryBinding binder;
    private final BoundPredicate predicate;
    private final List<IndexDescriptor> indexes;
    private final java.util.Set<org.ozim.db.api.index.IndexId> pendingIndexes;
    private final List<QueryBinding.BoundSort> sorts;
    private final long offset;
    private final Long limit;

    EngineQuery(QuerySource source, Class<T> type, ClassId classId, ClassBinding binding,
            org.ozim.db.api.schema.SchemaDescriptor descriptor) {
        this(
                source,
                type,
                classId,
                new QueryBinding(
                        type,
                        classId,
                        binding,
                        descriptor,
                        source.tokenizers(),
                        source::attachedOidOf,
                        source.snapshotTransactionId(),
                        source.directory(),
                        source.databaseUuid()),
                null,
                source.indexesOf(classId),
                source.pendingIndexesOf(classId),
                List.of(),
                0L,
                null);
    }

    private EngineQuery(
            QuerySource source,
            Class<T> type,
            ClassId classId,
            QueryBinding binder,
            BoundPredicate predicate,
            List<IndexDescriptor> indexes,
            java.util.Set<org.ozim.db.api.index.IndexId> pendingIndexes,
            List<QueryBinding.BoundSort> sorts,
            long offset,
            Long limit) {
        this.source = source;
        this.type = type;
        this.classId = classId;
        this.binder = binder;
        this.predicate = predicate;
        this.indexes = indexes;
        this.pendingIndexes = pendingIndexes;
        this.sorts = sorts;
        this.offset = offset;
        this.limit = limit;
    }

    @Override
    public Query<T> where(Predicate<? super T> predicate) {
        source.requireOpen("where");
        if (predicate == null) {
            throw new QueryException(ErrorCode.INVALID_QUERY, "where", "Query predicate cannot be null");
        }
        BoundPredicate bound = binder.bindPredicate(predicate, "where");
        BoundPredicate combined =
                this.predicate == null ? bound : new BoundPredicate.Junction(this.predicate, bound, true);
        return new EngineQuery<>(source, type, classId, binder, combined, indexes, pendingIndexes, sorts, offset, limit);
    }

    @Override
    @SafeVarargs
    public final Query<T> orderBy(Sort<T>... sorts) {
        source.requireOpen("orderBy");
        if (sorts == null) {
            throw new IllegalArgumentException("Sort array cannot be null");
        }
        Sort<T>[] copy = sorts.clone();
        for (Sort<T> sort : copy) {
            if (sort == null) {
                throw new IllegalArgumentException("Sort key cannot be null");
            }
        }
        List<QueryBinding.BoundSort> combined = new ArrayList<>(this.sorts.size() + copy.length);
        combined.addAll(this.sorts);
        for (Sort<T> sort : copy) {
            combined.add(binder.bindSort(sort, "orderBy"));
        }
        return new EngineQuery<>(
                source, type, classId, binder, predicate, indexes, pendingIndexes, List.copyOf(combined), offset, limit);
    }

    @Override
    public Query<T> offset(long offset) {
        source.requireOpen("offset");
        if (offset < 0) {
            throw new IllegalArgumentException("Query offset cannot be negative");
        }
        return new EngineQuery<>(source, type, classId, binder, predicate, indexes, pendingIndexes, sorts, offset, limit);
    }

    @Override
    public Query<T> limit(long limit) {
        source.requireOpen("limit");
        if (limit < 0) {
            throw new IllegalArgumentException("Query limit cannot be negative");
        }
        return new EngineQuery<>(source, type, classId, binder, predicate, indexes, pendingIndexes, sorts, offset, limit);
    }

    @Override
    public List<T> list() {
        source.requireOpen("list");
        Map<Oid, IRObject> rows = source.objectsOf(classId);
        int targetVersion = binder.descriptor().schemaVersion();
        boolean needsEvaluation = predicate != null || !sorts.isEmpty();
        HydrationContext context = needsEvaluation ? source.hydrationContext() : null;
        boolean migrationRelevant = needsEvaluation
                && rows.values().stream()
                        .filter(row -> row.classId().equals(classId))
                        .anyMatch(row -> row.schemaVersion() < targetVersion
                                && !SchemaRuntime.isAutomaticMigration(
                                        classId, row.schemaVersion(), targetVersion, context));
        Map<Oid, IRObject> evaluationRows = migrationRelevant ? migrateRows(rows, context) : rows;
        IndexPlanner.Plan plan;
        if (migrationRelevant) {
            // Stored-value index candidates are not a safe superset once an
            // upcaster may rewrite a surviving field, so probing falls back
            // to the scan over post-upcast values.
            plan = new IndexPlanner.Plan(
                    new java.util.TreeSet<>(rows.keySet()), List.of(),
                    List.of(IndexPlanner.Fallback.MIGRATION), IndexPlanner.Operation.SCAN);
        } else {
            plan = IndexPlanner.plan(
                    classId, binder::fieldTypeOf, predicate, rows, indexes, pendingIndexes);
        }
        QueryPlanInjection.record(new QueryPlanInjection.Plan(
                classId.value(), plan.operation().wire(), plan.usedIndexIds(),
                plan.fallbackReasons().stream().map(IndexPlanner.Fallback::wire).toList(), predicate != null));
        List<Map.Entry<Oid, IRObject>> matched = new ArrayList<>();
        for (Map.Entry<Oid, IRObject> row : rows.entrySet()) {
            if (!row.getValue().classId().equals(classId)) {
                continue;
            }
            if (!plan.candidates().contains(row.getKey())) {
                continue;
            }
            if (predicate == null
                    || ThreeValuedLogic.evaluate(predicate, evaluationRows.get(row.getKey()))
                            == ThreeValuedLogic.Tri.TRUE) {
                matched.add(Map.entry(row.getKey(), evaluationRows.get(row.getKey())));
            }
        }
        matched.sort(this::compareRows);
        List<T> results = new ArrayList<>();
        long skipped = 0;
        for (Map.Entry<Oid, IRObject> row : matched) {
            if (skipped < offset) {
                skipped++;
                continue;
            }
            if (limit != null && results.size() >= limit) {
                break;
            }
            results.add(type.cast(source.hydrate(row.getKey(), type)));
        }
        return List.copyOf(results);
    }

    /**
     * Returns the evaluation rows: every root-class row stored below the pinned
     * current version migrated to that version at the IR level (once per row in
     * this execution), every other row unchanged. A missing chain or executor
     * fails the query here, before any Java construction.
     */
    private Map<Oid, IRObject> migrateRows(Map<Oid, IRObject> rows, HydrationContext context) {
        int targetVersion = binder.descriptor().schemaVersion();
        Map<Oid, IRObject> migrated = new java.util.TreeMap<>(rows);
        for (Map.Entry<Oid, IRObject> row : rows.entrySet()) {
            IRObject stored = row.getValue();
            if (!stored.classId().equals(classId)
                    || stored.schemaVersion() >= targetVersion
                    || SchemaRuntime.isAutomaticMigration(
                            classId, stored.schemaVersion(), targetVersion, context)) {
                // Purely automatic evolution never rewrites a surviving
                // field's value, so the stored row already evaluates exactly
                // as its migrated form would.
                continue;
            }
            var storedDescriptor = context.descriptorOf(classId, stored.schemaVersion());
            migrated.put(row.getKey(), SchemaRuntime.migrateObject(
                    row.getKey(), stored, storedDescriptor, binder.descriptor(), context));
        }
        return migrated;
    }

    private int compareRows(Map.Entry<Oid, IRObject> left, Map.Entry<Oid, IRObject> right) {
        for (QueryBinding.BoundSort sort : sorts) {
            IRValue leftValue = ThreeValuedLogic.fieldValue(left.getValue(), sort.fieldId());
            IRValue rightValue = ThreeValuedLogic.fieldValue(right.getValue(), sort.fieldId());
            boolean leftNull = leftValue instanceof IRValue.NullValue;
            boolean rightNull = rightValue instanceof IRValue.NullValue;
            if (leftNull && rightNull) {
                continue;
            }
            if (leftNull) {
                return sort.direction() == Sort.Direction.ASC ? -1 : 1;
            }
            if (rightNull) {
                return sort.direction() == Sort.Direction.ASC ? 1 : -1;
            }
            int comparison = PersistedComparators.compare(sort.type(), leftValue, rightValue);
            if (comparison != 0) {
                return sort.direction() == Sort.Direction.DESC ? -Integer.signum(comparison) : comparison;
            }
        }
        return left.getKey().compareTo(right.getKey());
    }

    @Override
    public String toString() {
        return "EngineQuery[root=" + classId + ", offset=" + offset + ", limit=" + limit + "]";
    }
}
