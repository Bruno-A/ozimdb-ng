package org.ozim.db.internal.schema.codec;

import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.SchemaType;

/**
 * The {@code SchemaType} tag table of version 1.
 *
 * <p>The table is bidirectional and closed. Scalar and temporal simple types
 * are single bytes; a reference carries its target Class ID, and array, list,
 * set, optional, and map types carry their component types recursively. The
 * deprecated targetless OID-reference token {@code 0x7F} is always rejected in
 * durable data, and any other byte outside the table is fatal. Recursion is
 * bounded by the hard nesting-depth limit of 256.</p>
 */
final class SchemaTypeTags {

    /** The hard nesting-depth limit of the version-1 grammar. */
    static final int MAX_NESTING_DEPTH = 256;

    private SchemaTypeTags() {
    }

    static void writeType(PayloadWriter writer, SchemaType type) {
        writeType(writer, type, 0);
    }

    private static void writeType(PayloadWriter writer, SchemaType type, int depth) {
        if (type instanceof SchemaType.PrimitiveType primitive) {
            writer.u8(switch (primitive) {
                case BOOLEAN -> 0x01;
                case BYTE -> 0x02;
                case SHORT -> 0x03;
                case INT -> 0x04;
                case LONG -> 0x05;
                case FLOAT -> 0x06;
                case DOUBLE -> 0x07;
                case CHAR -> 0x08;
            });
            return;
        }
        if (type instanceof SchemaType.BoxedType boxed) {
            writer.u8(switch (boxed) {
                case BOOLEAN -> 0x11;
                case BYTE -> 0x12;
                case SHORT -> 0x13;
                case INT -> 0x14;
                case LONG -> 0x15;
                case FLOAT -> 0x16;
                case DOUBLE -> 0x17;
                case CHARACTER -> 0x18;
            });
            return;
        }
        if (type instanceof SchemaType.SimpleType simple) {
            writeSimple(writer, simple);
            return;
        }
        if (type instanceof SchemaType.ReferenceType reference) {
            writer.u8(0x40).u64(reference.targetClassId().value());
            return;
        }
        requireRecursionDepth(depth, null);
        if (type instanceof SchemaType.ArrayType array) {
            writer.u8(0x50);
            writeType(writer, array.element(), depth + 1);
            return;
        }
        if (type instanceof SchemaType.ListType list) {
            writer.u8(0x51);
            writeType(writer, list.element(), depth + 1);
            return;
        }
        if (type instanceof SchemaType.SetType set) {
            writer.u8(0x52);
            writeType(writer, set.element(), depth + 1);
            return;
        }
        if (type instanceof SchemaType.OptionalType optional) {
            writer.u8(0x53);
            writeType(writer, optional.value(), depth + 1);
            return;
        }
        if (type instanceof SchemaType.MapType map) {
            writer.u8(0x54);
            writeType(writer, map.key(), depth + 1);
            writeType(writer, map.value(), depth + 1);
            return;
        }
        throw CodecFailures.unknownTag(0, "a version-1 SchemaType", null);
    }

    private static void writeSimple(PayloadWriter writer, SchemaType.SimpleType simple) {
        switch (simple) {
            case STRING -> writer.u8(0x21);
            case BIG_DECIMAL -> writer.u8(0x22);
            case BIG_INTEGER -> writer.u8(0x23);
            case UUID -> writer.u8(0x24);
            case BYTE_ARRAY -> writer.u8(0x25);
            case ENUM -> writer.u8(0x26);
            case INSTANT -> writer.u8(0x27);
            case DURATION -> writer.u8(0x28);
            case PERIOD -> writer.u8(0x29);
            case LOCAL_DATE -> writer.u8(0x2A);
            case LOCAL_DATE_TIME -> writer.u8(0x2B);
            case LOCAL_TIME -> writer.u8(0x2C);
            case OFFSET_DATE_TIME -> writer.u8(0x2D);
            case OFFSET_TIME -> writer.u8(0x2E);
            case ZONED_DATE_TIME -> writer.u8(0x2F);
            case ZONE_ID -> writer.u8(0x30);
            case ZONE_OFFSET -> writer.u8(0x31);
            case OPAQUE -> writer.u8(0x32);
            case OID_REFERENCE -> throw CodecFailures.unknownTag(
                    0x7F, "the deprecated targetless OID-reference token", null);
        }
    }

    static SchemaType readType(PayloadReader reader) {
        return readType(reader, 0);
    }

    private static SchemaType readType(PayloadReader reader, int depth) {
        long offset = reader.position();
        int tag = reader.u8();
        switch (tag) {
            case 0x01 -> {
                return SchemaType.PrimitiveType.BOOLEAN;
            }
            case 0x02 -> {
                return SchemaType.PrimitiveType.BYTE;
            }
            case 0x03 -> {
                return SchemaType.PrimitiveType.SHORT;
            }
            case 0x04 -> {
                return SchemaType.PrimitiveType.INT;
            }
            case 0x05 -> {
                return SchemaType.PrimitiveType.LONG;
            }
            case 0x06 -> {
                return SchemaType.PrimitiveType.FLOAT;
            }
            case 0x07 -> {
                return SchemaType.PrimitiveType.DOUBLE;
            }
            case 0x08 -> {
                return SchemaType.PrimitiveType.CHAR;
            }
            case 0x11 -> {
                return SchemaType.BoxedType.BOOLEAN;
            }
            case 0x12 -> {
                return SchemaType.BoxedType.BYTE;
            }
            case 0x13 -> {
                return SchemaType.BoxedType.SHORT;
            }
            case 0x14 -> {
                return SchemaType.BoxedType.INT;
            }
            case 0x15 -> {
                return SchemaType.BoxedType.LONG;
            }
            case 0x16 -> {
                return SchemaType.BoxedType.FLOAT;
            }
            case 0x17 -> {
                return SchemaType.BoxedType.DOUBLE;
            }
            case 0x18 -> {
                return SchemaType.BoxedType.CHARACTER;
            }
            case 0x21 -> {
                return SchemaType.SimpleType.STRING;
            }
            case 0x22 -> {
                return SchemaType.SimpleType.BIG_DECIMAL;
            }
            case 0x23 -> {
                return SchemaType.SimpleType.BIG_INTEGER;
            }
            case 0x24 -> {
                return SchemaType.SimpleType.UUID;
            }
            case 0x25 -> {
                return SchemaType.SimpleType.BYTE_ARRAY;
            }
            case 0x26 -> {
                return SchemaType.SimpleType.ENUM;
            }
            case 0x27 -> {
                return SchemaType.SimpleType.INSTANT;
            }
            case 0x28 -> {
                return SchemaType.SimpleType.DURATION;
            }
            case 0x29 -> {
                return SchemaType.SimpleType.PERIOD;
            }
            case 0x2A -> {
                return SchemaType.SimpleType.LOCAL_DATE;
            }
            case 0x2B -> {
                return SchemaType.SimpleType.LOCAL_DATE_TIME;
            }
            case 0x2C -> {
                return SchemaType.SimpleType.LOCAL_TIME;
            }
            case 0x2D -> {
                return SchemaType.SimpleType.OFFSET_DATE_TIME;
            }
            case 0x2E -> {
                return SchemaType.SimpleType.OFFSET_TIME;
            }
            case 0x2F -> {
                return SchemaType.SimpleType.ZONED_DATE_TIME;
            }
            case 0x30 -> {
                return SchemaType.SimpleType.ZONE_ID;
            }
            case 0x31 -> {
                return SchemaType.SimpleType.ZONE_OFFSET;
            }
            case 0x32 -> {
                return SchemaType.SimpleType.OPAQUE;
            }
            case 0x40 -> {
                long target = PayloadCodec.readPositiveIdentity(reader, "reference target Class ID");
                return new SchemaType.ReferenceType(ClassId.of(target));
            }
            case 0x50 -> {
                requireRecursionDepth(depth, offset);
                return new SchemaType.ArrayType(readType(reader, depth + 1));
            }
            case 0x51 -> {
                requireRecursionDepth(depth, offset);
                return new SchemaType.ListType(readType(reader, depth + 1));
            }
            case 0x52 -> {
                requireRecursionDepth(depth, offset);
                return new SchemaType.SetType(readType(reader, depth + 1));
            }
            case 0x53 -> {
                requireRecursionDepth(depth, offset);
                return new SchemaType.OptionalType(readType(reader, depth + 1));
            }
            case 0x54 -> {
                requireRecursionDepth(depth, offset);
                SchemaType key = readType(reader, depth + 1);
                return new SchemaType.MapType(key, readType(reader, depth + 1));
            }
            case 0x7F -> throw CodecFailures.unknownTag(
                    tag, "the deprecated targetless OID-reference token", offset);
            default -> throw CodecFailures.unknownTag(tag, "a version-1 SchemaType tag", offset);
        }
    }

    private static void requireRecursionDepth(int depth, Long offset) {
        if (depth >= MAX_NESTING_DEPTH) {
            throw CodecFailures.tooDeep(offset);
        }
    }
}
