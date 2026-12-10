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
        Objects.requireNonNull(descriptor, "SchemaDescriptor cannot be null");
        PayloadWriter writer = new PayloadWriter(128);
        writer.u16(CHANGE_FLAG_DESCRIPTOR).u16(0);
        writeDescriptorBody(writer, descriptor);
        return writer.toByteArray();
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
            ScalarValueCodec.writeText(writer, descriptor.javaBinaryName());
        }
        writer.u32(descriptor.fields().size());
        for (FieldDescriptor field : descriptor.fields()) {
            writeField(writer, field);
        }
    }

    static SchemaDescriptor decodeSchemaDefinePayload(byte[] payload) {
        Objects.requireNonNull(payload, "Encoded SCHEMA_DEFINE payload cannot be null");
        PayloadReader reader = new PayloadReader(payload);
        requirePayloadPrefix(reader);
        long classId = readPositiveIdentity(reader, "Class ID");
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
        if ((changeFlags & (CHANGE_FLAG_BINDING | CHANGE_FLAG_MIGRATION_PATHS)) != 0) {
            throw CodecFailures.outsideScalarGrammar(
                    "a SCHEMA_DEFINE carrying catalog bindings or migration paths is outside the scalar grammar",
                    flagsOffset);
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
        SchemaDescriptor descriptor = readDescriptorBody(reader, ClassId.of(classId), schemaVersion);
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "a SCHEMA_DEFINE payload");
        }
        return descriptor;
    }

    static SchemaDescriptor readDescriptorBody(PayloadReader reader, ClassId classId, int schemaVersion) {
        ClassId superclassClassId = null;
        if (readPresence(reader, "superclass Class ID") == OPTION_PRESENT) {
            superclassClassId = ClassId.of(readPositiveIdentity(reader, "superclass Class ID"));
        }
        String javaBinaryName = null;
        if (readPresence(reader, "Java binary name") == OPTION_PRESENT) {
            javaBinaryName = ScalarValueCodec.readText(reader);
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
        writer.u64(field.fieldId().value());
        ScalarValueCodec.writeText(writer, field.name());
        writer.u8(SchemaTypeTags.tagOf(field.type()));
        if (field.adapterId() == null) {
            writer.u8(OPTION_ABSENT);
        } else {
            writer.u8(OPTION_PRESENT);
            ScalarValueCodec.writeText(writer, field.adapterId().value());
            writer.u32(field.adapterVersion());
        }
        List<String> names = field.enumNames();
        if ((field.type() == SchemaType.SimpleType.ENUM) != !names.isEmpty()) {
            throw CodecFailures.invalidDescriptor(
                    "An ENUM field carries one vocabulary and every other field carries none", null, null);
        }
        writer.u32(names.size());
        for (String name : names) {
            ScalarValueCodec.writeText(writer, name);
        }
    }

    private static FieldDescriptor readField(PayloadReader reader, long fieldId) {
        String name = ScalarValueCodec.readText(reader);
        long typeOffset = reader.position();
        int tag = reader.u8();
        SchemaType type = SchemaTypeTags.ofTag(tag, typeOffset);
        AdapterId adapterId = null;
        int adapterVersion = 0;
        if (readPresence(reader, "adapter identity") == OPTION_PRESENT) {
            long adapterOffset = reader.position();
            String adapterText = ScalarValueCodec.readText(reader);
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
            String enumName = ScalarValueCodec.readText(reader);
            if (previous != null && Arrays.compareUnsigned(
                    previous.getBytes(StandardCharsets.UTF_8),
                    enumName.getBytes(StandardCharsets.UTF_8)) >= 0) {
                throw CodecFailures.noncanonicalOrder(
                        "Enum names are unique and sorted by UTF-8 bytes", nameOffset);
            }
            names.add(enumName);
            previous = enumName;
        }
        if ((type == SchemaType.SimpleType.ENUM) != !names.isEmpty()) {
            throw CodecFailures.invalidDescriptor(
                    "An ENUM field carries one vocabulary and every other field carries none", null, null);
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

    private static void writeFieldValue(PayloadWriter writer, IRValue value, FieldDescriptor field) {
        ValueFamily family = ValueFamily.of(field.type());
        if (family == null) {
            throw CodecFailures.outsideScalarGrammar(
                    "the SchemaType " + field.type() + " is outside the scalar grammar", null);
        }
        if (value instanceof IRValue.NullValue) {
            if (field.type() instanceof SchemaType.PrimitiveType) {
                throw CodecFailures.failure(
                        SchemaValueCodecFailure.VALUE_TYPE_MISMATCH,
                        "A null value is invalid for the primitive SchemaType " + field.type(),
                        null,
                        "a non-null primitive value",
                        "null",
                        null);
            }
            writer.u8(0x00);
            return;
        }
        if (!valueMatches(family, value)) {
            throw CodecFailures.mismatch(
                    "the value " + value.getClass().getSimpleName() + " does not match the " + family
                            + " SchemaType",
                    null);
        }
        if (value instanceof IRValue.EnumValue enumValue && !field.enumNames().contains(enumValue.value())) {
            throw CodecFailures.enumNameUnknown(enumValue.value(), null);
        }
        ScalarValueCodec.writeValue(writer, value);
    }

    private static boolean valueMatches(ValueFamily family, IRValue value) {
        if (value instanceof IRValue.BooleanValue) {
            return family == ValueFamily.BOOLEAN;
        }
        if (value instanceof IRValue.IntegralValue integral) {
            return family.integralWidth() == integral.width();
        }
        if (value instanceof IRValue.FloatingValue floating) {
            return family == ValueFamily.FLOAT && floating.width() == IRValue.FloatingWidth.FLOAT
                    || family == ValueFamily.DOUBLE && floating.width() == IRValue.FloatingWidth.DOUBLE;
        }
        if (value instanceof IRValue.DecimalValue decimal) {
            return family == ValueFamily.BIG_DECIMAL && decimal.kind() == IRValue.DecimalKind.BIG_DECIMAL
                    || family == ValueFamily.BIG_INTEGER && decimal.kind() == IRValue.DecimalKind.BIG_INTEGER;
        }
        if (value instanceof IRValue.StringValue) {
            return family == ValueFamily.STRING;
        }
        if (value instanceof IRValue.EnumValue) {
            return family == ValueFamily.ENUM;
        }
        if (value instanceof IRValue.UuidValue) {
            return family == ValueFamily.UUID;
        }
        if (value instanceof IRValue.BytesValue) {
            return family == ValueFamily.BYTE_ARRAY;
        }
        return false;
    }

    private static IRValue readFieldValue(PayloadReader reader, FieldDescriptor field) {
        long offset = reader.position();
        IRValue value = ScalarValueCodec.readValue(reader, field.type());
        if (value instanceof IRValue.EnumValue enumValue && !field.enumNames().contains(enumValue.value())) {
            throw CodecFailures.enumNameUnknown(enumValue.value(), offset);
        }
        return value;
    }
}
