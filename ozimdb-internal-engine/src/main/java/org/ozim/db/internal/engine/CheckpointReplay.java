package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.ozim.db.api.Oid;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.codec.CheckpointSchemaEntry;
import org.ozim.db.internal.schema.codec.DecodedObject;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;
import org.ozim.db.internal.storage.log.HighWaterMarks;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.CheckpointBlock;

/** Reconstructs the durable state frozen in one authoritative checkpoint. */
final class CheckpointReplay {

    private CheckpointReplay() {
    }

    static Result replay(Checkpoint checkpoint) {
        Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors = new TreeMap<>();
        Map<ClassId, DurableCatalogBinding> bindings = new TreeMap<>();
        Map<ClassId, List<DurableMigrationPath>> migrationPaths = new TreeMap<>();
        Map<IndexId, IndexDescriptor> indexes = new TreeMap<>();
        IndexId previousIndexId = null;
        Map<Oid, IRObject> objects = new TreeMap<>();
        int expectedType = CheckpointBlock.TYPE_SCHEMA;
        int previousType = 0;
        boolean sawSchema = false;
        boolean sawIndex = false;
        boolean sawObject = false;
        Oid previousOid = null;
        ClassId previousDescriptorClass = null;
        int previousDescriptorVersion = 0;
        ClassId previousBindingClass = null;
        boolean bindingsStarted = false;
        boolean pathsStarted = false;
        ClassId previousPathClass = null;
        int previousPathFrom = 0;
        int previousPathTo = 0;

        for (CheckpointBlock.Frame frame : checkpoint.blocks()) {
            int type = frame.type();
            if (type < previousType || type != expectedType && type != expectedType + 1) {
                throw new LogReplay.ReplayCorruption("Checkpoint block types are contiguous and ordered schema/index/object");
            }
            if (type > previousType) {
                expectedType = type;
                previousType = type;
            }
            byte[] payload = frame.payload();
            if (payload.length == 0) {
                if (type == CheckpointBlock.TYPE_SCHEMA) {
                    sawSchema = true;
                } else if (type == CheckpointBlock.TYPE_INDEX_DEFINITION) {
                    sawIndex = true;
                } else {
                    sawObject = true;
                }
                expectedType = Math.min(CheckpointBlock.TYPE_OBJECT, type + (type == CheckpointBlock.TYPE_OBJECT ? 0 : 1));
                continue;
            }
            try {
                if (type == CheckpointBlock.TYPE_SCHEMA) {
                    sawSchema = true;
                    for (CheckpointSchemaEntry entry : SchemaValueCodec.decodeCheckpointSchemaPayload(payload)) {
                        if (entry.isPath()) {
                            pathsStarted = true;
                            ClassId pathClass = entry.migrationClassId();
                            DurableMigrationPath path = entry.migrationPath();
                            if (previousPathClass != null) {
                                int comparison = pathClass.compareTo(previousPathClass);
                                if (comparison == 0) {
                                    comparison = Integer.compare(path.fromVersion(), previousPathFrom);
                                }
                                if (comparison == 0) {
                                    comparison = Integer.compare(path.toVersion(), previousPathTo);
                                }
                                if (comparison <= 0) {
                                    throw new LogReplay.ReplayCorruption(
                                            "Checkpoint migration paths are unique and canonically ordered");
                                }
                            }
                            migrationPaths.computeIfAbsent(pathClass, key -> new ArrayList<>()).add(path);
                            previousPathClass = pathClass;
                            previousPathFrom = path.fromVersion();
                            previousPathTo = path.toVersion();
                        } else if (entry.isDescriptor()) {
                            if (bindingsStarted || pathsStarted) {
                                throw new LogReplay.ReplayCorruption(
                                        "Checkpoint descriptors precede every current binding and path");
                            }
                            SchemaDescriptor descriptor = entry.descriptor();
                            if (previousDescriptorClass != null
                                    && compare(descriptor.classId(), descriptor.schemaVersion(),
                                            previousDescriptorClass, previousDescriptorVersion) <= 0) {
                                throw new LogReplay.ReplayCorruption("Checkpoint descriptors are unique and canonically ordered");
                            }
                            descriptors.computeIfAbsent(descriptor.classId(), key -> new TreeMap<>())
                                    .put(descriptor.schemaVersion(), descriptor);
                            previousDescriptorClass = descriptor.classId();
                            previousDescriptorVersion = descriptor.schemaVersion();
                        } else if (entry.isBinding()) {
                            if (pathsStarted) {
                                throw new LogReplay.ReplayCorruption(
                                        "Checkpoint bindings precede every migration path");
                            }
                            bindingsStarted = true;
                            ClassId classId = entry.bindingClassId();
                            if (previousBindingClass != null && classId.compareTo(previousBindingClass) <= 0) {
                                throw new LogReplay.ReplayCorruption("Checkpoint bindings are unique and canonically ordered");
                            }
                            bindings.put(classId, new DurableCatalogBinding(
                                    classId, entry.bindingTargetVersion(), entry.bindingJavaBinaryName()));
                            previousBindingClass = classId;
                        }
                    }
                } else if (type == CheckpointBlock.TYPE_INDEX_DEFINITION) {
                    sawIndex = true;
                    for (IndexDescriptor descriptor : SchemaValueCodec.decodeCheckpointIndexPayload(payload)) {
                        if (previousIndexId != null && descriptor.indexId().compareTo(previousIndexId) <= 0) {
                            throw new LogReplay.ReplayCorruption(
                                    "Checkpoint index definitions are unique and ordered by Index ID");
                        }
                        if (!descriptors.containsKey(descriptor.classId())) {
                            throw new LogReplay.ReplayCorruption(
                                    "A checkpoint index definition names a Class ID that is not retained: "
                                            + descriptor.classId());
                        }
                        indexes.put(descriptor.indexId(), descriptor);
                        previousIndexId = descriptor.indexId();
                    }
                } else {
                    sawObject = true;
                    for (DecodedObject decoded : SchemaValueCodec.decodeCheckpointObjectPayload(payload, descriptors)) {
                        if (previousOid != null && decoded.oid().compareTo(previousOid) <= 0) {
                            throw new LogReplay.ReplayCorruption("Checkpoint objects are unique and ordered by OID");
                        }
                        objects.put(decoded.oid(), decoded.object());
                        previousOid = decoded.oid();
                    }
                }
            } catch (SchemaValueCodecException exception) {
                throw new LogReplay.ReplayCorruption("A checkpoint block payload is malformed: " + exception.getMessage(),
                        exception);
            }
        }
        if (!sawSchema || !sawIndex || !sawObject) {
            throw new LogReplay.ReplayCorruption("A checkpoint carries schema, index-definition, and object blocks");
        }
        validate(checkpoint, descriptors, bindings, migrationPaths, indexes, objects);
        return new Result(
                descriptors,
                bindings,
                migrationPaths,
                indexes,
                objects,
                checkpoint.header().transactionId(),
                new HighWaterMarks(
                        checkpoint.header().transactionHighWater(),
                        checkpoint.header().transactionId(),
                        checkpoint.header().oidHighWater(),
                        checkpoint.header().indexHighWater()));
    }

    private static void validate(
            Checkpoint checkpoint,
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<ClassId, DurableCatalogBinding> bindings,
            Map<ClassId, List<DurableMigrationPath>> migrationPaths,
            Map<IndexId, IndexDescriptor> indexes,
            Map<Oid, IRObject> objects) {
        long descriptorCount = descriptors.values().stream().mapToLong(Map::size).sum();
        if (descriptorCount != checkpoint.header().schemaCount()
                || objects.size() != checkpoint.header().objectCount()
                || indexes.size() != checkpoint.header().indexCount()) {
            throw new LogReplay.ReplayCorruption("Checkpoint header counts do not match their decoded entries");
        }
        if (!descriptors.keySet().equals(bindings.keySet())) {
            throw new LogReplay.ReplayCorruption("Every retained Class ID has exactly one current binding");
        }
        for (DurableCatalogBinding binding : bindings.values()) {
            SchemaDescriptor target = descriptors.get(binding.classId()).get(binding.targetVersion());
            if (target == null) {
                throw new LogReplay.ReplayCorruption("A checkpoint binding must name its retained target descriptor");
            }
        }
        for (ClassId pathClass : migrationPaths.keySet()) {
            if (!descriptors.containsKey(pathClass)) {
                throw new LogReplay.ReplayCorruption(
                        "A checkpoint migration path names a Class ID with no retained descriptor");
            }
        }
        CatalogValidator.validate(descriptors, bindings);
        for (List<DurableMigrationPath> paths : migrationPaths.values()) {
            try {
                SchemaValueCodec.requireValidMigrationPaths(paths);
            } catch (SchemaValueCodecException exception) {
                throw new LogReplay.ReplayCorruption(
                        "Checkpoint migration paths are invalid: " + exception.getMessage(), exception);
            }
        }
        long greatestOid = objects.isEmpty() ? 0 : Collections.max(objects.keySet()).value();
        if (greatestOid > checkpoint.header().oidHighWater()) {
            throw new LogReplay.ReplayCorruption("The OID high-water is below the greatest live OID");
        }
        long greatestIndex = indexes.isEmpty() ? 0 : Collections.max(indexes.keySet()).value();
        if (greatestIndex > checkpoint.header().indexHighWater()) {
            throw new LogReplay.ReplayCorruption("The index high-water is below the greatest live Index ID");
        }
    }

    private static int compare(ClassId left, int leftVersion, ClassId right, int rightVersion) {
        int classes = left.compareTo(right);
        return classes != 0 ? classes : Integer.compare(leftVersion, rightVersion);
    }

    /** The frozen durable state and allocator anchors. */
    record Result(
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<ClassId, DurableCatalogBinding> catalogBindings,
            Map<ClassId, List<DurableMigrationPath>> migrationPaths,
            Map<IndexId, IndexDescriptor> indexes,
            Map<Oid, IRObject> objects,
            long lastCommittedTransactionId,
            HighWaterMarks highWaterMarks) {

        Result {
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
}
