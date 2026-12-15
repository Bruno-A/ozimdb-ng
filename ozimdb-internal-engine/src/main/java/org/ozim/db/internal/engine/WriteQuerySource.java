package org.ozim.db.internal.engine;

import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.index.Tokenizer;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.HydrationContext;

/**
 * The write transaction's query view: rows serve the live private overlay at execution time,
 * while schema binding stays pinned to the generation captured when the query was created.
 */
final class WriteQuerySource implements QuerySource {

    private final EngineWriteTransaction transaction;

    WriteQuerySource(EngineWriteTransaction transaction) {
        this.transaction = transaction;
    }

    @Override
    public void requireOpen(String operation) {
        transaction.requireActive(operation);
    }

    @Override
    public ClassId classIdOf(Class<?> type) {
        return transaction.resolveClassId(type);
    }

    @Override
    public ClassBinding bindingOf(ClassId classId) {
        return transaction.binding(classId);
    }

    @Override
    public SchemaDescriptor currentDescriptor(ClassId classId) {
        return transaction.descriptor(classId, transaction.currentVersion(classId));
    }

    @Override
    public TransactionId snapshotTransactionId() {
        return transaction.querySnapshotId();
    }

    @Override
    public Map<TokenizerId, Tokenizer> tokenizers() {
        return transaction.database().tokenizers();
    }

    @Override
    public Map<Oid, IRObject> objectsOf(ClassId classId) {
        Map<Oid, IRObject> visible = new TreeMap<>();
        for (Map.Entry<Oid, IRObject> entry : transaction.liveQueryObjects().entrySet()) {
            if (entry.getValue().classId().equals(classId)) {
                visible.put(entry.getKey(), entry.getValue());
            }
        }
        return visible;
    }

    @Override
    public java.util.Set<org.ozim.db.api.index.IndexId> pendingIndexesOf(ClassId classId) {
        return IndexEvolution.pendingForClass(
                IndexEvolution.pendingForWriteTransaction(transaction), indexesOf(classId));
    }

    @Override
    public java.util.List<org.ozim.db.api.index.IndexDescriptor> indexesOf(ClassId classId) {
        java.util.List<org.ozim.db.api.index.IndexDescriptor> visible = new java.util.ArrayList<>();
        for (org.ozim.db.api.index.IndexDescriptor descriptor : transaction.visibleIndexes()) {
            if (descriptor.classId().equals(classId)) {
                visible.add(descriptor);
            }
        }
        return java.util.List.copyOf(visible);
    }

    @Override
    public Object hydrate(Oid oid, Class<?> type) {
        return transaction.get(oid, type);
    }

    @Override
    public HydrationContext hydrationContext() {
        return TransactionHydration.context(transaction);
    }

    @Override
    public Oid attachedOidOf(Object instance) {
        Oid attached = transaction.identityOidOf(instance);
        if (attached != null) {
            return attached;
        }
        AttachmentRegistry.Attachment attachment = transaction.database().attachments().get(instance);
        if (attachment != null && attachment.session() == transaction.session()) {
            return attachment.oid();
        }
        return null;
    }

    @Override
    public Path directory() {
        return transaction.database().directory();
    }

    @Override
    public UUID databaseUuid() {
        return transaction.database().databaseUuid();
    }
}
