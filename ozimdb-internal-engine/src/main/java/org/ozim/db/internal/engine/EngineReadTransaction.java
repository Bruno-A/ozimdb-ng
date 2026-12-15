package org.ozim.db.internal.engine;

import java.util.HashMap;
import java.util.Map;
import org.ozim.db.api.Oid;
import org.ozim.db.api.query.Query;
import org.ozim.db.api.ReadTransaction;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.index.IndexCatalog;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaCatalog;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.HydratedGraph;
import org.ozim.db.internal.schema.runtime.HydrationContext;
import org.ozim.db.internal.schema.runtime.SchemaRuntime;

/**
 * The read transaction of the Durable Core tracer.
 *
 * <p>It captures one immutable committed state when it starts and never observes
 * a later commit. Queries and indexes arrive with their own milestones; loading a
 * scalar object by OID is fully supported. Closing drops the pinned state
 * reference, so a long-lived process retains nothing through a closed read
 * transaction.</p>
 */
final class EngineReadTransaction implements ReadTransaction, QuerySource {

    private final EngineSession session;
    private final EngineDatabase database;
    private final ThreadConfinement confinement;
    private final TransactionId transactionId;
    private DatabaseState snapshot;
    private final Map<Oid, Object> loaded = new HashMap<>();
    private final Map<Oid, IRObject> loadedObjects = new HashMap<>();
    private boolean closed;

    EngineReadTransaction(EngineSession session, EngineDatabase database, DatabaseState snapshot) {
        this.session = session;
        this.database = database;
        this.confinement = new ThreadConfinement(database, "read transaction");
        this.transactionId = transactionId(snapshot);
        this.snapshot = snapshot;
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
        Object cached = loaded.get(oid);
        if (cached != null) {
            if (!type.isInstance(cached)) {
                throw EngineFailures.entityTypeMismatch("get", oid, type);
            }
            return type.cast(cached);
        }
        SchemaDescriptor descriptor = snapshot.descriptor(object.classId(), object.schemaVersion());
        ClassBinding binding = snapshot.binding(object.classId());
        if (descriptor == null || binding == null) {
            throw EngineFailures.classNotRegistered("get", type);
        }
        HydrationContext hydration = hydrationContext();
        HydratedGraph graph = SchemaRuntime.hydrateGraphWithInstances(oid, hydration);
        if (!type.isInstance(graph.root())) {
            throw EngineFailures.entityTypeMismatch("get", oid, type);
        }
        graph.instances().forEach((instanceOid, instance) -> {
            loaded.put(instanceOid, instance);
            database.attachments().register(session, instance, instanceOid);
        });
        loadedObjects.putAll(graph.objects());
        return type.cast(graph.root());
    }

    @Override
    public <T> Query<T> query(Class<T> type) {
        requireOpen("query");
        if (type == null) {
            throw new IllegalArgumentException("Requested Java type cannot be null");
        }
        ClassId classId = snapshot.classId(type);
        if (classId == null) {
            throw EngineFailures.classNotRegistered("query", type);
        }
        ClassBinding binding = snapshot.binding(classId);
        SchemaDescriptor descriptor = snapshot.descriptor(classId, snapshot.currentVersion(classId));
        if (binding == null || descriptor == null) {
            throw EngineFailures.classNotRegistered("query", type);
        }
        return new EngineQuery<>(this, type, classId, binding, descriptor);
    }

    @Override
    public void requireOpen(String operation) {
        confinement.require(operation, transactionId);
        if (closed) {
            throw EngineFailures.transactionClosed(
                    database.directory(), database.databaseUuid(), transactionId, "CLOSED");
        }
    }

    @Override
    public ClassId classIdOf(Class<?> type) {
        return snapshot == null ? null : snapshot.classId(type);
    }

    @Override
    public ClassBinding bindingOf(ClassId boundClassId) {
        return snapshot == null ? null : snapshot.binding(boundClassId);
    }

    @Override
    public SchemaDescriptor currentDescriptor(ClassId boundClassId) {
        return snapshot == null
                ? null
                : snapshot.descriptor(boundClassId, snapshot.currentVersion(boundClassId));
    }

    @Override
    public TransactionId snapshotTransactionId() {
        requireOpen("snapshotTransactionId");
        return transactionId;
    }

    @Override
    public java.util.Map<org.ozim.db.api.index.TokenizerId, org.ozim.db.api.index.Tokenizer> tokenizers() {
        return database.tokenizers();
    }

    @Override
    public java.util.Map<Oid, IRObject> objectsOf(ClassId boundClassId) {
        java.util.Map<Oid, IRObject> visible = new java.util.TreeMap<>();
        for (java.util.Map.Entry<Oid, IRObject> entry : snapshot.objects().entrySet()) {
            if (entry.getValue().classId().equals(boundClassId)) {
                visible.put(entry.getKey(), entry.getValue());
            }
        }
        return visible;
    }

    @Override
    public java.util.Set<org.ozim.db.api.index.IndexId> pendingIndexesOf(ClassId boundClassId) {
        if (snapshot == null) {
            return java.util.Set.of();
        }
        return IndexEvolution.pendingForClass(snapshot.pendingIndexes(),
                indexesOf(boundClassId));
    }

    @Override
    public java.util.List<org.ozim.db.api.index.IndexDescriptor> indexesOf(ClassId boundClassId) {
        java.util.List<org.ozim.db.api.index.IndexDescriptor> visible = new java.util.ArrayList<>();
        if (snapshot != null) {
            for (org.ozim.db.api.index.IndexDescriptor descriptor : snapshot.indexes().values()) {
                if (descriptor.classId().equals(boundClassId)) {
                    visible.add(descriptor);
                }
            }
        }
        return java.util.List.copyOf(visible);
    }

    @Override
    public Object hydrate(Oid oid, Class<?> type) {
        return get(oid, type);
    }

    @Override
    public HydrationContext hydrationContext() {
        return new HydrationContext() {
            @Override
            public IRObject objectOf(Oid candidate) {
                return snapshot.object(candidate);
            }

            @Override
            public SchemaDescriptor descriptorOf(ClassId candidateClassId, int version) {
                return snapshot.descriptor(candidateClassId, version);
            }

            @Override
            public ClassBinding bindingOf(ClassId candidateClassId) {
                return snapshot.binding(candidateClassId);
            }

            @Override
            public Object cachedInstance(Oid candidate) {
                return loaded.get(candidate);
            }

            @Override
            public IRObject cachedObjectOf(Oid candidate) {
                return loadedObjects.get(candidate);
            }

            @Override
            public int currentVersion(ClassId candidateClassId) {
                return snapshot.currentVersion(candidateClassId);
            }

            @Override
            public java.util.List<org.ozim.db.internal.schema.codec.DurableMigrationPath> migrationPathsOf(
                    ClassId candidateClassId) {
                return snapshot.migrationPaths().getOrDefault(candidateClassId, java.util.List.of());
            }

            @Override
            public Upcaster upcasterOf(ClassId candidateClassId, DurableMigrationStep step) {
                return snapshot.upcasterOf(candidateClassId, step);
            }
        };
    }

    @Override
    public Oid attachedOidOf(Object instance) {
        for (java.util.Map.Entry<Oid, Object> entry : loaded.entrySet()) {
            if (entry.getValue() == instance) {
                return entry.getKey();
            }
        }
        AttachmentRegistry.Attachment attachment = database.attachments().get(instance);
        if (attachment != null && attachment.session() == session) {
            return attachment.oid();
        }
        return null;
    }

    @Override
    public java.nio.file.Path directory() {
        return database.directory();
    }

    @Override
    public java.util.UUID databaseUuid() {
        return database.databaseUuid();
    }

    @Override
    public SchemaCatalog schemas() {
        requireOpen("schemas");
        return snapshot.catalog();
    }

    @Override
    public IndexCatalog indexes() {
        requireOpen("indexes");
        return snapshot.indexCatalog();
    }

    @Override
    public void close() {
        confinement.require("close", transactionId);
        if (closed) {
            return;
        }
        closed = true;
        snapshot = null;
        loaded.clear();
        loadedObjects.clear();
        session.transactionFinished(this);
    }

    private static TransactionId transactionId(DatabaseState snapshot) {
        long lastCommitted = snapshot.lastCommittedTransactionId();
        return lastCommitted == 0 ? TransactionId.genesis() : TransactionId.of(lastCommitted);
    }
}
