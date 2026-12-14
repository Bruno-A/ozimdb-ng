package org.ozim.db.internal.engine;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import org.ozim.db.api.ReadTransaction;
import org.ozim.db.api.Session;
import org.ozim.db.api.WriteTransaction;

/**
 * One thread-confined session of an open database.
 *
 * <p>A session starts read and write transactions and refuses to close while one
 * is still active. It performs no durable work of its own. Closing a session
 * releases the attachment ownership of every instance it owns, so a later
 * session may persist those exact instances under new OIDs.</p>
 */
final class EngineSession implements Session {

    private final EngineDatabase database;
    private final ThreadConfinement confinement;
    private final Set<Object> transactions = Collections.newSetFromMap(new IdentityHashMap<>());
    private boolean closed;

    EngineSession(EngineDatabase database) {
        this.database = database;
        this.confinement = new ThreadConfinement(database, "session");
    }

    @Override
    public ReadTransaction read() {
        requireOwner("read");
        requireOpen();
        if (!database.acquireTransactionSlot()) {
            throw EngineFailures.databaseClosed(
                    database.directory(), database.databaseUuid(), database.stateName());
        }
        try {
            EngineReadTransaction transaction = new EngineReadTransaction(this, database, database.state());
            transactions.add(transaction);
            return transaction;
        } catch (RuntimeException exception) {
            database.transactionFinished();
            throw exception;
        }
    }

    @Override
    public WriteTransaction write() {
        requireOwner("write");
        requireOpen();
        EngineWriteTransaction transaction = EngineWriteTransaction.begin(this, database);
        transactions.add(transaction);
        return transaction;
    }

    @Override
    public void close() {
        requireOwner("close");
        if (closed) {
            return;
        }
        if (!transactions.isEmpty()) {
            throw EngineFailures.sessionActiveTransactions(
                    database.directory(), database.databaseUuid(), transactions.size());
        }
        closed = true;
        database.attachments().releaseSession(this);
    }

    void transactionFinished(Object transaction) {
        transactions.remove(transaction);
        database.transactionFinished();
    }

    private void requireOwner(String operation) {
        confinement.require(operation);
    }

    private void requireOpen() {
        if (closed) {
            throw EngineFailures.sessionClosed(database.directory(), database.databaseUuid());
        }
        if (database.isClosedOrClosing()) {
            throw EngineFailures.databaseClosed(database.directory(), database.databaseUuid(), database.stateName());
        }
        if (database.isPoisoned()) {
            throw database.poisoned(null);
        }
        if (database.isFailed()) {
            throw database.failed();
        }
        if (!database.isOpen()) {
            throw EngineFailures.databaseClosed(
                    database.directory(), database.databaseUuid(), database.stateName());
        }
    }
}
