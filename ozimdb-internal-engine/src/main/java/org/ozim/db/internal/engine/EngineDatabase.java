package org.ozim.db.internal.engine;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import org.ozim.db.api.Database;
import org.ozim.db.api.Session;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * The engine-owned database handle.
 *
 * <p>It owns the validated durable identity, the Directory Lease, and the
 * lifecycle fence. Close is idempotent, uses one shared cleaner, releases the OS
 * lease before the in-process fair lock, retains {@code LOCK}, and reports
 * {@code CLOSE_FAILED} until cleanup is proven. Session support and the
 * active-transaction close gate arrive with the SWMR milestone; because the
 * closed taxonomy has no CLOSING code, work attempted while a failed close is
 * still retrying reports {@code DATABASE_CLOSED}, which ticket 09 may refine.</p>
 */
final class EngineDatabase implements Database {

    enum State {
        OPEN,
        CLOSING,
        CLOSED
    }

    private final Path directory;
    private final UUID databaseUuid;
    private final DurableStorage storage;
    private final DirectoryLease lease;
    private final ReentrantLock closeLock = new ReentrantLock();
    private volatile State state = State.OPEN;

    EngineDatabase(Path directory, UUID databaseUuid, DurableStorage storage, DirectoryLease lease) {
        this.directory = directory;
        this.databaseUuid = databaseUuid;
        this.storage = storage;
        this.lease = lease;
    }

    @Override
    public Session session() {
        State current = state;
        if (current != State.OPEN) {
            throw EngineFailures.databaseClosed(directory, databaseUuid, current.name());
        }
        throw new UnsupportedOperationException(
                "Session and transaction support arrives with the SWMR milestone");
    }

    @Override
    public void close() {
        closeLock.lock();
        try {
            if (state == State.CLOSED) {
                return;
            }
            if (state == State.OPEN) {
                state = State.CLOSING;
            }
            java.io.IOException failure = null;
            try {
                storage.releaseLock(lease.lockPath());
            } catch (java.io.IOException exception) {
                failure = exception;
            }
            if (!lease.isReleased()) {
                throw EngineFailures.closeFailed(
                        directory,
                        databaseUuid,
                        "The Directory Lease release could not be proved complete",
                        lease.observations(),
                        failure);
            }
            state = State.CLOSED;
        } finally {
            closeLock.unlock();
        }
    }

    State state() {
        return state;
    }
}
