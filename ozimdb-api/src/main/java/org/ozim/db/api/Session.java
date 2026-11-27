package org.ozim.db.api;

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
     */
    ReadTransaction read();

    /**
     * Starts a write transaction, including its durable begin when implemented by
     * the engine.
     *
     * @return a new write transaction
     */
    WriteTransaction write();

    /**
     * Closes this session after its transactions have closed.
     */
    @Override
    void close();
}
