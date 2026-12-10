package org.ozim.db.internal.engine;

import org.ozim.db.api.TransactionId;

/**
 * The thread-confinement guard of one session or transaction.
 *
 * <p>The guard captures the owning thread and the scope it protects. It refuses
 * every other thread before the caller inspects or mutates any state, so misuse
 * cannot leak a transaction slot, release a pinned snapshot, or consume an OID.</p>
 */
final class ThreadConfinement {

    private final EngineDatabase database;
    private final String scope;
    private final Thread owner;

    ThreadConfinement(EngineDatabase database, String scope) {
        this.database = database;
        this.scope = scope;
        this.owner = Thread.currentThread();
    }

    void require(String operation) {
        require(operation, null);
    }

    void require(String operation, TransactionId transactionId) {
        Thread current = Thread.currentThread();
        if (current != owner) {
            throw EngineFailures.threadConfinementViolation(
                    database.directory(),
                    database.databaseUuid(),
                    database.stateName(),
                    transactionId,
                    scope,
                    operation,
                    owner.getName(),
                    current.getName());
        }
    }
}
