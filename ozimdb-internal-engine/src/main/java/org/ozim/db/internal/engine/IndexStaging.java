package org.ozim.db.internal.engine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.storage.log.MutationRecord;

/**
 * The write transaction's staged index catalog: definitions and drops staged
 * against the committed base catalog, published as one net diff.
 *
 * <p>Publication is net-final against the base: a definition staged and dropped
 * in the same transaction emits no record and never commits its provisional
 * Index ID (the ID returns to this transaction's reuse pool and, failing that,
 * to the allocator's next transaction), a drop of a committed definition
 * emits one {@code INDEX_DROP}, and a staged definition that survives emits
 * one {@code INDEX_DEFINE}. Duplicate logical definitions stay independent
 * under distinct Index IDs. Rollback discards the whole staging, so an aborted
 * index change leaves no catalog, allocator, or derived-state effect.</p>
 */
final class IndexStaging {

    private final Map<IndexId, IndexDescriptor> base;
    private final Map<IndexId, IndexDescriptor> stagedDefines = new TreeMap<>();
    private final TreeSet<IndexId> stagedDrops = new TreeSet<>();
    private final Deque<Long> reusableProvisionalIds = new ArrayDeque<>();

    IndexStaging(Map<IndexId, IndexDescriptor> base) {
        this.base = base;
    }

    /** Returns the descriptors visible to this transaction in ascending Index ID order. */
    List<IndexDescriptor> visible() {
        List<IndexDescriptor> visible = new ArrayList<>();
        for (Map.Entry<IndexId, IndexDescriptor> entry : base.entrySet()) {
            if (!stagedDrops.contains(entry.getKey())) {
                visible.add(entry.getValue());
            }
        }
        visible.addAll(stagedDefines.values());
        visible.sort((left, right) -> left.indexId().compareTo(right.indexId()));
        return List.copyOf(visible);
    }

    /** Returns whether one Index ID is visible in this transaction's catalog. */
    boolean isVisible(IndexId indexId) {
        return stagedDefines.containsKey(indexId)
                || (base.containsKey(indexId) && !stagedDrops.contains(indexId));
    }

    /** Stages one validated definition under its allocated Index ID. */
    void stageDefine(IndexDescriptor descriptor) {
        stagedDefines.put(descriptor.indexId(), descriptor);
    }

    /**
     * Stages one drop. A definition staged in this same transaction simply
     * vanishes and its provisional ID becomes reusable here; a committed
     * definition records a net drop.
     *
     * @return {@code true} when the Index ID was visible and the drop was staged
     */
    boolean stageDrop(IndexId indexId) {
        if (stagedDefines.remove(indexId) != null) {
            reusableProvisionalIds.addLast(indexId.value());
            return true;
        }
        if (base.containsKey(indexId) && !stagedDrops.contains(indexId)) {
            stagedDrops.add(indexId);
            return true;
        }
        return false;
    }

    /** Returns the next reusable provisional Index ID of this transaction, or {@code null}. */
    Long pollReusableProvisionalId() {
        return reusableProvisionalIds.pollFirst();
    }

    /** Returns the net drop and define records in canonical order (drops before defines). */
    List<MutationRecord> records() {
        List<MutationRecord> records = new ArrayList<>();
        for (IndexId indexId : stagedDrops) {
            records.add(new MutationRecord.IndexDrop(indexId.value()));
        }
        for (IndexDescriptor descriptor : stagedDefines.values()) {
            records.add(new MutationRecord.IndexDefine(
                    descriptor.indexId().value(),
                    SchemaValueCodec.encodeIndexDefineBody(descriptor)));
        }
        return records;
    }

    /** Returns the committed catalog after applying this transaction's net diff. */
    Map<IndexId, IndexDescriptor> applied() {
        Map<IndexId, IndexDescriptor> applied = new TreeMap<>(base);
        applied.keySet().removeAll(stagedDrops);
        applied.putAll(stagedDefines);
        return applied;
    }
}
