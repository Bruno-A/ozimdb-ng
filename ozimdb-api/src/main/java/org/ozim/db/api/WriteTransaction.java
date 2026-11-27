package org.ozim.db.api;

import org.ozim.db.api.index.IndexRegistry;
import org.ozim.db.api.query.Query;
import org.ozim.db.api.schema.SchemaRegistry;

/**
 * A thread-confined write transaction with a private mutation overlay.
 *
 * <p>Closing an uncommitted transaction aborts it. Explicit commit and rollback
 * outcomes are durable transaction boundaries.</p>
 */
public interface WriteTransaction extends AutoCloseable {
    /**
     * Returns the transaction ID reserved by its durable begin.
     *
     * @return the transaction ID
     */
    TransactionId id();

    /**
     * Loads one managed object, including this transaction's overlay.
     *
     * @param oid the managed object identity
     * @param type the requested Java type
     * @param <T> the requested type
     * @return the loaded object
     */
    <T> T get(Oid oid, Class<T> type);

    /**
     * Creates a query bound to this transaction's visible catalogs and overlay.
     *
     * @param type the requested Java type
     * @param <T> the requested type
     * @return an immutable query builder
     */
    <T> Query<T> query(Class<T> type);

    /**
     * Persists a new object graph or returns the identity of an attached root.
     *
     * @param root the graph root
     * @param <T> the root type
     * @return the root OID
     */
    <T> Oid persist(T root);

    /**
     * Replaces one attached object while preserving its OID and class identity.
     *
     * @param oid the object identity
     * @param replacement the complete replacement graph
     */
    void update(Oid oid, Object replacement);

    /**
     * Deletes one attached object without cascading to referenced objects.
     *
     * @param oid the object identity
     */
    void delete(Oid oid);

    /**
     * Returns the transaction's schema registry.
     *
     * @return the schema registry
     */
    SchemaRegistry schemas();

    /**
     * Returns the transaction's index registry.
     *
     * @return the index registry
     */
    IndexRegistry indexes();

    /**
     * Commits this transaction's final overlay.
     */
    void commit();

    /**
     * Discards this transaction's overlay and durably aborts its reservation.
     */
    void rollback();

    /**
     * Closes this transaction, aborting it if it has not committed.
     */
    @Override
    void close();
}
