package org.ozim.db.internal.engine;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import org.ozim.db.api.Oid;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.SchemaRuntime;

/**
 * The capture staging of one graph capture inside a write transaction.
 *
 * <p>Captured objects gather in a private staging area and merge into the
 * transaction overlay only when the whole graph captured successfully, so a
 * failed persist or update never leaves a partial graph staged. Instances
 * already attached to the transaction (persisted or loaded earlier in it)
 * resolve to their existing OIDs; an instance owned by an earlier
 * transaction or another session fails with {@code AMBIGUOUS_ATTACHMENT}
 * instead of being silently adopted under a new OID.</p>
 */
final class WriteCaptureContext implements SchemaRuntime.CaptureContext {

    private final EngineWriteTransaction transaction;
    private final String operation;
    private final Map<Oid, IRObject> captured = new LinkedHashMap<>();
    private final IdentityHashMap<Object, Oid> capturedIdentity = new IdentityHashMap<>();

    WriteCaptureContext(EngineWriteTransaction transaction, String operation) {
        this.transaction = transaction;
        this.operation = operation;
    }

    @Override
    public ClassId classIdOf(Class<?> type) {
        return transaction.resolveClassId(type);
    }

    @Override
    public SchemaDescriptor descriptorOf(ClassId classId) {
        int version = transaction.currentVersion(classId);
        return version == 0 ? null : transaction.descriptor(classId, version);
    }

    @Override
    public ClassBinding bindingOf(ClassId classId) {
        return transaction.binding(classId);
    }

    @Override
    public Oid allocateOid() {
        return transaction.allocateOid();
    }

    @Override
    public Oid capturedOidOf(Object instance) {
        Oid local = capturedIdentity.get(instance);
        if (local != null) {
            return local;
        }
        Oid attached = transaction.attachedOid(instance);
        if (attached != null) {
            return attached;
        }
        WriteAttachmentGuard.requireNotOwnedElsewhere(
                transaction.database(), transaction.session(), transaction.id(), instance, operation);
        return null;
    }

    @Override
    public void registerCaptured(Object instance, Oid oid, IRObject object) {
        captured.put(oid, object);
        capturedIdentity.put(instance, oid);
    }

    @Override
    public SchemaDescriptor descriptorOf(ClassId classId, int version) {
        return transaction.descriptor(classId, version);
    }

    @Override
    public IRObject objectOf(Oid oid) {
        IRObject staged = captured.get(oid);
        return staged != null ? staged : transaction.visibleObjectForCapture(oid);
    }

    /** Merges the successfully captured graph into the transaction overlay. */
    void merge() {
        capturedIdentity.forEach((instance, oid) ->
                transaction.stageCaptured(instance, oid, captured.get(oid)));
    }
}
