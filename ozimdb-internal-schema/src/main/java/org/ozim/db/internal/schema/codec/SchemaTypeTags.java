package org.ozim.db.internal.schema.codec;

import org.ozim.db.api.schema.SchemaType;

/**
 * The scalar {@code SchemaType} tag table of version 1.
 *
 * <p>The table is bidirectional and closed. A version-1 type outside the scalar
 * grammar is rejected as outside the grammar; a byte outside the version-1
 * tables is fatal.</p>
 */
final class SchemaTypeTags {

    private SchemaTypeTags() {
    }

    @SuppressWarnings("deprecation")
    static int tagOf(SchemaType type) {
        if (type instanceof SchemaType.PrimitiveType primitive) {
            return switch (primitive) {
                case BOOLEAN -> 0x01;
                case BYTE -> 0x02;
                case SHORT -> 0x03;
                case INT -> 0x04;
                case LONG -> 0x05;
                case FLOAT -> 0x06;
                case DOUBLE -> 0x07;
                case CHAR -> 0x08;
            };
        }
        if (type instanceof SchemaType.BoxedType boxed) {
            return switch (boxed) {
                case BOOLEAN -> 0x11;
                case BYTE -> 0x12;
                case SHORT -> 0x13;
                case INT -> 0x14;
                case LONG -> 0x15;
                case FLOAT -> 0x16;
                case DOUBLE -> 0x17;
                case CHARACTER -> 0x18;
            };
        }
        if (type instanceof SchemaType.SimpleType simple) {
            return switch (simple) {
                case STRING -> 0x21;
                case BIG_DECIMAL -> 0x22;
                case BIG_INTEGER -> 0x23;
                case UUID -> 0x24;
                case BYTE_ARRAY -> 0x25;
                case ENUM -> 0x26;
                case OID_REFERENCE -> throw CodecFailures.unknownTag(
                        0x7F, "the deprecated targetless OID-reference token", null);
                case INSTANT, DURATION, PERIOD, LOCAL_DATE, LOCAL_DATE_TIME, LOCAL_TIME,
                        OFFSET_DATE_TIME, OFFSET_TIME, ZONED_DATE_TIME, ZONE_ID, ZONE_OFFSET, OPAQUE ->
                        throw CodecFailures.outsideScalarGrammar(
                                "the SchemaType " + simple + " is outside the scalar grammar", null);
            };
        }
        throw CodecFailures.outsideScalarGrammar(
                "the SchemaType " + type + " is outside the scalar grammar", null);
    }

    static SchemaType ofTag(int tag, long offset) {
        return switch (tag) {
            case 0x01 -> SchemaType.PrimitiveType.BOOLEAN;
            case 0x02 -> SchemaType.PrimitiveType.BYTE;
            case 0x03 -> SchemaType.PrimitiveType.SHORT;
            case 0x04 -> SchemaType.PrimitiveType.INT;
            case 0x05 -> SchemaType.PrimitiveType.LONG;
            case 0x06 -> SchemaType.PrimitiveType.FLOAT;
            case 0x07 -> SchemaType.PrimitiveType.DOUBLE;
            case 0x08 -> SchemaType.PrimitiveType.CHAR;
            case 0x11 -> SchemaType.BoxedType.BOOLEAN;
            case 0x12 -> SchemaType.BoxedType.BYTE;
            case 0x13 -> SchemaType.BoxedType.SHORT;
            case 0x14 -> SchemaType.BoxedType.INT;
            case 0x15 -> SchemaType.BoxedType.LONG;
            case 0x16 -> SchemaType.BoxedType.FLOAT;
            case 0x17 -> SchemaType.BoxedType.DOUBLE;
            case 0x18 -> SchemaType.BoxedType.CHARACTER;
            case 0x21 -> SchemaType.SimpleType.STRING;
            case 0x22 -> SchemaType.SimpleType.BIG_DECIMAL;
            case 0x23 -> SchemaType.SimpleType.BIG_INTEGER;
            case 0x24 -> SchemaType.SimpleType.UUID;
            case 0x25 -> SchemaType.SimpleType.BYTE_ARRAY;
            case 0x26 -> SchemaType.SimpleType.ENUM;
            case 0x27, 0x28, 0x29, 0x2A, 0x2B, 0x2C, 0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x32,
                    0x40, 0x50, 0x51, 0x52, 0x53, 0x54 ->
                    throw CodecFailures.outsideScalarGrammar(
                            "the SchemaType tag 0x" + CodecFailures.twoHex(tag)
                                    + " is outside the scalar grammar",
                            offset);
            case 0x7F -> throw CodecFailures.unknownTag(
                    tag, "the deprecated targetless OID-reference token", offset);
            default -> throw CodecFailures.unknownTag(tag, "a version-1 SchemaType tag", offset);
        };
    }
}
