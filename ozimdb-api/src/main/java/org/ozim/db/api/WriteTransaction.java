package org.ozim.db.api;

import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.EntityNotFoundException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.exception.TransactionException;
import org.ozim.db.api.index.IndexRegistry;
import org.ozim.db.api.query.Query;
import org.ozim.db.api.schema.SchemaRegistry;

/**
 * A thread-confined write transaction with a private mutation overlay.
 *
 * <p>Closing an uncommitted transaction aborts it. Explicit commit and rollback
 * outcomes are durable transaction boundaries. Thread confinement is checked
 * before lifecycle state, so a call from any thread other than the owner fails
 * with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}, including after the
 * transaction closed.</p>
 */
public interface WriteTransaction extends AutoCloseable {
    /**
     * Returns the transaction ID reserved by its durable begin.
     *
     * @return the transaction ID
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    TransactionId id();

    /**
     * Loads one managed object, including this transaction's overlay.
     *
     * @param oid the managed object identity
     * @param type the requested Java type
     * @param <T> the requested type
     * @return the loaded object
     * @throws EntityNotFoundException with {@link ErrorCode#ENTITY_NOT_FOUND} when
     *         the OID is not visible, or {@link ErrorCode#TYPE_MISMATCH} when it
     *         does not identify the requested type
     * @throws SchemaException with {@link ErrorCode#CLASS_NOT_REGISTERED} when the
     *         requested type has no Runtime Java Binding
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after
     *         the transaction closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    <T> T get(Oid oid, Class<T> type);

    /**
     * Creates a query bound to this transaction's visible catalogs and overlay.
     *
     * @param type the requested Java type
     * @param <T> the requested type
     * @return an immutable query builder
     * @throws UnsupportedOperationException until the Query/Index milestone implements queries
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    <T> Query<T> query(Class<T> type);

    /**
     * Persists a new object graph or returns the identity of an attached root.
     *
     * @param root the graph root
     * @param <T> the root type
     * @return the root OID
     * @throws SchemaException with {@link ErrorCode#CLASS_NOT_REGISTERED} when the
     *         root type has no Runtime Java Binding, or {@link ErrorCode#FIELD_ACCESS_FAILED}
     *         when an accessor fails or returns an incompatible value
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED}
     *         after an ambiguous durable outcome; close and reopen the database
     *         to reconcile it
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after
     *         the transaction closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    <T> Oid persist(T root);

    /**
     * Replaces one attached object while preserving its OID and class identity.
     *
     * @param oid the object identity
     * @param replacement the complete replacement graph
     * @throws EntityNotFoundException with {@link ErrorCode#ENTITY_NOT_FOUND} when
     *         the OID is not visible, or {@link ErrorCode#TYPE_MISMATCH} when the
     *         replacement identifies another type
     * @throws TransactionException with {@link ErrorCode#AMBIGUOUS_ATTACHMENT}
     *         when the replacement is attached elsewhere
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED}
     *         after an ambiguous durable outcome; close and reopen the database
     *         to reconcile it
     * @throws SchemaException with {@link ErrorCode#CLASS_NOT_REGISTERED} or
     *         {@link ErrorCode#FIELD_ACCESS_FAILED} during capture
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after
     *         the transaction closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    void update(Oid oid, Object replacement);

    /**
     * Deletes one attached object without cascading to referenced objects.
     *
     * @param oid the object identity
     * @throws EntityNotFoundException with {@link ErrorCode#ENTITY_NOT_FOUND} when
     *         the OID is not visible
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED}
     *         after an ambiguous durable outcome; close and reopen the database
     *         to reconcile it
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after
     *         the transaction closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    void delete(Oid oid);

    /**
     * Returns the transaction's schema registry.
     *
     * @return the schema registry
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after
     *         the transaction closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    SchemaRegistry schemas();

    /**
     * Returns the transaction's index registry.
     *
     * <p>The returned registry rejects definitions and drops until the
     * Query/Index milestone implements them.</p>
     *
     * @return the index registry
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    IndexRegistry indexes();

    /**
     * Commits this transaction's final overlay.
     *
     * @throws TransactionException with {@link ErrorCode#EMPTY_TRANSACTION} when
     *         the transaction carries no net mutation, or
     *         {@link ErrorCode#COMMIT_FAILED} when the terminal definitively
     *         cannot be written
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED}
     *         after an ambiguous durable outcome; close and reopen the database
     *         to reconcile it
     * @throws SchemaException with {@link ErrorCode#FIELD_ACCESS_FAILED} when a
     *         captured value cannot be encoded in its canonical form
     * @throws DurabilityException with {@link ErrorCode#UNKNOWN_PUBLICATION_OUTCOME}
     *         when the durable outcome is ambiguous
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after
     *         the transaction closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    void commit();

    /**
     * Discards this transaction's overlay and durably aborts its reservation.
     *
     * @throws TransactionException with {@link ErrorCode#ROLLBACK_FAILED} when the
     *         abort definitively cannot be made durable
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED}
     *         after an ambiguous durable outcome; close and reopen the database
     *         to reconcile it
     * @throws DurabilityException with {@link ErrorCode#UNKNOWN_PUBLICATION_OUTCOME}
     *         when the abort outcome is ambiguous
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after
     *         the transaction closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    void rollback();

    /**
     * Closes this transaction, aborting it if it has not committed.
     *
     * @throws TransactionException with {@link ErrorCode#ROLLBACK_FAILED} when an
     *         uncommitted abort definitively cannot be made durable
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED}
     *         after an ambiguous durable outcome; close and reopen the database
     *         to reconcile it
     * @throws DurabilityException with {@link ErrorCode#UNKNOWN_PUBLICATION_OUTCOME}
     *         when the uncommitted abort outcome is ambiguous
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    @Override
    void close();
}
