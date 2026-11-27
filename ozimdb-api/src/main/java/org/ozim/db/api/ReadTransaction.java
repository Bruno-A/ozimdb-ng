package org.ozim.db.api;

import org.ozim.db.api.index.IndexCatalog;
import org.ozim.db.api.query.Query;
import org.ozim.db.api.schema.SchemaCatalog;

/**
 * A thread-confined read transaction pinned to one immutable database snapshot.
 *
 * <p>Closing a read transaction is idempotent and releases its pinned snapshot.</p>
 */
public interface ReadTransaction extends AutoCloseable {
    /**
     * Returns the transaction ID identifying this transaction's snapshot.
     *
     * @return the snapshot transaction ID
     */
    TransactionId snapshotTransactionId();

    /**
     * Loads one managed object from this snapshot.
     *
     * @param oid the managed object identity
     * @param type the requested Java type
     * @param <T> the requested type
     * @return the loaded object
     */
    <T> T get(Oid oid, Class<T> type);

    /**
     * Creates a query bound to this transaction's Schema Catalog and Index Catalog.
     *
     * @param type the requested Java type
     * @param <T> the requested type
     * @return an immutable query builder
     */
    <T> Query<T> query(Class<T> type);

    /**
     * Returns the schema catalog captured for this snapshot.
     *
     * @return the immutable schema catalog
     */
    SchemaCatalog schemas();

    /**
     * Returns the index catalog captured for this snapshot.
     *
     * @return the immutable index catalog
     */
    IndexCatalog indexes();

    /**
     * Closes this read transaction and releases its snapshot.
     */
    @Override
    void close();
}
