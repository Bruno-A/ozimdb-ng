package org.ozim.db.internal.engine;

import org.ozim.db.api.Oid;
import org.ozim.db.api.query.Query;
import org.ozim.db.api.ReadTransaction;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.index.IndexCatalog;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaCatalog;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.ScalarSchemaRuntime;

/**
 * The read transaction of the Durable Core tracer.
 *
 * <p>It captures one immutable committed state when it starts and never observes
 * a later commit. Queries and indexes arrive with their own milestones; loading a
 * scalar object by OID is fully supported.</p>
 */
final class EngineReadTransaction implements ReadTransaction {

    private final EngineSession session;
    private final EngineDatabase database;
    private final DatabaseState snapshot;
    private final Thread owner;
    private boolean closed;

    EngineReadTransaction(EngineSession session, EngineDatabase database, DatabaseState snapshot) {
        this.session = session;
        this.database = database;
        this.snapshot = snapshot;
        this.owner = Thread.currentThread();
    }

    @Override
    public TransactionId snapshotTransactionId() {
        requireOpen("snapshotTransactionId");
        long transactionId = snapshot.lastCommittedTransactionId();
        return transactionId == 0 ? TransactionId.genesis() : TransactionId.of(transactionId);
    }

    @Override
    public <T> T get(Oid oid, Class<T> type) {
        requireOpen("get");
        if (type == null) {
            throw new IllegalArgumentException("Requested Java type cannot be null");
        }
        ClassId requestedClassId = snapshot.classId(type);
        if (requestedClassId == null) {
            throw EngineFailures.classNotRegistered("get", type);
        }
        IRObject object = snapshot.object(oid);
        if (object == null) {
            throw EngineFailures.entityNotFound("get", oid, type);
        }
        if (!object.classId().equals(requestedClassId)) {
            throw EngineFailures.entityTypeMismatch("get", oid, type);
        }
        SchemaDescriptor descriptor = snapshot.descriptor(object.classId(), object.schemaVersion());
        ClassBinding binding = snapshot.binding(object.classId());
        if (descriptor == null || binding == null) {
            throw EngineFailures.classNotRegistered("get", type);
        }
        Object hydrated = ScalarSchemaRuntime.hydrate(object, descriptor, binding);
        if (!type.isInstance(hydrated)) {
            throw EngineFailures.entityTypeMismatch("get", oid, type);
        }
        return type.cast(hydrated);
    }

    @Override
    public <T> Query<T> query(Class<T> type) {
        requireOpen("query");
        throw new UnsupportedOperationException(
                "Query support arrives with the Query/Index milestone; the Durable Core tracer loads by OID only");
    }

    @Override
    public SchemaCatalog schemas() {
        requireOpen("schemas");
        return snapshot.catalog();
    }

    @Override
    public IndexCatalog indexes() {
        requireOpen("indexes");
        return DatabaseState.emptyIndexCatalog();
    }

    @Override
    public void close() {
        ThreadConfinement.require(owner, database, null, "read transaction", "close");
        if (closed) {
            return;
        }
        closed = true;
        session.transactionFinished(this);
    }

    private void requireOpen(String operation) {
        ThreadConfinement.require(owner, database, null, "read transaction", operation);
        if (closed) {
            throw EngineFailures.transactionClosed(
                    database.directory(), database.databaseUuid(), null, "CLOSED");
        }
    }
}
