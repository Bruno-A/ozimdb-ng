package org.ozim.db.api;

import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.TransactionException;

/**
 * A thread-confined attachment to a database.
 *
 * <p>A session owns its read and write transactions and the attachment
 * ownership of the exact instances it has persisted or hydrated. Closing it
 * is idempotent, refuses to proceed while a transaction is active, releases
 * that attachment ownership, and invalidates the session.
 * Thread confinement is checked before lifecycle state, so a call from any thread
 * other than the owner always fails with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION},
 * including after the session closed.</p>
 */
public interface Session extends AutoCloseable {
    /**
     * Starts a read transaction pinned to the current snapshot.
     *
     * @return a new read transaction
     * @throws LifecycleException with {@link ErrorCode#SESSION_CLOSED} after the
     *         session closed, or {@link ErrorCode#DATABASE_CLOSED} after the
     *         database closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that created this session
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED}
     *         after an ambiguous durable outcome; close and reopen to reconcile it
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
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that created this session
     * @throws IllegalStateException when the calling thread already holds the
     *         serialized writer position; commit, roll back, or close the open
     *         write transaction before starting another
     * @throws TransactionException when the durable reservation fails, with the
     *         mapped transaction code
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED}
     *         after an ambiguous durable outcome; close and reopen to reconcile it
     * @throws DurabilityException with {@link ErrorCode#UNKNOWN_PUBLICATION_OUTCOME}
     *         when the reservation outcome is ambiguous, or with a mapped storage
     *         code when the log cannot be read
     */
    WriteTransaction write();

    /**
     * Closes this session after its transactions have closed.
     *
     * @throws LifecycleException with {@link ErrorCode#ACTIVE_TRANSACTIONS} while
     *         a transaction is still active
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that created this session
     */
    @Override
    void close();
}
