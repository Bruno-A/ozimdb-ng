package org.ozim.db.internal.schema.codec;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.ozim.db.api.Oid;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * The full version-1 {@code IRValue} grammar around the scalar leaves.
 *
 * <p>Values are self-describing tags, but every read and write is checked
 * against a declared {@code SchemaType} (or, for a standalone encode, against
 * the value's own canonical form): a value tag or body that does not match its
 * declared type, a null in a primitive position, an enum name outside its
 * field vocabulary, an opaque value whose adapter pair disagrees with its
 * field descriptor, or a set or map whose entries are not in canonical byte
 * order all fail all-or-nothing. Set elements sort by their complete encoded
 * bytes and map entries by complete key bytes, then complete value bytes;
 * binary canonical order is its own order and is not a query comparator.
 * Recursion is bounded by the hard nesting-depth limit of 256.</p>
 */
final class ValueCodec {

    private ValueCodec() {
    }

    static byte[] encodeValue(IRValue value) {
        Objects.requireNonNull(value, "IRValue cannot be null");
        PayloadWriter writer = new PayloadWriter(32);
        writeUntyped(writer, value, 0);
        return writer.toByteArray();
    }

    static IRValue decodeValue(byte[] encoded, SchemaType expectedType) {
        Objects.requireNonNull(encoded, "Encoded IRValue cannot be null");
        Objects.requireNonNull(expectedType, "Expected SchemaType cannot be null");
        PayloadReader reader = new PayloadReader(encoded);
        IRValue value = readTyped(reader, expectedType, FieldValueContext.STANDALONE, 0);
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "a single value");
        }
        return value;
    }

    static void writeTypedValue(
            PayloadWriter writer, IRValue value, SchemaType expected, FieldValueContext context) {
        writeTyped(writer, value, expected, context, 0);
    }

    static IRValue readValue(
            PayloadReader reader, SchemaType expected, FieldValueContext context) {
        return readTyped(reader, expected, context, 0);
    }

    // --- untyped canonical encoding ---

    private static void writeUntyped(PayloadWriter writer, IRValue value, int depth) {
        if (ScalarLeafCodec.isScalarValue(value)) {
            ScalarLeafCodec.writeScalar(writer, value);
            return;
        }
        if (value instanceof IRValue.NullValue) {
            writer.u8(0x00);
            return;
        }
        if (value instanceof IRValue.ArrayValue array) {
            requireDepth(depth, null);
            writer.u8(0x09).u32(array.values().size());
            for (IRValue element : array.values()) {
                writeUntyped(writer, element, depth + 1);
            }
            return;
        }
        if (value instanceof IRValue.ListValue list) {
            requireDepth(depth, null);
            writer.u8(0x0A).u32(list.values().size());
            for (IRValue element : list.values()) {
                writeUntyped(writer, element, depth + 1);
            }
            return;
        }
        if (value instanceof IRValue.SetValue set) {
            requireDepth(depth, null);
            List<byte[]> encoded = new ArrayList<>(set.values().size());
            for (IRValue element : set.values()) {
                encoded.add(encodeUntyped(element, depth + 1));
            }
            encoded.sort(ValueCodec::compareBytes);
            requireNoDuplicateBytes(encoded, "A set");
            writer.u8(0x0B).u32(encoded.size());
            for (byte[] element : encoded) {
                writer.raw(element);
            }
            return;
        }
        if (value instanceof IRValue.MapValue map) {
            requireDepth(depth, null);
            List<byte[][]> entries = new ArrayList<>(map.values().size());
            for (Map.Entry<IRValue, IRValue> entry : map.values().entrySet()) {
                entries.add(new byte[][] {
                        encodeUntyped(entry.getKey(), depth + 1),
                        encodeUntyped(entry.getValue(), depth + 1)});
            }
            entries.sort(ValueCodec::compareEntryBytes);
            requireNoDuplicateKeys(entries);
            writer.u8(0x0C).u32(entries.size());
            for (byte[][] entry : entries) {
                writer.raw(entry[0]).raw(entry[1]);
            }
            return;
        }
        if (value instanceof IRValue.OptionalValue optional) {
            requireDepth(depth, null);
            if (optional.value() instanceof IRValue.NullValue) {
                writer.u8(0x0E);
            } else {
                writer.u8(0x0D);
                writeUntyped(writer, optional.value(), depth + 1);
            }
            return;
        }
        if (value instanceof IRValue.OidReference reference) {
            writer.u8(0x0F).u64(reference.oid().value());
            return;
        }
        if (value instanceof IRValue.OpaqueValue opaque) {
            writer.u8(0x10);
            writeOpaqueBody(writer, opaque);
            return;
        }
        if (value instanceof IRValue.TemporalValue temporal) {
            TemporalCodec.writeValue(writer, temporal);
            return;
        }
        throw new IllegalStateException("Unknown IRValue " + value.getClass().getSimpleName());
    }

    private static byte[] encodeUntyped(IRValue value, int depth) {
        PayloadWriter writer = new PayloadWriter(32);
        writeUntyped(writer, value, depth);
        return writer.toByteArray();
    }

    private static void writeOpaqueBody(PayloadWriter writer, IRValue.OpaqueValue opaque) {
        ScalarLeafCodec.writeText(writer, opaque.adapterId().value());
        writer.u32(opaque.adapterVersion());
        writer.u32(opaque.value().length).raw(opaque.value());
    }

    // --- typed encoding ---

    private static void writeTyped(
            PayloadWriter writer, IRValue value, SchemaType expected,
            FieldValueContext context, int depth) {
        if (value instanceof IRValue.NullValue) {
            if (expected instanceof SchemaType.PrimitiveType) {
                throw CodecFailures.mismatch(
                        "A null value is invalid for the primitive SchemaType " + expected, null);
            }
            writer.u8(0x00);
            return;
        }
        ValueFamily family = ValueFamily.of(expected);
        if (family != null) {
            writeTypedScalar(writer, value, family, context);
            return;
        }
        if (expected instanceof SchemaType.SimpleType simple) {
            if (simple == SchemaType.SimpleType.OPAQUE) {
                writeTypedOpaque(writer, value, context);
                return;
            }
            if (TemporalCodec.isTemporalSimple(simple)) {
                writeTypedTemporal(writer, value, simple);
                return;
            }
            throw CodecFailures.mismatch(
                    "the value " + value.getClass().getSimpleName()
                            + " does not match the SchemaType " + expected,
                    null);
        }
        if (expected instanceof SchemaType.ReferenceType) {
            if (!(value instanceof IRValue.OidReference reference)) {
                throw CodecFailures.mismatch(
                        "the value " + value.getClass().getSimpleName()
                                + " does not match the reference SchemaType " + expected,
                        null);
            }
            writer.u8(0x0F).u64(reference.oid().value());
            return;
        }
        if (expected instanceof SchemaType.ArrayType array) {
            if (!(value instanceof IRValue.ArrayValue arrayValue)) {
                throw mismatch(value, expected);
            }
            requireDepth(depth, null);
            writer.u8(0x09).u32(arrayValue.values().size());
            for (IRValue element : arrayValue.values()) {
                writeTyped(writer, element, array.element(), context, depth + 1);
            }
            return;
        }
        if (expected instanceof SchemaType.ListType list) {
            if (!(value instanceof IRValue.ListValue listValue)) {
                throw mismatch(value, expected);
            }
            requireDepth(depth, null);
            writer.u8(0x0A).u32(listValue.values().size());
            for (IRValue element : listValue.values()) {
                writeTyped(writer, element, list.element(), context, depth + 1);
            }
            return;
        }
        if (expected instanceof SchemaType.SetType set) {
            if (!(value instanceof IRValue.SetValue setValue)) {
                throw mismatch(value, expected);
            }
            requireDepth(depth, null);
            List<byte[]> encoded = new ArrayList<>(setValue.values().size());
            for (IRValue element : setValue.values()) {
                encoded.add(encodeTyped(element, set.element(), context, depth + 1));
            }
            encoded.sort(ValueCodec::compareBytes);
            requireNoDuplicateBytes(encoded, "A set");
            writer.u8(0x0B).u32(encoded.size());
            for (byte[] element : encoded) {
                writer.raw(element);
            }
            return;
        }
        if (expected instanceof SchemaType.MapType map) {
            if (!(value instanceof IRValue.MapValue mapValue)) {
                throw mismatch(value, expected);
            }
            requireDepth(depth, null);
            List<byte[][]> entries = new ArrayList<>(mapValue.values().size());
            for (Map.Entry<IRValue, IRValue> entry : mapValue.values().entrySet()) {
                entries.add(new byte[][] {
                        encodeTyped(entry.getKey(), map.key(), context, depth + 1),
                        encodeTyped(entry.getValue(), map.value(), context, depth + 1)});
            }
            entries.sort(ValueCodec::compareEntryBytes);
            requireNoDuplicateKeys(entries);
            writer.u8(0x0C).u32(entries.size());
            for (byte[][] entry : entries) {
                writer.raw(entry[0]).raw(entry[1]);
            }
            return;
        }
        if (expected instanceof SchemaType.OptionalType optional) {
            if (!(value instanceof IRValue.OptionalValue optionalValue)) {
                throw mismatch(value, expected);
            }
            requireDepth(depth, null);
            if (optionalValue.value() instanceof IRValue.NullValue) {
                writer.u8(0x0E);
                return;
            }
            writer.u8(0x0D);
            writeTyped(writer, optionalValue.value(), optional.value(), context, depth + 1);
            return;
        }
        throw CodecFailures.mismatch(
                "the value " + value.getClass().getSimpleName()
                        + " does not match the SchemaType " + expected,
                null);
    }

    private static void writeTypedScalar(
            PayloadWriter writer, IRValue value, ValueFamily family, FieldValueContext context) {
        if (!scalarMatches(family, value)) {
            throw CodecFailures.mismatch(
                    "the value " + value.getClass().getSimpleName() + " does not match the " + family
                            + " SchemaType",
                    null);
        }
        if (value instanceof IRValue.EnumValue enumValue
                && context.enumNames() != null
                && !context.enumNames().contains(enumValue.value())) {
            throw CodecFailures.enumNameUnknown(enumValue.value(), null);
        }
        ScalarLeafCodec.writeScalar(writer, value);
    }

    private static void writeTypedOpaque(
            PayloadWriter writer, IRValue value, FieldValueContext context) {
        if (!(value instanceof IRValue.OpaqueValue opaque)) {
            throw CodecFailures.mismatch(
                    "the value " + value.getClass().getSimpleName()
                            + " does not match the OPAQUE SchemaType",
                    null);
        }
        if (context.adapterId() != null
                && (!context.adapterId().equals(opaque.adapterId())
                        || context.adapterVersion() != opaque.adapterVersion())) {
            throw CodecFailures.descriptorMismatch(
                    "The opaque value's adapter identity does not match its field descriptor", null);
        }
        writer.u8(0x10);
        writeOpaqueBody(writer, opaque);
    }

    private static void writeTypedTemporal(
            PayloadWriter writer, IRValue value, SchemaType.SimpleType simple) {
        if (!(value instanceof IRValue.TemporalValue temporal)
                || TemporalCodec.simpleTypeOf(temporal.kind()) != simple) {
            throw CodecFailures.mismatch(
                    "the value " + value.getClass().getSimpleName()
                            + " does not match the temporal SchemaType " + simple,
                    null);
        }
        TemporalCodec.writeValue(writer, temporal);
    }

    private static byte[] encodeTyped(
            IRValue value, SchemaType expected, FieldValueContext context, int depth) {
        PayloadWriter writer = new PayloadWriter(32);
        writeTyped(writer, value, expected, context, depth);
        return writer.toByteArray();
    }

    private static SchemaValueCodecException mismatch(IRValue value, SchemaType expected) {
        return CodecFailures.mismatch(
                "the value " + value.getClass().getSimpleName()
                        + " does not match the SchemaType " + expected,
                null);
    }

    private static boolean scalarMatches(ValueFamily family, IRValue value) {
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

    // --- typed decoding ---

    private static IRValue readTyped(
            PayloadReader reader, SchemaType expected, FieldValueContext context, int depth) {
        long offset = reader.position();
        int tag = reader.u8();
        switch (tag) {
            case 0x00 -> {
                return ScalarLeafCodec.readNull(expected, offset);
            }
            case 0x01 -> {
                return ScalarLeafCodec.readBoolean(reader, expected, offset);
            }
            case 0x02 -> {
                return ScalarLeafCodec.readIntegral(reader, expected, offset);
            }
            case 0x03 -> {
                return ScalarLeafCodec.readFloating(reader, expected, offset);
            }
            case 0x04 -> {
                return ScalarLeafCodec.readDecimal(reader, expected, offset);
            }
            case 0x05 -> {
                return ScalarLeafCodec.readString(reader, expected, offset);
            }
            case 0x06 -> {
                IRValue value = ScalarLeafCodec.readEnum(reader, expected, offset);
                requireEnumKnown((IRValue.EnumValue) value, context, offset);
                return value;
            }
            case 0x07 -> {
                return ScalarLeafCodec.readUuid(reader, expected, offset);
            }
            case 0x08 -> {
                return ScalarLeafCodec.readBytes(reader, expected, offset);
            }
            case 0x09 -> {
                if (!(expected instanceof SchemaType.ArrayType array)) {
                    throw tagMismatch("array", expected, offset);
                }
                requireDepth(depth, offset);
                long count = readCount(reader);
                List<IRValue> elements = new ArrayList<>();
                for (long index = 0; index < count; index++) {
                    elements.add(readTyped(reader, array.element(), context, depth + 1));
                }
                return new IRValue.ArrayValue(elements);
            }
            case 0x0A -> {
                if (!(expected instanceof SchemaType.ListType list)) {
                    throw tagMismatch("list", expected, offset);
                }
                requireDepth(depth, offset);
                long count = readCount(reader);
                List<IRValue> elements = new ArrayList<>();
                for (long index = 0; index < count; index++) {
                    elements.add(readTyped(reader, list.element(), context, depth + 1));
                }
                return new IRValue.ListValue(elements);
            }
            case 0x0B -> {
                if (!(expected instanceof SchemaType.SetType set)) {
                    throw tagMismatch("set", expected, offset);
                }
                requireDepth(depth, offset);
                long count = readCount(reader);
                Set<IRValue> elements = new LinkedHashSet<>();
                byte[] previous = null;
                for (long index = 0; index < count; index++) {
                    int start = reader.position();
                    elements.add(readTyped(reader, set.element(), context, depth + 1));
                    byte[] encoded = reader.captured(start);
                    if (previous != null && compareBytes(previous, encoded) >= 0) {
                        throw CodecFailures.noncanonicalOrder(
                                "Set elements are canonically sorted by encoded bytes and unique",
                                start);
                    }
                    previous = encoded;
                }
                return new IRValue.SetValue(elements);
            }
            case 0x0C -> {
                if (!(expected instanceof SchemaType.MapType map)) {
                    throw tagMismatch("map", expected, offset);
                }
                requireDepth(depth, offset);
                long count = readCount(reader);
                Map<IRValue, IRValue> entries = new LinkedHashMap<>();
                byte[] previousKey = null;
                for (long index = 0; index < count; index++) {
                    int keyStart = reader.position();
                    IRValue key = readTyped(reader, map.key(), context, depth + 1);
                    byte[] keyBytes = reader.captured(keyStart);
                    IRValue value = readTyped(reader, map.value(), context, depth + 1);
                    if (previousKey != null) {
                        int comparison = compareBytes(previousKey, keyBytes);
                        if (comparison == 0) {
                            throw CodecFailures.noncanonicalOrder(
                                    "Map keys are unique", keyStart);
                        }
                        if (comparison > 0) {
                            throw CodecFailures.noncanonicalOrder(
                                    "Map entries are canonically sorted by key bytes", keyStart);
                        }
                    }
                    entries.put(key, value);
                    previousKey = keyBytes;
                }
                return new IRValue.MapValue(entries);
            }
            case 0x0D -> {
                if (!(expected instanceof SchemaType.OptionalType optional)) {
                    throw tagMismatch("present Optional", expected, offset);
                }
                requireDepth(depth, offset);
                IRValue inner = readTyped(reader, optional.value(), context, depth + 1);
                if (inner instanceof IRValue.NullValue) {
                    throw CodecFailures.mismatch(
                            "A present Optional must not contain a null value", offset);
                }
                return new IRValue.OptionalValue(inner);
            }
            case 0x0E -> {
                if (!(expected instanceof SchemaType.OptionalType)) {
                    throw tagMismatch("empty Optional", expected, offset);
                }
                return new IRValue.OptionalValue(IRValue.NullValue.INSTANCE);
            }
            case 0x0F -> {
                if (!(expected instanceof SchemaType.ReferenceType)) {
                    throw tagMismatch("OID reference", expected, offset);
                }
                long oid = PayloadCodec.readPositiveIdentity(reader, "OID");
                return new IRValue.OidReference(Oid.of(oid));
            }
            case 0x10 -> {
                return readOpaque(reader, expected, context, offset);
            }
            case 0x11 -> {
                return TemporalCodec.readValue(reader, expected, offset);
            }
            default -> throw CodecFailures.unknownTag(tag, "a version-1 IRValue tag", offset);
        }
    }

    private static IRValue readOpaque(
            PayloadReader reader, SchemaType expected, FieldValueContext context, long offset) {
        if (expected != SchemaType.SimpleType.OPAQUE) {
            throw tagMismatch("opaque", expected, offset);
        }
        long idOffset = reader.position();
        String adapterText = ScalarLeafCodec.readText(reader);
        if (adapterText.isBlank()) {
            throw CodecFailures.failure(
                    SchemaValueCodecFailure.INVALID_IDENTITY,
                    "An adapter ID is non-blank opaque text",
                    idOffset,
                    "a non-blank adapter ID",
                    adapterText,
                    null);
        }
        AdapterId adapterId = AdapterId.of(adapterText);
        int version = PayloadCodec.readPositiveVersion(reader, "adapter version");
        byte[] bytes = ScalarLeafCodec.readBlob(reader);
        if (context.adapterId() != null
                && (!context.adapterId().equals(adapterId) || context.adapterVersion() != version)) {
            throw CodecFailures.descriptorMismatch(
                    "The opaque value's adapter identity does not match its field descriptor",
                    offset);
        }
        return new IRValue.OpaqueValue(adapterId, version, bytes);
    }

    private static void requireEnumKnown(
            IRValue.EnumValue value, FieldValueContext context, long offset) {
        if (context.enumNames() != null && !context.enumNames().contains(value.value())) {
            throw CodecFailures.enumNameUnknown(value.value(), offset);
        }
    }

    private static SchemaValueCodecException tagMismatch(String tagName, SchemaType expected, long offset) {
        return CodecFailures.mismatch(
                "the " + tagName + " tag does not match the SchemaType " + expected, offset);
    }

    private static long readCount(PayloadReader reader) {
        long offset = reader.position();
        long count = reader.u32();
        if (count > reader.remaining()) {
            throw CodecFailures.lengthOutOfRange(
                    "The element count does not fit the enclosing payload", offset);
        }
        return count;
    }

    private static int compareBytes(byte[] left, byte[] right) {
        return Arrays.compareUnsigned(left, right);
    }

    private static int compareEntryBytes(byte[][] left, byte[][] right) {
        int byKey = compareBytes(left[0], right[0]);
        return byKey != 0 ? byKey : compareBytes(left[1], right[1]);
    }

    private static void requireNoDuplicateBytes(List<byte[]> encoded, String subject) {
        for (int index = 1; index < encoded.size(); index++) {
            if (compareBytes(encoded.get(index - 1), encoded.get(index)) == 0) {
                throw CodecFailures.noncanonicalOrder(
                        subject + " elements are unique in canonical encoded form", null);
            }
        }
    }

    private static void requireNoDuplicateKeys(List<byte[][]> entries) {
        for (int index = 1; index < entries.size(); index++) {
            if (compareBytes(entries.get(index - 1)[0], entries.get(index)[0]) == 0) {
                throw CodecFailures.noncanonicalOrder("Map keys are unique", null);
            }
        }
    }

    private static void requireDepth(int depth, Long offset) {
        if (depth >= SchemaTypeTags.MAX_NESTING_DEPTH) {
            throw CodecFailures.tooDeep(offset);
        }
    }
}
