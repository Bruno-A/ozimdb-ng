package org.ozim.db.api;

import org.ozim.db.api.exception.EntityNotFoundException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.index.IndexCatalog;
import org.ozim.db.api.query.Query;
import org.ozim.db.api.schema.SchemaCatalog;

/**
 * A thread-confined read transaction pinned to one immutable database snapshot.
 *
 * <p>Closing a read transaction is idempotent and releases its pinned snapshot.
 * Thread confinement is checked before lifecycle state, so a call from any thread
 * other than the owner fails with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION},
 * including after the transaction closed.</p>
 */
public interface ReadTransaction extends AutoCloseable {
    /**
     * Returns the transaction ID identifying this transaction's snapshot.
     *
     * @return the snapshot transaction ID
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after
     *         the transaction closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    TransactionId snapshotTransactionId();

    /**
     * Loads one managed object from this snapshot.
     *
     * @param oid the managed object identity
     * @param type the requested Java type
     * @param <T> the requested type
     * @return the loaded object
     * @throws EntityNotFoundException with {@link ErrorCode#ENTITY_NOT_FOUND} when
     *         the OID is not visible, or {@link ErrorCode#TYPE_MISMATCH} when it
     *         does not identify the requested type
     * @throws SchemaException with {@link ErrorCode#CLASS_NOT_REGISTERED} when the
     *         requested type has no Runtime Java Binding in this snapshot,
     *         {@link ErrorCode#UNSUPPORTED_GRAPH_CYCLE} when the stored graph
     *         contains a cycle with no supported POJO shell under the current
     *         bindings, {@link ErrorCode#UNSUPPORTED_CONTAINER_VALUE} when a
     *         stored container cannot be materialized without losing entries,
     *         {@link ErrorCode#MIGRATION_REQUIRED} when a stored object needs a
     *         migration that no retained path covers,
     *         {@link ErrorCode#UPCASTER_MISSING} when a retained migration path
     *         has no bound executable upcaster in this snapshot, or
     *         {@link ErrorCode#MIGRATION_FAILED} when a bound upcaster throws
     *         or returns output that does not exactly match its target schema;
     *         no partial root is returned and unaffected reads stay usable.
     *         When the retained path's executables are bound in this snapshot,
     *         the object is migrated lazily to the snapshot's current schema
     *         version before construction
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after
     *         the transaction closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    <T> T get(Oid oid, Class<T> type);

    /**
     * Creates a query bound to this transaction's Schema Catalog and Index Catalog.
     *
     * <p>The query targets only the exact registered Class ID of {@code type} and pins this
     * snapshot's schema generation: later commits cannot change its binding.</p>
     *
     * @param type the requested Java type
     * @param <T> the requested type
     * @return an immutable query builder
     * @throws IllegalArgumentException if {@code type} is null
     * @throws SchemaException with {@link ErrorCode#CLASS_NOT_REGISTERED} when the type has
     *         no Runtime Java Binding in this snapshot
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after
     *         the transaction closed
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    <T> Query<T> query(Class<T> type);

    /**
     * Returns the schema catalog captured for this snapshot.
     *
     * @return the immutable schema catalog
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    SchemaCatalog schemas();

    /**
     * Returns the index catalog captured for this snapshot.
     *
     * @return the immutable index catalog
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    IndexCatalog indexes();

    /**
     * Closes this read transaction and releases its snapshot.
     *
     * @throws LifecycleException with {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION}
     *         when called from a thread other than the one that started this
     *         transaction
     */
    @Override
    void close();
}
