package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.ozim.db.api.Oid;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.codec.DecodedDelete;
import org.ozim.db.internal.schema.codec.DecodedObject;
import org.ozim.db.internal.schema.codec.DecodedObjectIdentity;
import org.ozim.db.internal.schema.codec.DecodedSchemaDefine;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;
import org.ozim.db.internal.storage.log.LogRecord;
import org.ozim.db.internal.storage.log.LogScan;
import org.ozim.db.internal.storage.log.RecordType;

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
    private final Map<ClassId, DurableCatalogBinding> catalogBindings = new TreeMap<>();
    private final Map<ClassId, List<DurableMigrationPath>> migrationPaths = new TreeMap<>();
    private final Map<IndexId, IndexDescriptor> indexes = new TreeMap<>();
    private final Map<Oid, IRObject> objects = new TreeMap<>();
    private final List<LogRecord> pending = new ArrayList<>();
    private long lastCommittedTransactionId;
    private long checkpointTransactionId;
    private long throughTransactionId = Long.MAX_VALUE;

    private LogReplay(CheckpointReplay.Result checkpoint) {
        // Deep-copy the per-class version maps: the checkpoint result's inner
        // maps are unmodifiable, and a later SCHEMA_DEFINE may add a version
        // to a class the checkpoint already carries.
        checkpoint.descriptors().forEach((classId, versions) ->
                descriptors.put(classId, new TreeMap<>(versions)));
        catalogBindings.putAll(checkpoint.catalogBindings());
        checkpoint.migrationPaths().forEach((classId, paths) ->
                migrationPaths.put(classId, new ArrayList<>(paths)));
        indexes.putAll(checkpoint.indexes());
        objects.putAll(checkpoint.objects());
        lastCommittedTransactionId = checkpoint.lastCommittedTransactionId();
        checkpointTransactionId = checkpoint.lastCommittedTransactionId();
    }

    static ReplayResult replay(LogScan scan, CheckpointReplay.Result checkpoint) {
        return replayThrough(scan, checkpoint, Long.MAX_VALUE);
    }

    /**
     * Replays committed transactions of the scan with identity at or before
     * {@code throughTransactionId} onto the checkpoint base; transactions
     * after the bound, aborted transactions, and an unterminated tail
     * contribute nothing.
     */
    static ReplayResult replayThrough(LogScan scan, CheckpointReplay.Result checkpoint, long throughTransactionId) {
        LogReplay replay = new LogReplay(checkpoint);
        replay.throughTransactionId = throughTransactionId;
        for (LogRecord record : scan.records()) {
            replay.accept(record);
        }
        return new ReplayResult(
                replay.descriptors,
                replay.catalogBindings,
                replay.migrationPaths,
                replay.indexes,
                replay.objects,
                replay.lastCommittedTransactionId);
    }

    private void accept(LogRecord record) {
        switch (record.type()) {
            case TRANSACTION_BEGIN -> pending.clear();
            case SCHEMA_DEFINE, OBJECT_PUT, OBJECT_DELETE, INDEX_DEFINE, INDEX_DROP -> pending.add(record);
            case COMMIT -> {
                if (record.transactionId() > checkpointTransactionId
                        && record.transactionId() <= throughTransactionId) {
                    boolean schemaChanged = pending.stream()
                            .anyMatch(mutation -> mutation.type() == RecordType.SCHEMA_DEFINE);
                    for (LogRecord mutation : pending) {
                        apply(mutation);
                    }
                    if (schemaChanged) {
                        validateCatalog();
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
            case INDEX_DEFINE -> applyIndexDefine(record.payload());
            case INDEX_DROP -> applyIndexDrop(record.payload());
            default -> throw new ReplayCorruption("A committed transaction carries a non-mutation record "
                    + record.type());
        }
    }

    private void applySchemaDefine(byte[] payload) {
        DecodedSchemaDefine decoded;
        try {
            decoded = SchemaValueCodec.decodeSchemaDefinePayload(payload);
        } catch (SchemaValueCodecException exception) {
            throw new ReplayCorruption("A committed SCHEMA_DEFINE payload is malformed: " + exception.getMessage(),
                    exception);
        }
        SchemaDescriptor descriptor = decoded.descriptor();
        if (descriptor != null) {
            Map<Integer, SchemaDescriptor> versions =
                    descriptors.computeIfAbsent(descriptor.classId(), key -> new TreeMap<>());
            SchemaDescriptor previous = versions.putIfAbsent(descriptor.schemaVersion(), descriptor);
            if (previous != null && !previous.equals(descriptor)) {
                throw new ReplayCorruption(
                        "The same Class ID and schema version carry two different descriptors: "
                                + descriptor.classId());
            }
        }
        if (decoded.binding() != null) {
            catalogBindings.put(decoded.binding().classId(), decoded.binding());
        }
        if (!decoded.migrationPaths().isEmpty()) {
            List<DurableMigrationPath> retained = migrationPaths.computeIfAbsent(
                    decoded.classId(), key -> new ArrayList<>());
            for (DurableMigrationPath path : decoded.migrationPaths()) {
                boolean duplicate = retained.stream().anyMatch(existing ->
                        existing.fromVersion() == path.fromVersion()
                                && existing.toVersion() == path.toVersion());
                if (duplicate) {
                    throw new ReplayCorruption(
                            "A committed SCHEMA_DEFINE republishes a retained migration path: "
                                    + decoded.classId() + " " + path.fromVersion() + "->" + path.toVersion());
                }
                retained.add(path);
            }
            retained.sort(Comparator.comparingInt(DurableMigrationPath::fromVersion)
                    .thenComparingInt(DurableMigrationPath::toVersion));
        }
    }

    private void applyIndexDefine(byte[] payload) {
        IndexDescriptor descriptor;
        try {
            descriptor = SchemaValueCodec.decodeIndexDefinePayload(payload);
        } catch (SchemaValueCodecException exception) {
            throw new ReplayCorruption("A committed INDEX_DEFINE payload is malformed: " + exception.getMessage(),
                    exception);
        }
        if (!descriptors.containsKey(descriptor.classId())) {
            throw new ReplayCorruption("A committed INDEX_DEFINE names a Class ID that is not retained: "
                    + descriptor.classId());
        }
        IndexDescriptor previous = indexes.putIfAbsent(descriptor.indexId(), descriptor);
        if (previous != null) {
            throw new ReplayCorruption(
                    "A committed INDEX_DEFINE republishes a live Index ID: " + descriptor.indexId());
        }
    }

    private void applyIndexDrop(byte[] payload) {
        IndexId indexId;
        try {
            indexId = SchemaValueCodec.decodeIndexDropPayload(payload);
        } catch (SchemaValueCodecException exception) {
            throw new ReplayCorruption("A committed INDEX_DROP payload is malformed: " + exception.getMessage(),
                    exception);
        }
        if (indexes.remove(indexId) == null) {
            throw new ReplayCorruption("A committed INDEX_DROP names an Index ID that is not live: " + indexId);
        }
    }

    private void validateCatalog() {
        CatalogValidator.validate(descriptors, catalogBindings);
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
     * @param catalogBindings the current durable catalog bindings by Class ID
     * @param migrationPaths the retained migration paths by Class ID
     * @param indexes the live index definitions by Index ID
     * @param objects the live objects by OID
     * @param lastCommittedTransactionId the last committed transaction identity, {@code 0} before any commit
     */
    record ReplayResult(
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<ClassId, DurableCatalogBinding> catalogBindings,
            Map<ClassId, List<DurableMigrationPath>> migrationPaths,
            Map<IndexId, IndexDescriptor> indexes,
            Map<Oid, IRObject> objects,
            long lastCommittedTransactionId) {

        ReplayResult {
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptorCopy = new TreeMap<>();
            for (Map.Entry<ClassId, Map<Integer, SchemaDescriptor>> entry : descriptors.entrySet()) {
                descriptorCopy.put(entry.getKey(), Collections.unmodifiableMap(new TreeMap<>(entry.getValue())));
            }
            descriptors = Collections.unmodifiableMap(descriptorCopy);
            catalogBindings = Collections.unmodifiableMap(new TreeMap<>(catalogBindings));
            Map<ClassId, List<DurableMigrationPath>> pathCopy = new TreeMap<>();
            for (Map.Entry<ClassId, List<DurableMigrationPath>> entry : migrationPaths.entrySet()) {
                pathCopy.put(entry.getKey(), List.copyOf(entry.getValue()));
            }
            migrationPaths = Collections.unmodifiableMap(pathCopy);
            indexes = Collections.unmodifiableMap(new TreeMap<>(indexes));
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
