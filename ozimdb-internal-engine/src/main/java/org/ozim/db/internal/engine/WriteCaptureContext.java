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
 * already attached to the transaction (persisted or loaded earlier) resolve
 * to their existing OIDs.</p>
 */
final class WriteCaptureContext implements SchemaRuntime.CaptureContext {

    private final EngineWriteTransaction transaction;
    private final Map<Oid, IRObject> captured = new LinkedHashMap<>();
    private final IdentityHashMap<Object, Oid> capturedIdentity = new IdentityHashMap<>();

    WriteCaptureContext(EngineWriteTransaction transaction) {
        this.transaction = transaction;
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
        return local != null ? local : transaction.attachedOid(instance);
    }

    @Override
    public void registerCaptured(Object instance, Oid oid, IRObject object) {
        captured.put(oid, object);
        capturedIdentity.put(instance, oid);
    }

    /** Merges the successfully captured graph into the transaction overlay. */
    void merge() {
        capturedIdentity.forEach((instance, oid) ->
                transaction.stageCaptured(instance, oid, captured.get(oid)));
    }
}
