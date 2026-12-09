package org.ozim.db.internal.engine;

import org.ozim.db.api.TransactionId;

/**
 * The thread-confinement guard shared by sessions and their transactions.
 *
 * <p>A confined object records the thread that created it and refuses every other
 * thread before it inspects or mutates any state, so misuse cannot leak a
 * transaction slot, release a pinned snapshot, or consume an OID.</p>
 */
final class ThreadConfinement {

    private ThreadConfinement() {
    }

    static void require(
            Thread owner,
            EngineDatabase database,
            TransactionId transactionId,
            String scope,
            String operation) {
        Thread current = Thread.currentThread();
        if (current != owner) {
            throw EngineFailures.threadConfinementViolation(
                    database.directory(),
                    database.databaseUuid(),
                    transactionId,
                    scope,
                    operation,
                    owner.getName(),
                    current.getName());
        }
    }
}
