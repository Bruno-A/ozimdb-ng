package org.ozim.db.internal.schema.codec;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * The scalar {@code IRValue} grammar of the version-1 codec.
 *
 * <p>Encoding canonicalises NaN and rejects values that cannot be represented in
 * their declared width or plain decimal form. Decoding validates the tag, the
 * width, the canonical form, and the value against the expected
 * {@code SchemaType} before returning anything.</p>
 */
final class ScalarValueCodec {

    /** The text prefix a value may not start with. */
    private static final String BYTE_ORDER_MARK = "\uFEFF";

    private ScalarValueCodec() {
    }

    static byte[] encodeValue(IRValue value) {
        Objects.requireNonNull(value, "IRValue cannot be null");
        PayloadWriter writer = new PayloadWriter(32);
        writeValue(writer, value);
        return writer.toByteArray();
    }

    static IRValue decodeValue(byte[] encoded, SchemaType expectedType) {
        Objects.requireNonNull(encoded, "Encoded IRValue cannot be null");
        Objects.requireNonNull(expectedType, "Expected SchemaType cannot be null");
        if (ValueFamily.of(expectedType) == null) {
            throw CodecFailures.outsideScalarGrammar(
                    "the SchemaType " + expectedType + " is outside the scalar grammar", null);
        }
        PayloadReader reader = new PayloadReader(encoded);
        IRValue value = readValue(reader, expectedType);
        if (reader.hasRemaining()) {
            throw CodecFailures.trailingBytes(reader.position(), "a single scalar value");
        }
        return value;
    }

    static void writeValue(PayloadWriter writer, IRValue value) {
        if (value instanceof IRValue.NullValue) {
            writer.u8(0x00);
            return;
        }
        if (value instanceof IRValue.BooleanValue booleanValue) {
            writer.u8(0x01).u8(booleanValue.value() ? 1 : 0);
            return;
        }
        if (value instanceof IRValue.IntegralValue integral) {
            writeIntegral(writer, integral);
            return;
        }
        if (value instanceof IRValue.FloatingValue floating) {
            writeFloating(writer, floating);
            return;
        }
        if (value instanceof IRValue.DecimalValue decimal) {
            writeDecimal(writer, decimal);
            return;
        }
        if (value instanceof IRValue.StringValue string) {
            writer.u8(0x05);
            writeText(writer, string.value());
            return;
        }
        if (value instanceof IRValue.EnumValue enumValue) {
            writer.u8(0x06);
            writeText(writer, enumValue.value());
            return;
        }
        if (value instanceof IRValue.UuidValue uuid) {
            writer.u8(0x07);
            writeUuid(writer, uuid.value());
            return;
        }
        if (value instanceof IRValue.BytesValue bytes) {
            writer.u8(0x08);
            writeBlob(writer, bytes.value());
            return;
        }
        throw CodecFailures.outsideScalarGrammar(
                "the IRValue tag of " + value.getClass().getSimpleName() + " is outside the scalar grammar", null);
    }

    static IRValue readValue(PayloadReader reader, SchemaType expected) {
        long offset = reader.position();
        int tag = reader.u8();
        ValueFamily family = ValueFamily.of(expected);
        if (family == null) {
            throw CodecFailures.outsideScalarGrammar(
                    "the SchemaType " + expected + " is outside the scalar grammar", offset);
        }
        return switch (tag) {
            case 0x00 -> readNull(expected, offset);
            case 0x01 -> readBoolean(reader, family, offset);
            case 0x02 -> readIntegral(reader, family, offset);
            case 0x03 -> readFloating(reader, family, offset);
            case 0x04 -> readDecimal(reader, family, offset);
            case 0x05 -> readString(reader, family, offset);
            case 0x06 -> readEnum(reader, family, offset);
            case 0x07 -> readUuid(reader, family, offset);
            case 0x08 -> readBytes(reader, family, offset);
            case 0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x10, 0x11 -> throw CodecFailures.outsideScalarGrammar(
                    "the IRValue tag 0x" + CodecFailures.twoHex(tag) + " is outside the scalar grammar", offset);
            default -> throw CodecFailures.unknownTag(tag, "a version-1 IRValue tag", offset);
        };
    }

    static void writeText(PayloadWriter writer, String text) {
        byte[] bytes = encodeText(text);
        writer.u32(bytes.length).raw(bytes);
    }

    static String readText(PayloadReader reader) {
        long offset = reader.position();
        long length = reader.u32();
        if (length > Integer.MAX_VALUE) {
            throw CodecFailures.lengthOutOfRange("A text length exceeds the addressable range", offset);
        }
        byte[] bytes = reader.raw((int) length);
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        String text;
        try {
            text = decoder.decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException exception) {
            throw CodecFailures.invalidText(
                    "Text must be strict UTF-8 without invalid or surrogate encodings", exception);
        }
        if (text.startsWith(BYTE_ORDER_MARK)) {
            throw CodecFailures.invalidText("A text value must not begin with a byte-order mark", null);
        }
        return text;
    }

    private static IRValue readNull(SchemaType expected, long offset) {
        if (expected instanceof SchemaType.PrimitiveType) {
            throw CodecFailures.failure(
                    SchemaValueCodecFailure.VALUE_TYPE_MISMATCH,
                    "A null value is invalid for the primitive SchemaType " + expected,
                    offset,
                    "a non-null primitive value",
                    "null",
                    null);
        }
        return IRValue.NullValue.INSTANCE;
    }

    private static IRValue readBoolean(PayloadReader reader, ValueFamily family, long offset) {
        if (family != ValueFamily.BOOLEAN) {
            throw CodecFailures.mismatch(
                    "the boolean tag does not match the SchemaType family " + family, offset);
        }
        long valueOffset = reader.position();
        int raw = reader.u8();
        if (raw > 1) {
            throw CodecFailures.failure(
                    SchemaValueCodecFailure.VALUE_OUT_OF_RANGE,
                    "A boolean value is exactly 00 or 01",
                    valueOffset,
                    "00 or 01",
                    "0x" + CodecFailures.twoHex(raw),
                    null);
        }
        return new IRValue.BooleanValue(raw == 1);
    }

    private static IRValue readIntegral(PayloadReader reader, ValueFamily family, long offset) {
        IRValue.IntegralWidth width = family.integralWidth();
        if (width == null) {
            throw CodecFailures.mismatch(
                    "the integral tag does not match the SchemaType family " + family, offset);
        }
        long widthOffset = reader.position();
        int encodedWidth = reader.u8();
        if (encodedWidth != 1 && encodedWidth != 2 && encodedWidth != 4 && encodedWidth != 8) {
            throw CodecFailures.invalidWidth(encodedWidth, widthOffset);
        }
        int expectedWidth = width == IRValue.IntegralWidth.BYTE ? 1
                : width == IRValue.IntegralWidth.SHORT ? 2
                : width == IRValue.IntegralWidth.LONG ? 8
                : 4;
        if (encodedWidth != expectedWidth) {
            throw CodecFailures.mismatch(
                    "the integral width " + encodedWidth + " does not match the " + width
                            + " SchemaType width " + expectedWidth,
                    widthOffset);
        }
        long valueOffset = reader.position();
        long value = switch (encodedWidth) {
            case 1 -> (byte) reader.u8();
            case 2 -> (short) reader.u16();
            case 4 -> width == IRValue.IntegralWidth.CHAR ? reader.u32() : reader.i32();
            default -> reader.i64();
        };
        if (width == IRValue.IntegralWidth.CHAR) {
            requireUnicodeScalar(value, valueOffset);
        }
        return new IRValue.IntegralValue(width, value);
    }

    private static IRValue readFloating(PayloadReader reader, ValueFamily family, long offset) {
        if (family != ValueFamily.FLOAT && family != ValueFamily.DOUBLE) {
            throw CodecFailures.mismatch(
                    "the floating tag does not match the SchemaType family " + family, offset);
        }
        long widthOffset = reader.position();
        int encodedWidth = reader.u8();
        if (encodedWidth != 4 && encodedWidth != 8) {
            throw CodecFailures.invalidWidth(encodedWidth, widthOffset);
        }
        int expectedWidth = family == ValueFamily.FLOAT ? 4 : 8;
        if (encodedWidth != expectedWidth) {
            throw CodecFailures.mismatch(
                    "the floating width " + encodedWidth + " does not match the " + family
                            + " SchemaType width " + expectedWidth,
                    widthOffset);
        }
        long valueOffset = reader.position();
        if (encodedWidth == 4) {
            int bits = (int) reader.u32();
            if ((bits & 0x7FFFFFFF) > 0x7F800000 && bits != 0x7FC00000) {
                throw CodecFailures.noncanonicalNan("0x7fc00000", "0x" + Integer.toHexString(bits), valueOffset);
            }
            return new IRValue.FloatingValue(IRValue.FloatingWidth.FLOAT, Float.intBitsToFloat(bits));
        }
        long bits = reader.u64();
        if ((bits & Long.MAX_VALUE) > 0x7FF0000000000000L && bits != 0x7FF8000000000000L) {
            throw CodecFailures.noncanonicalNan(
                    "0x7ff8000000000000", "0x" + Long.toHexString(bits), valueOffset);
        }
        return new IRValue.FloatingValue(IRValue.FloatingWidth.DOUBLE, Double.longBitsToDouble(bits));
    }

    private static IRValue readDecimal(PayloadReader reader, ValueFamily family, long offset) {
        if (family != ValueFamily.BIG_DECIMAL && family != ValueFamily.BIG_INTEGER) {
            throw CodecFailures.mismatch(
                    "the decimal tag does not match the SchemaType family " + family, offset);
        }
        long kindOffset = reader.position();
        int encodedKind = reader.u8();
        if (encodedKind != 1 && encodedKind != 2) {
            throw CodecFailures.unknownTag(encodedKind, "a decimal kind", kindOffset);
        }
        IRValue.DecimalKind expectedKind = family == ValueFamily.BIG_DECIMAL
                ? IRValue.DecimalKind.BIG_DECIMAL
                : IRValue.DecimalKind.BIG_INTEGER;
        IRValue.DecimalKind actualKind = encodedKind == 1
                ? IRValue.DecimalKind.BIG_DECIMAL
                : IRValue.DecimalKind.BIG_INTEGER;
        if (actualKind != expectedKind) {
            throw CodecFailures.mismatch(
                    "the decimal kind " + actualKind + " does not match the " + expectedKind + " SchemaType",
                    kindOffset);
        }
        long textOffset = reader.position();
        String text = readText(reader);
        if (expectedKind == IRValue.DecimalKind.BIG_DECIMAL) {
            BigDecimal value;
            try {
                value = new BigDecimal(text);
            } catch (NumberFormatException exception) {
                throw CodecFailures.noncanonicalDecimal(
                        "a plain decimal number", text, textOffset, exception);
            }
            if (!value.toPlainString().equals(text)) {
                throw CodecFailures.noncanonicalDecimal(
                        "the plain form " + value.toPlainString(), text, textOffset, null);
            }
            return new IRValue.DecimalValue(IRValue.DecimalKind.BIG_DECIMAL, value);
        }
        BigInteger value;
        try {
            value = new BigInteger(text);
        } catch (NumberFormatException exception) {
            throw CodecFailures.noncanonicalDecimal("a canonical integer", text, textOffset, exception);
        }
        if (!value.toString().equals(text)) {
            throw CodecFailures.noncanonicalDecimal(
                    "the canonical integer " + value, text, textOffset, null);
        }
        return new IRValue.DecimalValue(IRValue.DecimalKind.BIG_INTEGER, value);
    }

    private static IRValue readString(PayloadReader reader, ValueFamily family, long offset) {
        if (family != ValueFamily.STRING) {
            throw CodecFailures.mismatch(
                    "the string tag does not match the SchemaType family " + family, offset);
        }
        return new IRValue.StringValue(readText(reader));
    }

    private static IRValue readEnum(PayloadReader reader, ValueFamily family, long offset) {
        if (family != ValueFamily.ENUM) {
            throw CodecFailures.mismatch(
                    "the enum tag does not match the SchemaType family " + family, offset);
        }
        return new IRValue.EnumValue(readText(reader));
    }

    private static IRValue readUuid(PayloadReader reader, ValueFamily family, long offset) {
        if (family != ValueFamily.UUID) {
            throw CodecFailures.mismatch(
                    "the UUID tag does not match the SchemaType family " + family, offset);
        }
        return new IRValue.UuidValue(new UUID(reader.u64(), reader.u64()));
    }

    private static IRValue readBytes(PayloadReader reader, ValueFamily family, long offset) {
        if (family != ValueFamily.BYTE_ARRAY) {
            throw CodecFailures.mismatch(
                    "the byte-array tag does not match the SchemaType family " + family, offset);
        }
        long lengthOffset = reader.position();
        long length = reader.u32();
        if (length > Integer.MAX_VALUE) {
            throw CodecFailures.lengthOutOfRange(
                    "A blob length exceeds the addressable range", lengthOffset);
        }
        return new IRValue.BytesValue(reader.raw((int) length));
    }

    private static void writeIntegral(PayloadWriter writer, IRValue.IntegralValue integral) {
        writer.u8(0x02);
        switch (integral.width()) {
            case BYTE -> {
                requireIntegerRange(integral.value(), Byte.MIN_VALUE, Byte.MAX_VALUE, "BYTE");
                writer.u8(1).u8((int) integral.value());
            }
            case SHORT -> {
                requireIntegerRange(integral.value(), Short.MIN_VALUE, Short.MAX_VALUE, "SHORT");
                writer.u8(2).u16((int) integral.value());
            }
            case INT -> {
                requireIntegerRange(integral.value(), Integer.MIN_VALUE, Integer.MAX_VALUE, "INT");
                writer.u8(4).u32(integral.value());
            }
            case LONG -> writer.u8(8).u64(integral.value());
            case CHAR -> {
                requireUnicodeScalar(integral.value(), null);
                writer.u8(4).u32(integral.value());
            }
        }
    }

    private static void writeFloating(PayloadWriter writer, IRValue.FloatingValue floating) {
        writer.u8(0x03);
        if (floating.width() == IRValue.FloatingWidth.FLOAT) {
            if (Double.isNaN(floating.value())) {
                writer.u8(4).u32(0x7FC00000L);
                return;
            }
            float narrowed = (float) floating.value();
            if ((double) narrowed != floating.value()) {
                throw CodecFailures.outOfRange(
                        "A FLOAT value must be exactly representable as a binary32 value, but "
                                + floating.value() + " is not",
                        null);
            }
            writer.u8(4).u32(Integer.toUnsignedLong(Float.floatToRawIntBits(narrowed)));
            return;
        }
        long bits = Double.isNaN(floating.value())
                ? 0x7FF8000000000000L
                : Double.doubleToRawLongBits(floating.value());
        writer.u8(8).u64(bits);
    }

    private static void writeDecimal(PayloadWriter writer, IRValue.DecimalValue decimal) {
        writer.u8(0x04);
        if (decimal.kind() == IRValue.DecimalKind.BIG_DECIMAL) {
            BigDecimal value = (BigDecimal) decimal.value();
            String text = value.toPlainString();
            if (!new BigDecimal(text).equals(value)) {
                throw CodecFailures.outOfRange(
                        "A BigDecimal must have a plain form that preserves its scale, but "
                                + value + " does not",
                        null);
            }
            writer.u8(1);
            writeText(writer, text);
            return;
        }
        writer.u8(2);
        writeText(writer, ((BigInteger) decimal.value()).toString());
    }

    private static void writeUuid(PayloadWriter writer, UUID uuid) {
        writer.u64(uuid.getMostSignificantBits()).u64(uuid.getLeastSignificantBits());
    }

    private static void writeBlob(PayloadWriter writer, byte[] bytes) {
        writer.u32(bytes.length).raw(bytes);
    }

    private static byte[] encodeText(String text) {
        if (text.startsWith(BYTE_ORDER_MARK)) {
            throw CodecFailures.invalidText("A text value must not begin with a byte-order mark", null);
        }
        CharsetEncoder encoder = StandardCharsets.UTF_8.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            ByteBuffer buffer = encoder.encode(CharBuffer.wrap(text));
            byte[] bytes = new byte[buffer.remaining()];
            buffer.get(bytes);
            return bytes;
        } catch (CharacterCodingException exception) {
            throw CodecFailures.invalidText(
                    "Text must be well-formed Unicode without unpaired surrogates", exception);
        }
    }

    private static void requireIntegerRange(long value, long minimum, long maximum, String width) {
        if (value < minimum || value > maximum) {
            throw CodecFailures.outOfRange(
                    "An " + width + " value is " + minimum + ".." + maximum + " but was " + value, null);
        }
    }

    private static void requireUnicodeScalar(long value, Long offset) {
        if (value < 0 || value > 0x10FFFF || (value >= 0xD800 && value <= 0xDFFF)) {
            throw CodecFailures.failure(
                    SchemaValueCodecFailure.VALUE_OUT_OF_RANGE,
                    "A CHAR value is a Unicode scalar value in 0..0x10FFFF excluding surrogates",
                    offset,
                    "a Unicode scalar value",
                    Long.toString(value),
                    null);
        }
    }
}
