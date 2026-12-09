package org.ozim.db.api;

import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.LifecycleException;

/**
 * A thread-confined attachment to a database.
 *
 * <p>A session owns its read and write transactions. Closing it is idempotent,
 * refuses to proceed while a transaction is active, and invalidates the session.</p>
 */
public interface Session extends AutoCloseable {
    /**
     * Starts a read transaction pinned to the current snapshot.
     *
     * @return a new read transaction
     * @throws LifecycleException with {@link ErrorCode#SESSION_CLOSED} after the
     *         session closed, or {@link ErrorCode#DATABASE_CLOSED} after the
     *         database closed
     */
    ReadTransaction read();

    /**
     * Starts a write transaction, including its durable begin when implemented by
     * the engine.
     *
     * @return a new write transaction
     * @throws LifecycleException with {@link ErrorCode#WRITER_TIMEOUT} when no
     *         serialized writer slot becomes available, {@link ErrorCode#SESSION_CLOSED}
     *         after the session closed, or {@link ErrorCode#DATABASE_CLOSED} after
     *         the database closed
     */
    WriteTransaction write();

    /**
     * Closes this session after its transactions have closed.
     *
     * @throws LifecycleException with {@link ErrorCode#ACTIVE_TRANSACTIONS} while
     *         a transaction is still active
     */
    @Override
    void close();
}
