package org.ozim.db.internal.schema.codec;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.ozim.db.api.Oid;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;

/**
 * The version-1 descriptor and object payload grammar of the scalar codec.
 *
 * <p>Encoding writes the body after the payload version prefix and identity
 * prefix the mutation log frames. Decoding takes the complete payload so it can
 * validate the version prefix, the identity prefix, and exact consumption; an
 * object body is decoded against the retained descriptor it must match.</p>
 */
final class PayloadCodec {

    /** The accepted payload major version. */
    private static final int PAYLOAD_MAJOR = 1;

    /** The accepted payload minor version. */
    private static final int PAYLOAD_MINOR = 0;

    /** The optional-presence byte for an absent value. */
    private static final int OPTION_ABSENT = 0;

    /** The optional-presence byte for a present value. */
    private static final int OPTION_PRESENT = 1;

    /** The change flag that carries the descriptor body. */
    private static final int CHANGE_FLAG_DESCRIPTOR = 0x0001;

    /** The change flag that carries the durable catalog binding body. */
    private static final int CHANGE_FLAG_BINDING = 0x0002;

    /** The change flag that carries migration paths. */
    private static final int CHANGE_FLAG_MIGRATION_PATHS = 0x0004;

    /** Every change flag version 1 defines. */
    private static final int CHANGE_FLAGS_KNOWN = 0x0007;

    /** The smallest possible encoded field body: identity, empty name, type, adapter, count. */
    private static final int MINIMUM_FIELD_BODY_BYTES = 18;

    private PayloadCodec() {
    }

    static byte[] encodeSchemaDefineBody(SchemaDescriptor descriptor) {
        return encodeSchemaDefineBody(descriptor, null, null);
    }

    static byte[] encodeSchemaDefineBody(
            SchemaDescriptor descriptor, DurableCatalogBinding binding,
            List<DurableMigrationPath> migrationPaths) {
        if (descriptor == null && binding == null) {
            throw CodecFailures.invalidDescriptor(
                    "A SCHEMA_DEFINE carrying migration paths also carries a descriptor or a binding",
                    null, null);
        }
        if (descriptor != null && binding != null
                && (!descriptor.classId().equals(binding.classId())
                        || descriptor.schemaVersion() != binding.targetVersion())) {
            throw CodecFailures.invalidDescriptor(
                    "A descriptor and its catalog binding in one SCHEMA_DEFINE target the same version",
                    null, null);
        }
        if (migrationPaths != null) {
            if (migrationPaths.isEmpty()) {
                throw CodecFailures.invalidDescriptor(
                        "A SCHEMA_DEFINE migration-path flag carries at least one path", null, null);
            }
            requireValidPaths(migrationPaths);
        }
        int flags = (descriptor != null ? CHANGE_FLAG_DESCRIPTOR : 0)
                | (binding != null ? CHANGE_FLAG_BINDING : 0)
                | (migrationPaths != null ? CHANGE_FLAG_MIGRATION_PATHS : 0);
        PayloadWriter writer = new PayloadWriter(128);
        writer.u16(flags).u16(0);
        if (descriptor != null) {
            writeDescriptorBody(writer, descriptor);
        }
        if (binding != null) {
            writeBindingBody(writer, binding);
        }
        if (migrationPaths != null) {
            writer.u32(migrationPaths.size());
            for (DurableMigrationPath path : migrationPaths) {
                writeMigrationPathBody(writer, path);
            }
        }
        return writer.toByteArray();
    }

    static void writeBindingBody(PayloadWriter writer, DurableCatalogBinding binding) {
        if (binding.javaBinaryName() == null) {
            writer.u8(OPTION_ABSENT);
        } else {
            writer.u8(OPTION_PRESENT);
            ScalarLeafCodec.writeText(writer, binding.javaBinaryName());
        }
    }

    static void writeMigrationPathBody(PayloadWriter writer, DurableMigrationPath path) {
        writer.u32(path.fromVersion()).u32(path.toVersion()).u32(path.steps().size());
        for (DurableMigrationStep step : path.steps()) {
            ScalarLeafCodec.writeText(writer, step.upcasterId());
            writer.u32(step.fromVersion()).u32(step.toVersion());
        }
    }

    static void requireValidPaths(List<DurableMigrationPath> paths) {
        DurableMigrationPath previous = null;
        for (DurableMigrationPath path : paths) {
            if (previous != null) {
                int comparison = Integer.compare(path.fromVersion(), previous.fromVersion());
                if (comparison == 0) {
                    comparison = Integer.compare(path.toVersion(), previous.toVersion());
                }
                if (comparison <= 0) {
                    throw CodecFailures.noncanonicalOrder(
                            "Migration paths are sorted by source and target version and unique", null);
                }
            }
            int expectedFrom = path.fromVersion();
            for (DurableMigrationStep step : path.steps()) {
                if (step.fromVersion() != expectedFrom) {
                    throw CodecFailures.invalidDescriptor(
                            "Migration steps must meet exactly: a step starts at version "
                                    + expectedFrom + " but starts at " + step.fromVersion(),
                            null, null);
                }
                expectedFrom = step.toVersion();
            }
            if (!path.steps().isEmpty() && expectedFrom != path.toVersion()) {
                throw CodecFailures.invalidDescriptor(
                        "Migration steps must end at the path target version " + path.toVersion(),
                        null, null);
            }
            previous = path;
        }
    }

    static void writeDescriptorBody(PayloadWriter writer, SchemaDescriptor descriptor) {
        if (descriptor.superclassClassId() == null) {
            writer.u8(OPTION_ABSENT);
        } else {
            writer.u8(OPTION_PRESENT).u64(descriptor.superclassClassId().value());
        }
        if (descriptor.javaBinaryName() == null) {
            writer.u8(OPTION_ABSENT);
        } else {
            writer.u8(OPTION_PRESENT);
            ScalarLeafCodec.writeText(writer, descriptor.javaBinaryName());
        }
        writer.u32(descriptor.fields().size());
        for (FieldDescriptor field : descriptor.fields()) {
            writeField(writer, field);
        }
    }

    static DecodedSchemaDefine decodeSchemaDefinePayload(byte[] payload) {
        Objects.requireNonNull(payload, "Encoded SCHEMA_DEFINE payload cannot be null");
        PayloadReader reader = new PayloadReader(payload);
        requirePayloadPrefix(reader);
        long classIdValue = readPositiveIdentity(reader, "Class ID");
        int schemaVersion = readPositiveVersion(reader, "schema version");
        long flagsOffset = reader.position();
        int changeFlags = reader.u16();
        if ((changeFlags & ~CHANGE_FLAGS_KNOWN) != 0 || changeFlags == 0) {
            throw CodecFailures.failure(
                    SchemaValueCodecFailure.INVALID_DESCRIPTOR,
                    "A SCHEMA_DEFINE carries at least one known change flag and no unknown bit",
                    flagsOffset,
                    "a non-zero subset of 0x0007",
                    "0x" + Integer.toHexString(changeFlags),
                    null);
        }
        boolean hasDescriptor = (changeFlags & CHANGE_FLAG_DESCRIPTOR) != 0;
        boolean hasBinding = (changeFlags & CHANGE_FLAG_BINDING) != 0;
        boolean hasPaths = (changeFlags & CHANGE_FLAG_MIGRATION_PATHS) != 0;
        if (hasPaths && !hasDescriptor && !hasBinding) {
            throw CodecFailures.invalidDescriptor(
                    "A SCHEMA_DEFINE carrying migration paths also carries a descriptor or a binding",
                    flagsOffset, null);
        }
        long reservedOffset = reader.position();
        if (reader.u16() != 0) {
            throw CodecFailures.failure(
                    SchemaValueCodecFailure.RESERVED_BYTES_NONZERO,
                    "The reserved word after the SCHEMA_DEFINE change flags is zero",
                    reservedOffset,
                    "0",
                    "non-zero",
                    null);
        }
        ClassId classId = ClassId.of(classIdValue);
        SchemaDescriptor descriptor = hasDescriptor
                ? readDescriptorBody(reader, classId, schemaVersion)
                : null;
        DurableCatalogBinding binding = hasBinding ? readBindingBody(reader, classId, schemaVersion) : null;
        List<DurableMigrationPath> migrationPaths = hasPaths ? readMigrationPaths(reader) : List.of();
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "a SCHEMA_DEFINE payload");
        }
        try {
            return new DecodedSchemaDefine(classId, schemaVersion, descriptor, binding, migrationPaths);
        } catch (IllegalArgumentException exception) {
            throw CodecFailures.invalidDescriptor(
                    "The SCHEMA_DEFINE change bodies violate a catalog rule", null, exception);
        }
    }

    private static DurableCatalogBinding readBindingBody(
            PayloadReader reader, ClassId classId, int schemaVersion) {
        String javaBinaryName = null;
        if (readPresence(reader, "Java binary name") == OPTION_PRESENT) {
            javaBinaryName = ScalarLeafCodec.readText(reader);
        }
        return new DurableCatalogBinding(classId, schemaVersion, javaBinaryName);
    }

    private static List<DurableMigrationPath> readMigrationPaths(PayloadReader reader) {
        long countOffset = reader.position();
        long count = reader.u32();
        if (count == 0) {
            throw CodecFailures.invalidDescriptor(
                    "A SCHEMA_DEFINE migration-path flag carries at least one path",
                    countOffset, null);
        }
        if (count > Integer.MAX_VALUE || count > reader.remaining() / 12) {
            throw CodecFailures.lengthOutOfRange(
                    "The migration path count does not fit the enclosing payload", countOffset);
        }
        List<DurableMigrationPath> paths = new ArrayList<>((int) count);
        for (long index = 0; index < count; index++) {
            paths.add(readMigrationPathBody(reader));
        }
        requireValidPaths(paths);
        return List.copyOf(paths);
    }

    static DurableMigrationPath readMigrationPathBody(PayloadReader reader) {
        int fromVersion = readPositiveVersion(reader, "migration source version");
        int toVersion = readPositiveVersion(reader, "migration target version");
        long countOffset = reader.position();
        long stepCount = reader.u32();
        if (stepCount > Integer.MAX_VALUE || stepCount > reader.remaining() / 12) {
            throw CodecFailures.lengthOutOfRange(
                    "The migration step count does not fit the enclosing payload", countOffset);
        }
        List<DurableMigrationStep> steps = new ArrayList<>((int) stepCount);
        for (long index = 0; index < stepCount; index++) {
            long idOffset = reader.position();
            String upcasterId = ScalarLeafCodec.readText(reader);
            if (upcasterId.isBlank()) {
                throw CodecFailures.failure(
                        SchemaValueCodecFailure.INVALID_IDENTITY,
                        "An upcaster ID is non-blank opaque text",
                        idOffset,
                        "a non-blank upcaster ID",
                        upcasterId,
                        null);
            }
            int stepFrom = readPositiveVersion(reader, "upcaster source version");
            int stepTo = readPositiveVersion(reader, "upcaster target version");
            try {
                steps.add(new DurableMigrationStep(upcasterId, stepFrom, stepTo));
            } catch (IllegalArgumentException exception) {
                throw CodecFailures.invalidDescriptor(
                        "A migration step violates a step rule", idOffset, exception);
            }
        }
        try {
            return new DurableMigrationPath(fromVersion, toVersion, steps);
        } catch (IllegalArgumentException exception) {
            throw CodecFailures.invalidDescriptor(
                    "A migration path violates a path rule", null, exception);
        }
    }

    static SchemaDescriptor readDescriptorBody(PayloadReader reader, ClassId classId, int schemaVersion) {
        ClassId superclassClassId = null;
        if (readPresence(reader, "superclass Class ID") == OPTION_PRESENT) {
            superclassClassId = ClassId.of(readPositiveIdentity(reader, "superclass Class ID"));
        }
        String javaBinaryName = null;
        if (readPresence(reader, "Java binary name") == OPTION_PRESENT) {
            javaBinaryName = ScalarLeafCodec.readText(reader);
        }
        long countOffset = reader.position();
        long fieldCount = reader.u32();
        if (fieldCount > Integer.MAX_VALUE || fieldCount > reader.remaining() / MINIMUM_FIELD_BODY_BYTES) {
            throw CodecFailures.lengthOutOfRange(
                    "The descriptor field count does not fit the enclosing payload", countOffset);
        }
        List<FieldDescriptor> fields = new ArrayList<>((int) fieldCount);
        long previousFieldId = 0;
        for (long index = 0; index < fieldCount; index++) {
            long fieldOffset = reader.position();
            long fieldId = readPositiveIdentity(reader, "Field ID");
            if (fieldId <= previousFieldId) {
                throw CodecFailures.noncanonicalOrder(
                        "Descriptor fields are strictly ascending by Field ID", fieldOffset);
            }
            previousFieldId = fieldId;
            fields.add(readField(reader, fieldId));
        }
        try {
            return new SchemaDescriptor(classId, schemaVersion, superclassClassId, javaBinaryName, fields);
        } catch (IllegalArgumentException exception) {
            throw CodecFailures.invalidDescriptor(
                    "The descriptor body violates a descriptor rule", null, exception);
        }
    }

    static byte[] encodeObjectPutBody(IRObject object, SchemaDescriptor descriptor) {
        Objects.requireNonNull(object, "IRObject cannot be null");
        Objects.requireNonNull(descriptor, "SchemaDescriptor cannot be null");
        requireObjectMatches(object, descriptor);
        PayloadWriter writer = new PayloadWriter(128);
        List<FieldDescriptor> fields = descriptor.fields();
        int index = 0;
        for (Map.Entry<FieldId, IRValue> entry : object.fields().entrySet()) {
            writer.u64(entry.getKey().value());
            writeFieldValue(writer, entry.getValue(), fields.get(index++));
        }
        return writer.toByteArray();
    }

    static DecodedObjectIdentity decodeObjectPutIdentity(byte[] payload) {
        Objects.requireNonNull(payload, "Encoded OBJECT_PUT payload cannot be null");
        PayloadReader reader = new PayloadReader(payload);
        requirePayloadPrefix(reader);
        readPositiveIdentity(reader, "OID");
        long classId = readPositiveIdentity(reader, "Class ID");
        int schemaVersion = readPositiveVersion(reader, "schema version");
        long countOffset = reader.position();
        long fieldCount = reader.u32();
        if (fieldCount > Integer.MAX_VALUE) {
            throw CodecFailures.lengthOutOfRange(
                    "The object field count exceeds the addressable range", countOffset);
        }
        return new DecodedObjectIdentity(ClassId.of(classId), schemaVersion, (int) fieldCount);
    }

    static DecodedObject decodeObjectPutPayload(byte[] payload, SchemaDescriptor descriptor) {
        Objects.requireNonNull(payload, "Encoded OBJECT_PUT payload cannot be null");
        Objects.requireNonNull(descriptor, "SchemaDescriptor cannot be null");
        PayloadReader reader = new PayloadReader(payload);
        requirePayloadPrefix(reader);
        long oid = readPositiveIdentity(reader, "OID");
        long classId = readPositiveIdentity(reader, "Class ID");
        int schemaVersion = readPositiveVersion(reader, "schema version");
        long countOffset = reader.position();
        long fieldCount = reader.u32();
        if (fieldCount > Integer.MAX_VALUE) {
            throw CodecFailures.lengthOutOfRange(
                    "The object field count exceeds the addressable range", countOffset);
        }
        if (classId != descriptor.classId().value() || schemaVersion != descriptor.schemaVersion()) {
            throw CodecFailures.descriptorMismatch(
                    "The object identity does not match the descriptor", countOffset);
        }
        if (fieldCount != descriptor.fields().size()) {
            throw CodecFailures.descriptorMismatch(
                    "The object field count does not match the descriptor", countOffset);
        }
        DecodedObject decoded = readObjectBody(reader, oid, descriptor);
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "an OBJECT_PUT payload");
        }
        return decoded;
    }

    static DecodedObject readObjectBody(PayloadReader reader, long oid, SchemaDescriptor descriptor) {
        Map<FieldId, IRValue> values = new LinkedHashMap<>();
        long previousFieldId = 0;
        for (FieldDescriptor field : descriptor.fields()) {
            long fieldOffset = reader.position();
            long fieldId = readPositiveIdentity(reader, "Field ID");
            if (fieldId <= previousFieldId) {
                throw CodecFailures.noncanonicalOrder(
                        "Object fields are strictly ascending by Field ID", fieldOffset);
            }
            previousFieldId = fieldId;
            if (fieldId != field.fieldId().value()) {
                throw CodecFailures.descriptorMismatch(
                        "The object fields must exactly match the descriptor", fieldOffset);
            }
            values.put(field.fieldId(), readFieldValue(reader, field));
        }
        return new DecodedObject(Oid.of(oid), new IRObject(descriptor.classId(), descriptor.schemaVersion(), values));
    }

    static DecodedDelete decodeObjectDeletePayload(byte[] payload) {
        Objects.requireNonNull(payload, "Encoded OBJECT_DELETE payload cannot be null");
        PayloadReader reader = new PayloadReader(payload);
        requirePayloadPrefix(reader);
        long oid = readPositiveIdentity(reader, "OID");
        long classId = readPositiveIdentity(reader, "Class ID");
        int schemaVersion = readPositiveVersion(reader, "schema version");
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "an OBJECT_DELETE payload");
        }
        return new DecodedDelete(Oid.of(oid), ClassId.of(classId), schemaVersion);
    }

    private static void writeField(PayloadWriter writer, FieldDescriptor field) {
        requireValidFieldType(field.type(), true);
        if (field.type() == SchemaType.SimpleType.OPAQUE && field.adapterId() == null) {
            throw CodecFailures.invalidDescriptor(
                    "An OPAQUE field requires custom adapter metadata", null, null);
        }
        writer.u64(field.fieldId().value());
        ScalarLeafCodec.writeText(writer, field.name());
        SchemaTypeTags.writeType(writer, field.type());
        if (field.adapterId() == null) {
            writer.u8(OPTION_ABSENT);
        } else {
            writer.u8(OPTION_PRESENT);
            ScalarLeafCodec.writeText(writer, field.adapterId().value());
            writer.u32(field.adapterVersion());
        }
        List<String> names = field.enumNames();
        if (containsEnumLeaf(field.type(), 0) != !names.isEmpty()) {
            throw CodecFailures.invalidDescriptor(
                    "A field with an enum leaf carries one vocabulary and every other field carries none",
                    null, null);
        }
        writer.u32(names.size());
        for (String name : names) {
            ScalarLeafCodec.writeText(writer, name);
        }
    }

    private static FieldDescriptor readField(PayloadReader reader, long fieldId) {
        String name = ScalarLeafCodec.readText(reader);
        SchemaType type = SchemaTypeTags.readType(reader);
        requireValidFieldType(type, true);
        AdapterId adapterId = null;
        int adapterVersion = 0;
        if (readPresence(reader, "adapter identity") == OPTION_PRESENT) {
            long adapterOffset = reader.position();
            String adapterText = ScalarLeafCodec.readText(reader);
            if (adapterText.isBlank()) {
                throw CodecFailures.failure(
                        SchemaValueCodecFailure.INVALID_IDENTITY,
                        "An adapter ID is non-blank opaque text",
                        adapterOffset,
                        "a non-blank adapter ID",
                        adapterText,
                        null);
            }
            adapterId = AdapterId.of(adapterText);
            adapterVersion = readPositiveVersion(reader, "adapter version");
        }
        if (type == SchemaType.SimpleType.OPAQUE && adapterId == null) {
            throw CodecFailures.invalidDescriptor(
                    "An OPAQUE field requires custom adapter metadata", null, null);
        }
        long countOffset = reader.position();
        long enumCount = reader.u32();
        if (enumCount > Integer.MAX_VALUE || enumCount > reader.remaining() / 4) {
            throw CodecFailures.lengthOutOfRange(
                    "The enum vocabulary count does not fit the enclosing payload", countOffset);
        }
        List<String> names = new ArrayList<>((int) enumCount);
        String previous = null;
        for (long index = 0; index < enumCount; index++) {
            long nameOffset = reader.position();
            String enumName = ScalarLeafCodec.readText(reader);
            if (previous != null && Arrays.compareUnsigned(
                    previous.getBytes(StandardCharsets.UTF_8),
                    enumName.getBytes(StandardCharsets.UTF_8)) >= 0) {
                throw CodecFailures.noncanonicalOrder(
                        "Enum names are unique and sorted by UTF-8 bytes", nameOffset);
            }
            names.add(enumName);
            previous = enumName;
        }
        if (containsEnumLeaf(type, 0) != !names.isEmpty()) {
            throw CodecFailures.invalidDescriptor(
                    "A field with an enum leaf carries one vocabulary and every other field carries none",
                    null, null);
        }
        try {
            return new FieldDescriptor(FieldId.of(fieldId), name, type, adapterId, adapterVersion, names);
        } catch (IllegalArgumentException exception) {
            throw CodecFailures.invalidDescriptor("The field body violates a descriptor rule", null, exception);
        }
    }

    static int readPresence(PayloadReader reader, String label) {
        long offset = reader.position();
        int presence = reader.u8();
        if (presence != OPTION_ABSENT && presence != OPTION_PRESENT) {
            throw CodecFailures.invalidDescriptor(
                    "The " + label + " presence byte is 0 or 1", offset, null);
        }
        return presence;
    }

    static long readPositiveIdentity(PayloadReader reader, String label) {
        long offset = reader.position();
        long value = reader.u64();
        if (value <= 0) {
            throw CodecFailures.invalidIdentity(label, offset, Long.toString(value));
        }
        return value;
    }

    static int readPositiveVersion(PayloadReader reader, String label) {
        long offset = reader.position();
        long value = reader.u32();
        if (value < 1 || value > Integer.MAX_VALUE) {
            throw CodecFailures.invalidIdentity(label, offset, Long.toString(value));
        }
        return (int) value;
    }

    static void requirePayloadPrefix(PayloadReader reader) {
        long offset = reader.position();
        int major = reader.u8();
        int minor = reader.u8();
        if (major != PAYLOAD_MAJOR || minor != PAYLOAD_MINOR) {
            throw CodecFailures.failure(
                    SchemaValueCodecFailure.INVALID_PAYLOAD_VERSION,
                    "A typed payload is exactly payload version 1.0",
                    offset,
                    PAYLOAD_MAJOR + "." + PAYLOAD_MINOR,
                    major + "." + minor,
                    null);
        }
        long reservedOffset = reader.position();
        if (reader.u16() != 0) {
            throw CodecFailures.failure(
                    SchemaValueCodecFailure.RESERVED_BYTES_NONZERO,
                    "The payload version prefix reserves a zero u16",
                    reservedOffset,
                    "0",
                    "non-zero",
                    null);
        }
    }

    private static void requireObjectMatches(IRObject object, SchemaDescriptor descriptor) {
        if (!object.classId().equals(descriptor.classId())
                || object.schemaVersion() != descriptor.schemaVersion()) {
            throw CodecFailures.descriptorMismatch(
                    "The object identity does not match the descriptor", null);
        }
        if (object.fields().size() != descriptor.fields().size()) {
            throw CodecFailures.descriptorMismatch(
                    "The object field count does not match the descriptor", null);
        }
        var values = object.fields().entrySet().iterator();
        for (FieldDescriptor field : descriptor.fields()) {
            if (!values.hasNext() || !values.next().getKey().equals(field.fieldId())) {
                throw CodecFailures.descriptorMismatch(
                        "The object fields must exactly match the descriptor", null);
            }
        }
    }

    private static void requireValidFieldType(SchemaType type, boolean topLevel) {
        requireValidFieldType(type, topLevel, 0);
    }

    private static void requireValidFieldType(SchemaType type, boolean topLevel, int depth) {
        if (depth > SchemaTypeTags.MAX_NESTING_DEPTH) {
            throw CodecFailures.tooDeep(null);
        }
        if (type instanceof SchemaType.SimpleType simple) {
            if (simple == SchemaType.SimpleType.OPAQUE && !topLevel) {
                throw CodecFailures.invalidDescriptor(
                        "An OPAQUE type is top-level only and cannot be nested in a container type",
                        null, null);
            }
            return;
        }
        if (type instanceof SchemaType.ArrayType array) {
            requireValidFieldType(array.element(), false, depth + 1);
            return;
        }
        if (type instanceof SchemaType.ListType list) {
            requireCollectionComponent(list.element());
            requireValidFieldType(list.element(), false, depth + 1);
            return;
        }
        if (type instanceof SchemaType.SetType set) {
            requireCollectionComponent(set.element());
            requireValidFieldType(set.element(), false, depth + 1);
            return;
        }
        if (type instanceof SchemaType.MapType map) {
            requireCollectionComponent(map.key());
            requireCollectionComponent(map.value());
            requireValidFieldType(map.key(), false, depth + 1);
            requireValidFieldType(map.value(), false, depth + 1);
            return;
        }
        if (type instanceof SchemaType.OptionalType optional) {
            requireCollectionComponent(optional.value());
            requireValidFieldType(optional.value(), false, depth + 1);
        }
    }

    private static void requireCollectionComponent(SchemaType component) {
        if (component instanceof SchemaType.PrimitiveType) {
            throw CodecFailures.invalidDescriptor(
                    "List, Set, Map, and Optional component types use wrapper or reference types, "
                            + "never primitive types",
                    null, null);
        }
    }

    private static boolean containsEnumLeaf(SchemaType type, int depth) {
        if (depth > SchemaTypeTags.MAX_NESTING_DEPTH) {
            throw CodecFailures.tooDeep(null);
        }
        if (type == SchemaType.SimpleType.ENUM) {
            return true;
        }
        if (type instanceof SchemaType.ArrayType array) {
            return containsEnumLeaf(array.element(), depth + 1);
        }
        if (type instanceof SchemaType.ListType list) {
            return containsEnumLeaf(list.element(), depth + 1);
        }
        if (type instanceof SchemaType.SetType set) {
            return containsEnumLeaf(set.element(), depth + 1);
        }
        if (type instanceof SchemaType.MapType map) {
            return containsEnumLeaf(map.key(), depth + 1) || containsEnumLeaf(map.value(), depth + 1);
        }
        if (type instanceof SchemaType.OptionalType optional) {
            return containsEnumLeaf(optional.value(), depth + 1);
        }
        return false;
    }

    private static void writeFieldValue(PayloadWriter writer, IRValue value, FieldDescriptor field) {
        ValueCodec.writeTypedValue(writer, value, field.type(), FieldValueContext.of(field));
    }

    private static IRValue readFieldValue(PayloadReader reader, FieldDescriptor field) {
        return ValueCodec.readValue(reader, field.type(), FieldValueContext.of(field));
    }
}
