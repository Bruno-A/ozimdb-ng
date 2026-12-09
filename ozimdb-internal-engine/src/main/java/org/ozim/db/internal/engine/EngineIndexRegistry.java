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

    @Override
    public IndexId define(org.ozim.db.api.index.IndexDefinition definition) {
        throw new UnsupportedOperationException(
                "Index definitions arrive with the Query/Index milestone; the Durable Core tracer persists scalar objects only");
    }

    @Override
    public void drop(IndexId indexId) {
        throw new UnsupportedOperationException(
                "Index definitions arrive with the Query/Index milestone; the Durable Core tracer persists scalar objects only");
    }
}
