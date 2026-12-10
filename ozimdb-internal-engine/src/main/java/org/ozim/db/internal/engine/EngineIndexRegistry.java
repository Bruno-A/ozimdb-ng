package org.ozim.db.internal.engine;

import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.index.IndexRegistry;

/**
 * The write-transaction index registry of the Durable Core tracer.
 *
 * <p>Index definitions arrive with the Query/Index milestone. The registry is
 * present so the accepted {@code WriteTransaction} surface is complete; every
 * operation fails with an actionable {@link UnsupportedOperationException} rather
 * than pretending to define an index.</p>
 */
final class EngineIndexRegistry implements IndexRegistry {

    private static final String UNSUPPORTED =
            "Index definitions arrive with the Query/Index milestone; "
                    + "the Durable Core tracer persists scalar objects only";

    private final EngineWriteTransaction transaction;

    EngineIndexRegistry(EngineWriteTransaction transaction) {
        this.transaction = transaction;
    }

    @Override
    public IndexId define(org.ozim.db.api.index.IndexDefinition definition) {
        transaction.requireActive("define");
        transaction.requireWritable();
        throw new UnsupportedOperationException(UNSUPPORTED);
    }

    @Override
    public void drop(IndexId indexId) {
        transaction.requireActive("drop");
        transaction.requireWritable();
        throw new UnsupportedOperationException(UNSUPPORTED);
    }
}
