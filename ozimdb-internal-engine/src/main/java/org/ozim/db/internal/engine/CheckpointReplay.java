package org.ozim.db.internal.engine;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import org.ozim.db.api.Oid;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.codec.CheckpointSchemaEntry;
import org.ozim.db.internal.schema.codec.DecodedObject;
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
        Map<ClassId, Binding> bindings = new TreeMap<>();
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
                        if (entry.isDescriptor()) {
                            if (bindingsStarted) {
                                throw new LogReplay.ReplayCorruption("Checkpoint descriptors precede every current binding");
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
                        } else {
                            bindingsStarted = true;
                            ClassId classId = entry.bindingClassId();
                            if (previousBindingClass != null && classId.compareTo(previousBindingClass) <= 0) {
                                throw new LogReplay.ReplayCorruption("Checkpoint bindings are unique and canonically ordered");
                            }
                            bindings.put(classId, new Binding(
                                    entry.bindingTargetVersion(), entry.bindingJavaBinaryName()));
                            previousBindingClass = classId;
                        }
                    }
                } else if (type == CheckpointBlock.TYPE_INDEX_DEFINITION) {
                    sawIndex = true;
                    throw new LogReplay.ReplayCorruption("Checkpoint index definitions are outside the scalar tracer");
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
        validate(checkpoint, descriptors, bindings, objects);
        return new Result(
                descriptors,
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
            Map<ClassId, Binding> bindings,
            Map<Oid, IRObject> objects) {
        long descriptorCount = descriptors.values().stream().mapToLong(Map::size).sum();
        if (descriptorCount != checkpoint.header().schemaCount()
                || objects.size() != checkpoint.header().objectCount()
                || checkpoint.header().indexCount() != 0) {
            throw new LogReplay.ReplayCorruption("Checkpoint header counts do not match their decoded entries");
        }
        if (!descriptors.keySet().equals(bindings.keySet())) {
            throw new LogReplay.ReplayCorruption("Every retained Class ID has exactly one current binding");
        }
        for (Map.Entry<ClassId, Binding> entry : bindings.entrySet()) {
            SchemaDescriptor target = descriptors.get(entry.getKey()).get(entry.getValue().targetVersion());
            if (target == null || !java.util.Objects.equals(
                    target.javaBinaryName(), entry.getValue().javaBinaryName())) {
                throw new LogReplay.ReplayCorruption("A checkpoint binding must name its retained target descriptor");
            }
        }
        long greatestOid = objects.isEmpty() ? 0 : Collections.max(objects.keySet()).value();
        if (greatestOid > checkpoint.header().oidHighWater()) {
            throw new LogReplay.ReplayCorruption("The OID high-water is below the greatest live OID");
        }
    }

    private static int compare(ClassId left, int leftVersion, ClassId right, int rightVersion) {
        int classes = left.compareTo(right);
        return classes != 0 ? classes : Integer.compare(leftVersion, rightVersion);
    }

    private record Binding(int targetVersion, String javaBinaryName) {
    }

    /** The frozen durable state and allocator anchors. */
    record Result(
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<Oid, IRObject> objects,
            long lastCommittedTransactionId,
            HighWaterMarks highWaterMarks) {

        Result {
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptorCopy = new TreeMap<>();
            for (Map.Entry<ClassId, Map<Integer, SchemaDescriptor>> entry : descriptors.entrySet()) {
                descriptorCopy.put(entry.getKey(), Collections.unmodifiableMap(new TreeMap<>(entry.getValue())));
            }
            descriptors = Collections.unmodifiableMap(descriptorCopy);
            objects = Collections.unmodifiableMap(new TreeMap<>(objects));
        }
    }
}
