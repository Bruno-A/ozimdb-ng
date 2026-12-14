package org.ozim.db.internal.engine;

import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.index.IndexDefinition;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.index.IndexRegistry;
import org.ozim.db.internal.storage.log.MutationLogException;

/**
 * The write-transaction index registry: eager definition binding and
 * transactional publication of the staged index catalog.
 *
 * <p>{@code define(...)} validates the whole definition against the
 * transaction's staged schema generation before allocating an Index ID or
 * staging anything, so a rejected definition leaves no catalog, allocator, or
 * derived-state effect. Definitions and drops live in the transaction's
 * private overlay and publish atomically with its object mutations as one net
 * {@code INDEX_DEFINE}/{@code INDEX_DROP} diff; a rollback discards them whole
 * and the provisional ID may be reused by a later transaction.</p>
 */
final class EngineIndexRegistry implements IndexRegistry {

    private final EngineWriteTransaction transaction;

    EngineIndexRegistry(EngineWriteTransaction transaction) {
        this.transaction = transaction;
    }

    @Override
    @SuppressWarnings("unchecked")
    public IndexId define(IndexDefinition definition) {
        transaction.requireActive("define");
        transaction.requireWritable();
        if (definition == null) {
            throw new IllegalArgumentException("Index definition cannot be null");
        }
        IndexDefinitionBinder.BoundDefinition bound =
                IndexDefinitionBinder.bind(transaction, definition);
        IndexId indexId = allocateIndexId();
        IndexDescriptor descriptor = bound.withId(indexId);
        transaction.stageIndexDefine(descriptor);
        return indexId;
    }

    @Override
    public void drop(IndexId indexId) {
        transaction.requireActive("drop");
        transaction.requireWritable();
        if (indexId == null) {
            throw new IllegalArgumentException("Index ID cannot be null");
        }
        if (!transaction.stageIndexDrop(indexId)) {
            throw new SchemaException(
                    ErrorCode.INVALID_INDEX_DEFINITION,
                    "drop",
                    "Index ID " + indexId + " does not identify a live index in this transaction; "
                            + "nothing was dropped");
        }
    }

    private IndexId allocateIndexId() {
        Long reusable = transaction.pollReusableIndexId();
        if (reusable != null) {
            return IndexId.of(reusable);
        }
        try {
            return IndexId.of(transaction.allocateIndexIdFromLog());
        } catch (MutationLogException failure) {
            if (failure.failure() == org.ozim.db.internal.storage.log.MutationLogFailure.INDEX_ID_EXHAUSTED) {
                throw new SchemaException(
                        ErrorCode.INDEX_ID_EXHAUSTED,
                        "define",
                        "No positive Index ID remains above the committed index high-water mark",
                        failure);
            }
            throw failure;
        }
    }
}
