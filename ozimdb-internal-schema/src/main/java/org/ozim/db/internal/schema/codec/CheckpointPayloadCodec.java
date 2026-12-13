package org.ozim.db.internal.schema.codec;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.ozim.db.api.Oid;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;

/** The scalar checkpoint catalog-entry and object-block grammar. */
final class CheckpointPayloadCodec {

    private static final int DESCRIPTOR_ENTRY = 1;
    private static final int BINDING_ENTRY = 2;
    private static final int PATH_ENTRY = 3;

    private CheckpointPayloadCodec() {
    }

    static byte[] encodeDescriptor(SchemaDescriptor descriptor) {
        Objects.requireNonNull(descriptor, "SchemaDescriptor cannot be null");
        PayloadWriter writer = new PayloadWriter(128)
                .u8(DESCRIPTOR_ENTRY)
                .u64(descriptor.classId().value())
                .u32(descriptor.schemaVersion());
        PayloadCodec.writeDescriptorBody(writer, descriptor);
        return writer.toByteArray();
    }

    static byte[] encodeBinding(DurableCatalogBinding binding) {
        Objects.requireNonNull(binding, "The durable catalog binding cannot be null");
        PayloadWriter writer = new PayloadWriter(64)
                .u8(BINDING_ENTRY)
                .u64(binding.classId().value())
                .u32(binding.targetVersion());
        PayloadCodec.writeBindingBody(writer, binding);
        return writer.toByteArray();
    }

    static byte[] encodePath(ClassId classId, DurableMigrationPath path) {
        Objects.requireNonNull(classId, "Path Class ID cannot be null");
        Objects.requireNonNull(path, "Migration path cannot be null");
        PayloadWriter writer = new PayloadWriter(64)
                .u8(PATH_ENTRY)
                .u64(classId.value());
        PayloadCodec.writeMigrationPathBody(writer, path);
        return writer.toByteArray();
    }

    static byte[] encodeObject(Oid oid, IRObject object, SchemaDescriptor descriptor) {
        Objects.requireNonNull(oid, "OID cannot be null");
        Objects.requireNonNull(object, "IRObject cannot be null");
        Objects.requireNonNull(descriptor, "SchemaDescriptor cannot be null");
        return new PayloadWriter(128)
                .u64(oid.value())
                .u64(object.classId().value())
                .u32(object.schemaVersion())
                .u32(object.fields().size())
                .raw(PayloadCodec.encodeObjectPutBody(object, descriptor))
                .toByteArray();
    }

    static List<CheckpointSchemaEntry> decodeSchemaPayload(byte[] payload) {
        PayloadReader reader = new PayloadReader(payload);
        PayloadCodec.requirePayloadPrefix(reader);
        long count = reader.u32();
        if (count == 0) {
            throw CodecFailures.failure(
                    SchemaValueCodecFailure.NONCANONICAL_ORDER,
                    "A zero-entry checkpoint schema type uses the 12-byte empty block",
                    4L,
                    "an empty block payload",
                    "PV1 with entryCount zero",
                    null);
        }
        if (count > reader.remaining()) {
            throw CodecFailures.lengthOutOfRange("The schema entry count exceeds the enclosing block", 4L);
        }
        List<CheckpointSchemaEntry> entries = new ArrayList<>((int) count);
        for (long index = 0; index < count; index++) {
            int kind = reader.u8();
            if (kind == DESCRIPTOR_ENTRY) {
                ClassId classId = ClassId.of(PayloadCodec.readPositiveIdentity(reader, "Class ID"));
                int version = PayloadCodec.readPositiveVersion(reader, "schema version");
                entries.add(CheckpointSchemaEntry.descriptor(
                        PayloadCodec.readDescriptorBody(reader, classId, version)));
            } else if (kind == BINDING_ENTRY) {
                ClassId classId = ClassId.of(PayloadCodec.readPositiveIdentity(reader, "Class ID"));
                int version = PayloadCodec.readPositiveVersion(reader, "binding target version");
                String binaryName = null;
                if (PayloadCodec.readPresence(reader, "Java binary name") == 1) {
                    binaryName = ScalarLeafCodec.readText(reader);
                }
                entries.add(CheckpointSchemaEntry.binding(classId, version, binaryName));
            } else if (kind == PATH_ENTRY) {
                ClassId classId = ClassId.of(PayloadCodec.readPositiveIdentity(reader, "Class ID"));
                entries.add(CheckpointSchemaEntry.path(
                        classId, PayloadCodec.readMigrationPathBody(reader)));
            } else {
                throw CodecFailures.failure(
                        SchemaValueCodecFailure.UNKNOWN_TAG,
                        "A checkpoint schema entry kind is descriptor=1, binding=2, or path=3",
                        (long) reader.position() - 1,
                        "1, 2, or 3",
                        Integer.toString(kind),
                        null);
            }
        }
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "a checkpoint schema block");
        }
        return List.copyOf(entries);
    }

    static List<DecodedObject> decodeObjectPayload(
            byte[] payload, Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors) {
        PayloadReader reader = new PayloadReader(payload);
        PayloadCodec.requirePayloadPrefix(reader);
        long count = reader.u32();
        if (count == 0) {
            throw CodecFailures.failure(
                    SchemaValueCodecFailure.NONCANONICAL_ORDER,
                    "A zero-entry checkpoint object type uses the 12-byte empty block",
                    4L,
                    "an empty block payload",
                    "PV1 with entryCount zero",
                    null);
        }
        if (count > reader.remaining()) {
            throw CodecFailures.lengthOutOfRange("The object entry count exceeds the enclosing block", 4L);
        }
        List<DecodedObject> objects = new ArrayList<>((int) count);
        for (long index = 0; index < count; index++) {
            long oid = PayloadCodec.readPositiveIdentity(reader, "OID");
            ClassId classId = ClassId.of(PayloadCodec.readPositiveIdentity(reader, "Class ID"));
            int version = PayloadCodec.readPositiveVersion(reader, "schema version");
            long fieldCountOffset = reader.position();
            long fieldCount = reader.u32();
            Map<Integer, SchemaDescriptor> versions = descriptors.get(classId);
            SchemaDescriptor descriptor = versions == null ? null : versions.get(version);
            if (descriptor == null) {
                throw CodecFailures.descriptorMismatch(
                        "A checkpoint object names a descriptor that is not retained", fieldCountOffset);
            }
            if (fieldCount != descriptor.fields().size()) {
                throw CodecFailures.descriptorMismatch(
                        "A checkpoint object field count does not match its descriptor", fieldCountOffset);
            }
            objects.add(PayloadCodec.readObjectBody(reader, oid, descriptor));
        }
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "a checkpoint object block");
        }
        return List.copyOf(objects);
    }
}
