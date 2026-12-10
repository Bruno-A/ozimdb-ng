package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.ozim.db.api.Oid;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.codec.DecodedDelete;
import org.ozim.db.internal.schema.codec.DecodedObject;
import org.ozim.db.internal.schema.codec.DecodedObjectIdentity;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;
import org.ozim.db.internal.storage.log.LogRecord;
import org.ozim.db.internal.storage.log.LogScan;

/**
 * Replays the committed transactions of the version-1 mutation log.
 *
 * <p>Only a committed transaction becomes visible. A reservation that reaches
 * {@code ABORT}, or that never terminates, contributes no state. The genesis
 * checkpoint is empty in the Durable Core tracer, so the replay is the complete
 * source of durable descriptors and objects.</p>
 */
final class LogReplay {

    private final Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors = new TreeMap<>();
    private final Map<Oid, IRObject> objects = new TreeMap<>();
    private final List<LogRecord> pending = new ArrayList<>();
    private long lastCommittedTransactionId;
    private long checkpointTransactionId;

    private LogReplay(CheckpointReplay.Result checkpoint) {
        descriptors.putAll(checkpoint.descriptors());
        objects.putAll(checkpoint.objects());
        lastCommittedTransactionId = checkpoint.lastCommittedTransactionId();
        checkpointTransactionId = checkpoint.lastCommittedTransactionId();
    }

    static ReplayResult replay(LogScan scan, CheckpointReplay.Result checkpoint) {
        LogReplay replay = new LogReplay(checkpoint);
        for (LogRecord record : scan.records()) {
            replay.accept(record);
        }
        return new ReplayResult(replay.descriptors, replay.objects, replay.lastCommittedTransactionId);
    }

    private void accept(LogRecord record) {
        switch (record.type()) {
            case TRANSACTION_BEGIN -> pending.clear();
            case SCHEMA_DEFINE, OBJECT_PUT, OBJECT_DELETE, INDEX_DEFINE, INDEX_DROP -> pending.add(record);
            case COMMIT -> {
                if (record.transactionId() > checkpointTransactionId) {
                    for (LogRecord mutation : pending) {
                        apply(mutation);
                    }
                    lastCommittedTransactionId = record.transactionId();
                }
                pending.clear();
            }
            case ABORT -> pending.clear();
        }
    }

    /**
     * Applies one mutation of a committed transaction.
     *
     * @param record the mutation record
     */
    private void apply(LogRecord record) {
        switch (record.type()) {
            case SCHEMA_DEFINE -> applySchemaDefine(record.payload());
            case OBJECT_PUT -> applyObjectPut(record.payload());
            case OBJECT_DELETE -> applyObjectDelete(record.payload());
            case INDEX_DEFINE, INDEX_DROP -> throw new ReplayCorruption(
                    "A committed index record is outside the scalar tracer; "
                            + "reopen cannot reconstruct the Index Catalog");
            default -> throw new ReplayCorruption("A committed transaction carries a non-mutation record "
                    + record.type());
        }
    }

    private void applySchemaDefine(byte[] payload) {
        SchemaDescriptor descriptor;
        try {
            descriptor = SchemaValueCodec.decodeSchemaDefinePayload(payload);
        } catch (SchemaValueCodecException exception) {
            throw new ReplayCorruption("A committed SCHEMA_DEFINE payload is malformed: " + exception.getMessage(),
                    exception);
        }
        Map<Integer, SchemaDescriptor> versions =
                descriptors.computeIfAbsent(descriptor.classId(), key -> new TreeMap<>());
        SchemaDescriptor previous = versions.putIfAbsent(descriptor.schemaVersion(), descriptor);
        if (previous != null && !previous.equals(descriptor)) {
            throw new ReplayCorruption(
                    "The same Class ID and schema version carry two different descriptors: " + descriptor.classId());
        }
    }

    private void applyObjectPut(byte[] payload) {
        DecodedObjectIdentity identity;
        try {
            identity = SchemaValueCodec.decodeObjectPutIdentity(payload);
        } catch (SchemaValueCodecException exception) {
            throw new ReplayCorruption("A committed OBJECT_PUT identity is malformed: " + exception.getMessage(),
                    exception);
        }
        Map<Integer, SchemaDescriptor> versions = descriptors.get(identity.classId());
        SchemaDescriptor descriptor = versions == null ? null : versions.get(identity.schemaVersion());
        if (descriptor == null) {
            throw new ReplayCorruption("A committed OBJECT_PUT names a descriptor that is not retained: "
                    + identity.classId() + "/" + identity.schemaVersion());
        }
        DecodedObject decoded;
        try {
            decoded = SchemaValueCodec.decodeObjectPutPayload(payload, descriptor);
        } catch (SchemaValueCodecException exception) {
            throw new ReplayCorruption("A committed OBJECT_PUT payload is malformed: " + exception.getMessage(),
                    exception);
        }
        objects.put(decoded.oid(), decoded.object());
    }

    private void applyObjectDelete(byte[] payload) {
        DecodedDelete decoded;
        try {
            decoded = SchemaValueCodec.decodeObjectDeletePayload(payload);
        } catch (SchemaValueCodecException exception) {
            throw new ReplayCorruption("A committed OBJECT_DELETE payload is malformed: " + exception.getMessage(),
                    exception);
        }
        IRObject removed = objects.remove(decoded.oid());
        if (removed == null) {
            throw new ReplayCorruption("A committed OBJECT_DELETE names an object that is not live: " + decoded.oid());
        }
        if (!removed.classId().equals(decoded.classId())) {
            throw new ReplayCorruption("A committed OBJECT_DELETE names a different Class ID than the object: "
                    + decoded.oid());
        }
    }

    /**
     * The reconstructed durable state.
     *
     * @param descriptors the retained descriptors by Class ID and version
     * @param objects the live objects by OID
     * @param lastCommittedTransactionId the last committed transaction identity, {@code 0} before any commit
     */
    record ReplayResult(
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<Oid, IRObject> objects,
            long lastCommittedTransactionId) {

        ReplayResult {
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptorCopy = new TreeMap<>();
            for (Map.Entry<ClassId, Map<Integer, SchemaDescriptor>> entry : descriptors.entrySet()) {
                descriptorCopy.put(entry.getKey(), Collections.unmodifiableMap(new TreeMap<>(entry.getValue())));
            }
            descriptors = Collections.unmodifiableMap(descriptorCopy);
            objects = Collections.unmodifiableMap(new TreeMap<>(objects));
        }
    }

    /** A committed transaction that cannot be reconstructed. */
    static final class ReplayCorruption extends RuntimeException {

        private static final long serialVersionUID = 1L;

        ReplayCorruption(String message) {
            super(message);
        }

        ReplayCorruption(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
