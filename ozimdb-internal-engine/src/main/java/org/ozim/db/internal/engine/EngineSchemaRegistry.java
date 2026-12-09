package org.ozim.db.internal.engine;

import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.schema.SchemaRegistration;
import org.ozim.db.api.schema.SchemaRegistry;

/**
 * The write-transaction schema registry of the Durable Core tracer.
 *
 * <p>Registration is explicit and atomic: it resolves every definition before it
 * stages any runtime binding or descriptor. Re-registering the identical
 * declaration is an idempotent no-op; a changed declaration fails closed.</p>
 */
final class EngineSchemaRegistry implements SchemaRegistry {

    private final EngineWriteTransaction transaction;

    EngineSchemaRegistry(EngineWriteTransaction transaction) {
        this.transaction = transaction;
    }

    @Override
    public SchemaRegistration register(SchemaDefinition... definitions) {
        return transaction.register(definitions);
    }
}
