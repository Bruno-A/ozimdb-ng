package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.index.IndexKind;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;

/**
 * Index evolution under schema change (ticket 22, governed by <em>Index
 * Evolution Under Field Removal or Rename</em>).
 *
 * <p>An {@code IndexId} is structural identity: owner Class ID, kind, ordered
 * Field IDs, and Tokenizer ID. Against the final target descriptor of a schema
 * commit each live index is evaluated as a whole: a key Field ID that no
 * longer survives in the concrete owner's descriptor, an ordered part that is
 * no longer ordered-eligible, or a full-text field that is no longer persisted
 * {@code STRING} drops the entire index (never shrunk, reordered, or rebound
 * by name); a structurally valid index retains its Index ID and rebuilds.
 * Rebuilds are logical in this engine — entries are materialized from the
 * final overlay rows at probe time (tickets 20–21) — so a retained index is
 * usable in the new generation exactly when its executable semantics are
 * available. Semantics are unavailable, and the definition stays internally
 * pending/unusable, when a full-text Tokenizer ID is not registered with the
 * database or when a key field changed migration-requiredly between retained
 * versions without a bound executable covering that transition. Pending status
 * never alters the descriptor or any public shape; the planner records
 * {@code pending-index} and scans instead.</p>
 */
final class IndexEvolution {

    private IndexEvolution() {
    }

    /** Returns whether one index remains structurally valid against a target descriptor. */
    static boolean isStructurallyValid(IndexDescriptor index, SchemaDescriptor target) {
        if (target == null) {
            return false;
        }
        Map<FieldId, FieldDescriptor> fields = fieldsById(target);
        for (FieldId fieldId : index.fieldIds()) {
            FieldDescriptor field = fields.get(fieldId);
            if (field == null) {
                return false;
            }
            if (index.kind() == IndexKind.FULL_TEXT) {
                if (field.type() != SchemaType.SimpleType.STRING) {
                    return false;
                }
            } else if (!PersistedComparators.isOrderedEligible(field.type())) {
                return false;
            }
        }
        return true;
    }

    /** Returns the descriptors valid against their owners' current descriptors, in order. */
    static List<IndexDescriptor> validAmong(
            List<IndexDescriptor> visible, Function<ClassId, SchemaDescriptor> currentDescriptor) {
        List<IndexDescriptor> valid = new ArrayList<>();
        for (IndexDescriptor descriptor : visible) {
            SchemaDescriptor target = currentDescriptor.apply(descriptor.classId());
            if (isStructurallyValid(descriptor, target)) {
                valid.add(descriptor);
            }
        }
        return List.copyOf(valid);
    }

    /**
     * Computes the internally pending Index IDs for a catalog generation: structurally
     * valid definitions whose executable semantics are unavailable in this generation
     * (unregistered full-text tokenizer, or a migration-required key change with no
     * bound executable covering the transition).
     *
     * @param indexes the live definitions of the generation
     * @param versionsOf every retained descriptor of one Class ID, in any order
     * @param upcasters the bound executables of this generation, by Class ID and step
     * @param tokenizerIds the tokenizer identities registered with the database
     * @return the pending Index IDs, ascending
     */
    static Set<IndexId> pendingIndexes(
            Collection<IndexDescriptor> indexes,
            Function<ClassId, List<SchemaDescriptor>> versionsOf,
            Map<ClassId, Map<DurableMigrationStep, Upcaster>> upcasters,
            Set<TokenizerId> tokenizerIds) {
        Set<IndexId> pending = new TreeSet<>();
        for (IndexDescriptor index : indexes) {
            List<SchemaDescriptor> versions = versionsOf.apply(index.classId());
            if (versions == null || versions.isEmpty()) {
                continue;
            }
            SchemaDescriptor current = versions.stream()
                    .max(Comparator.comparingInt(SchemaDescriptor::schemaVersion))
                    .orElseThrow();
            if (!isStructurallyValid(index, current)) {
                continue;
            }
            if (index.kind() == IndexKind.FULL_TEXT
                    && (index.tokenizerId() == null
                            || (!tokenizerIds.contains(index.tokenizerId())
                                    && !UnicodeTokenizer.ID.equals(index.tokenizerId())))) {
                pending.add(index.indexId());
                continue;
            }
            if (migrationDependent(index, versions, upcasters.get(index.classId()))) {
                pending.add(index.indexId());
            }
        }
        return Set.copyOf(pending);
    }

    /** Returns the pending Index IDs of one applied committed generation. */
    static Set<IndexId> pendingForAppliedState(
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<IndexId, IndexDescriptor> indexes,
            Map<ClassId, Map<DurableMigrationStep, Upcaster>> upcasters,
            Set<TokenizerId> tokenizerIds) {
        return pendingIndexes(
                indexes.values(),
                classId -> new ArrayList<>(descriptors.getOrDefault(classId, Map.of()).values()),
                upcasters,
                tokenizerIds);
    }

    /**
     * Stages the automatic whole-index drops of this transaction: every visible index
     * that is structurally invalid against the transaction's final staged descriptor
     * is dropped whole. Evaluation runs against the final net catalog, so a sequence
     * ending back at the retained shape drops nothing, and a duplicate explicit drop
     * collapses into the same net drop.
     */
    static void stageAutoDrops(EngineWriteTransaction transaction) {
        List<IndexDescriptor> invalid = new ArrayList<>();
        for (IndexDescriptor descriptor : transaction.rawVisibleIndexes()) {
            SchemaDescriptor target = transaction.descriptor(
                    descriptor.classId(), transaction.currentVersion(descriptor.classId()));
            if (!isStructurallyValid(descriptor, target)) {
                invalid.add(descriptor);
            }
        }
        for (IndexDescriptor descriptor : invalid) {
            transaction.stageIndexDrop(descriptor.indexId());
        }
    }

    /** Returns the pending Index IDs of a write transaction's staged generation. */
    static Set<IndexId> pendingForWriteTransaction(EngineWriteTransaction transaction) {
        Map<ClassId, List<SchemaDescriptor>> versions = new HashMap<>();
        transaction.baseState().descriptors().forEach((classId, byVersion) ->
                versions.put(classId, new ArrayList<>(byVersion.values())));
        transaction.catalogStaging().descriptorOverlay().forEach((classId, staged) -> {
            List<SchemaDescriptor> retained =
                    versions.computeIfAbsent(classId, key -> new ArrayList<>());
            retained.removeIf(descriptor -> descriptor.schemaVersion() == staged.schemaVersion());
            retained.add(staged);
        });
        return pendingIndexes(
                transaction.rawVisibleIndexes(),
                classId -> versions.getOrDefault(classId, List.of()),
                transaction.stagedUpcasters().applied(),
                transaction.database().tokenizers().keySet());
    }

    private static boolean migrationDependent(
            IndexDescriptor index,
            List<SchemaDescriptor> versions,
            Map<DurableMigrationStep, Upcaster> bound) {
        List<SchemaDescriptor> sorted = new ArrayList<>(versions);
        sorted.sort(Comparator.comparingInt(SchemaDescriptor::schemaVersion));
        for (int version = 0; version + 1 < sorted.size(); version++) {
            SchemaDescriptor from = sorted.get(version);
            SchemaDescriptor to = sorted.get(version + 1);
            Map<FieldId, FieldDescriptor> fromFields = fieldsById(from);
            Map<FieldId, FieldDescriptor> toFields = fieldsById(to);
            for (FieldId fieldId : index.fieldIds()) {
                FieldDescriptor source = fromFields.get(fieldId);
                FieldDescriptor target = toFields.get(fieldId);
                if (source == null || target == null) {
                    continue;
                }
                if (isMigrationRequiredChange(source, target)
                        && !covers(bound, from.schemaVersion(), to.schemaVersion())) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isMigrationRequiredChange(FieldDescriptor source, FieldDescriptor target) {
        if (!source.type().equals(target.type()) && !isWidening(source.type(), target.type())) {
            return true;
        }
        if (source.adapterVersion() != target.adapterVersion()
                || (source.adapterId() == null) != (target.adapterId() == null)
                || (source.adapterId() != null && !source.adapterId().equals(target.adapterId()))) {
            return true;
        }
        return !target.enumNames().containsAll(source.enumNames());
    }

    private static boolean isWidening(SchemaType from, SchemaType to) {
        return (from == SchemaType.PrimitiveType.INT && to == SchemaType.PrimitiveType.LONG)
                || (from == SchemaType.BoxedType.INT && to == SchemaType.BoxedType.LONG);
    }

    private static boolean covers(
            Map<DurableMigrationStep, Upcaster> bound, int fromVersion, int toVersion) {
        if (bound == null || bound.isEmpty()) {
            return false;
        }
        for (DurableMigrationStep step : bound.keySet()) {
            if (step.fromVersion() <= fromVersion && step.toVersion() >= toVersion) {
                return true;
            }
        }
        return false;
    }

    private static Map<FieldId, FieldDescriptor> fieldsById(SchemaDescriptor descriptor) {
        Map<FieldId, FieldDescriptor> fields = new HashMap<>();
        for (FieldDescriptor field : descriptor.fields()) {
            fields.put(field.fieldId(), field);
        }
        return fields;
    }

    /** Returns the pending Index IDs of one owner class within a set, ascending. */
    static Set<IndexId> pendingForClass(Set<IndexId> pending, Collection<IndexDescriptor> indexes) {
        Set<IndexId> owned = new LinkedHashSet<>();
        for (IndexDescriptor descriptor : indexes) {
            if (pending.contains(descriptor.indexId())) {
                owned.add(descriptor.indexId());
            }
        }
        return Set.copyOf(owned);
    }
}
