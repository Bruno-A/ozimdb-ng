package org.ozimdb.fixture;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.ozim.db.api.Oid;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.internal.schema.codec.DecodedDelete;
import org.ozim.db.internal.schema.codec.DecodedObject;
import org.ozim.db.internal.schema.codec.DecodedSchemaDefine;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;
import org.ozim.db.internal.storage.log.LogRecord;
import org.ozim.db.internal.storage.log.LogScan;
import org.ozim.db.internal.storage.log.LogTransaction;
import org.ozim.db.internal.storage.log.MutationLog;
import org.ozim.db.internal.storage.log.MutationRecord;
import org.ozim.db.internal.storage.log.RecordType;
import org.ozim.db.internal.storage.seam.NioDurableStorage;

/**
 * The scalar-codec scenarios of the mutation-log acceptance fixture.
 *
 * <p>Every scenario prints contract-level {@code key=value} lines, including raw
 * hex and failure names, so the acceptance tests assert the Schema Value Binary
 * Codec contract itself rather than the production encoder's own output.</p>
 */
final class CodecScenarios {

    private static final List<Vector> SCALAR_VECTORS = List.of(
            vector("null", SchemaType.BoxedType.INT, IRValue.NullValue.INSTANCE),
            vector("boolean.true", SchemaType.PrimitiveType.BOOLEAN, new IRValue.BooleanValue(true)),
            vector("boolean.false", SchemaType.PrimitiveType.BOOLEAN, new IRValue.BooleanValue(false)),
            vector("integral.byte.min", SchemaType.PrimitiveType.BYTE, integral(IRValue.IntegralWidth.BYTE, -128)),
            vector("integral.byte.max", SchemaType.PrimitiveType.BYTE, integral(IRValue.IntegralWidth.BYTE, 127)),
            vector("integral.byte.minus-one", SchemaType.PrimitiveType.BYTE, integral(IRValue.IntegralWidth.BYTE, -1)),
            vector("integral.short.min", SchemaType.PrimitiveType.SHORT, integral(IRValue.IntegralWidth.SHORT, -32768)),
            vector("integral.short.max", SchemaType.PrimitiveType.SHORT, integral(IRValue.IntegralWidth.SHORT, 32767)),
            vector("integral.short.minus-two", SchemaType.PrimitiveType.SHORT, integral(IRValue.IntegralWidth.SHORT, -2)),
            vector("integral.int.min", SchemaType.PrimitiveType.INT, integral(IRValue.IntegralWidth.INT, -2147483648L)),
            vector("integral.int.max", SchemaType.PrimitiveType.INT, integral(IRValue.IntegralWidth.INT, 2147483647L)),
            vector("integral.int.minus-three", SchemaType.PrimitiveType.INT, integral(IRValue.IntegralWidth.INT, -3)),
            vector("integral.long.min", SchemaType.PrimitiveType.LONG,
                    integral(IRValue.IntegralWidth.LONG, Long.MIN_VALUE)),
            vector("integral.long.max", SchemaType.PrimitiveType.LONG,
                    integral(IRValue.IntegralWidth.LONG, Long.MAX_VALUE)),
            vector("integral.long.minus-four", SchemaType.PrimitiveType.LONG,
                    integral(IRValue.IntegralWidth.LONG, -4)),
            vector("integral.char.letter", SchemaType.PrimitiveType.CHAR, integral(IRValue.IntegralWidth.CHAR, 'A')),
            vector("integral.char.emoji", SchemaType.PrimitiveType.CHAR,
                    integral(IRValue.IntegralWidth.CHAR, 0x1F600)),
            vector("integral.char.max", SchemaType.PrimitiveType.CHAR,
                    integral(IRValue.IntegralWidth.CHAR, 0x10FFFF)),
            vector("floating.float.one-and-half", SchemaType.PrimitiveType.FLOAT,
                    floating(IRValue.FloatingWidth.FLOAT, 1.5)),
            vector("floating.float.positive-zero", SchemaType.PrimitiveType.FLOAT,
                    floating(IRValue.FloatingWidth.FLOAT, 0.0)),
            vector("floating.float.negative-zero", SchemaType.PrimitiveType.FLOAT,
                    floating(IRValue.FloatingWidth.FLOAT, -0.0)),
            vector("floating.float.positive-infinity", SchemaType.PrimitiveType.FLOAT,
                    floating(IRValue.FloatingWidth.FLOAT, Double.POSITIVE_INFINITY)),
            vector("floating.float.negative-infinity", SchemaType.PrimitiveType.FLOAT,
                    floating(IRValue.FloatingWidth.FLOAT, Double.NEGATIVE_INFINITY)),
            vector("floating.float.nan", SchemaType.PrimitiveType.FLOAT,
                    floating(IRValue.FloatingWidth.FLOAT, Double.NaN)),
            vector("floating.double.one-and-half", SchemaType.PrimitiveType.DOUBLE,
                    floating(IRValue.FloatingWidth.DOUBLE, 1.5)),
            vector("floating.double.positive-zero", SchemaType.PrimitiveType.DOUBLE,
                    floating(IRValue.FloatingWidth.DOUBLE, 0.0)),
            vector("floating.double.negative-zero", SchemaType.PrimitiveType.DOUBLE,
                    floating(IRValue.FloatingWidth.DOUBLE, -0.0)),
            vector("floating.double.positive-infinity", SchemaType.PrimitiveType.DOUBLE,
                    floating(IRValue.FloatingWidth.DOUBLE, Double.POSITIVE_INFINITY)),
            vector("floating.double.negative-infinity", SchemaType.PrimitiveType.DOUBLE,
                    floating(IRValue.FloatingWidth.DOUBLE, Double.NEGATIVE_INFINITY)),
            vector("floating.double.nan", SchemaType.PrimitiveType.DOUBLE,
                    floating(IRValue.FloatingWidth.DOUBLE, Double.NaN)),
            vector("floating.double.nan-payload", SchemaType.PrimitiveType.DOUBLE,
                    floating(IRValue.FloatingWidth.DOUBLE, Double.longBitsToDouble(0x7FF8000000000001L))),
            vector("decimal.big-decimal.one-point-one-zero", SchemaType.SimpleType.BIG_DECIMAL,
                    decimal(IRValue.DecimalKind.BIG_DECIMAL, new BigDecimal("1.10"))),
            vector("decimal.big-decimal.zero", SchemaType.SimpleType.BIG_DECIMAL,
                    decimal(IRValue.DecimalKind.BIG_DECIMAL, new BigDecimal("0"))),
            vector("decimal.big-decimal.negative-thousandth", SchemaType.SimpleType.BIG_DECIMAL,
                    decimal(IRValue.DecimalKind.BIG_DECIMAL, new BigDecimal("-0.001"))),
            vector("decimal.big-decimal.negative-scale-thousand", SchemaType.SimpleType.BIG_DECIMAL,
                    decimal(IRValue.DecimalKind.BIG_DECIMAL, new BigDecimal("1E+3"))),
            vector("decimal.big-decimal.negative-scale-zero", SchemaType.SimpleType.BIG_DECIMAL,
                    decimal(IRValue.DecimalKind.BIG_DECIMAL, new BigDecimal("0E+3"))),
            vector("decimal.big-decimal.positive-scale-tiny", SchemaType.SimpleType.BIG_DECIMAL,
                    decimal(IRValue.DecimalKind.BIG_DECIMAL, new BigDecimal("1E-7"))),
            vector("decimal.big-integer.minus-forty-two", SchemaType.SimpleType.BIG_INTEGER,
                    decimal(IRValue.DecimalKind.BIG_INTEGER, new BigInteger("-42"))),
            vector("decimal.big-integer.zero", SchemaType.SimpleType.BIG_INTEGER,
                    decimal(IRValue.DecimalKind.BIG_INTEGER, BigInteger.ZERO)),
            vector("string.empty", SchemaType.SimpleType.STRING, new IRValue.StringValue("")),
            vector("string.hello-e-acute", SchemaType.SimpleType.STRING, new IRValue.StringValue("h\u00e9llo")),
            vector("string.emoji", SchemaType.SimpleType.STRING, new IRValue.StringValue("\uD83D\uDE00")),
            vector("string.embedded-bom", SchemaType.SimpleType.STRING, new IRValue.StringValue("a\uFEFFb")),
            vector("enum.green", SchemaType.SimpleType.ENUM, new IRValue.EnumValue("GREEN")),
            vector("uuid.sample", SchemaType.SimpleType.UUID,
                    new IRValue.UuidValue(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"))),
            vector("uuid.zero", SchemaType.SimpleType.UUID, new IRValue.UuidValue(new UUID(0, 0))),
            vector("bytes.empty", SchemaType.SimpleType.BYTE_ARRAY, new IRValue.BytesValue(new byte[0])),
            vector("bytes.two", SchemaType.SimpleType.BYTE_ARRAY,
                    new IRValue.BytesValue(new byte[] {0x00, (byte) 0xFF})),
            vector("bytes.three", SchemaType.SimpleType.BYTE_ARRAY,
                    new IRValue.BytesValue(new byte[] {0x01, 0x02, 0x03})));

    private static final List<Vector> FULL_VECTORS = List.of(
            vector("temporal.instant.epoch", SchemaType.SimpleType.INSTANT,
                    new IRValue.TemporalValue(IRValue.TemporalKind.INSTANT, Instant.EPOCH)),
            vector("temporal.instant.sample", SchemaType.SimpleType.INSTANT,
                    new IRValue.TemporalValue(IRValue.TemporalKind.INSTANT, Instant.ofEpochSecond(1, 1))),
            vector("temporal.duration.minus-half-second", SchemaType.SimpleType.DURATION,
                    new IRValue.TemporalValue(
                            IRValue.TemporalKind.DURATION, Duration.ofSeconds(-1, 500_000_000L))),
            vector("temporal.period.sample", SchemaType.SimpleType.PERIOD,
                    new IRValue.TemporalValue(IRValue.TemporalKind.PERIOD, Period.of(1, -2, 30))),
            vector("temporal.local-date", SchemaType.SimpleType.LOCAL_DATE,
                    new IRValue.TemporalValue(
                            IRValue.TemporalKind.LOCAL_DATE, LocalDate.of(2024, 2, 29))),
            vector("temporal.local-time", SchemaType.SimpleType.LOCAL_TIME,
                    new IRValue.TemporalValue(IRValue.TemporalKind.LOCAL_TIME,
                            LocalTime.of(23, 59, 58, 123456789))),
            vector("temporal.local-date-time", SchemaType.SimpleType.LOCAL_DATE_TIME,
                    new IRValue.TemporalValue(IRValue.TemporalKind.LOCAL_DATE_TIME,
                            LocalDateTime.of(2024, 2, 29, 23, 59, 58, 123456789))),
            vector("temporal.zone-offset", SchemaType.SimpleType.ZONE_OFFSET,
                    new IRValue.TemporalValue(
                            IRValue.TemporalKind.ZONE_OFFSET, ZoneOffset.ofTotalSeconds(-18000))),
            vector("temporal.offset-time", SchemaType.SimpleType.OFFSET_TIME,
                    new IRValue.TemporalValue(IRValue.TemporalKind.OFFSET_TIME,
                            OffsetTime.of(LocalTime.of(12, 0), ZoneOffset.ofHours(2)))),
            vector("temporal.zone-id", SchemaType.SimpleType.ZONE_ID,
                    new IRValue.TemporalValue(IRValue.TemporalKind.ZONE_ID, ZoneId.of("UTC"))),
            vector("temporal.zoned-date-time", SchemaType.SimpleType.ZONED_DATE_TIME,
                    new IRValue.TemporalValue(IRValue.TemporalKind.ZONED_DATE_TIME,
                            ZonedDateTime.ofStrict(LocalDateTime.of(2024, 1, 1, 12, 0),
                                    ZoneOffset.ofHours(1), ZoneId.of("Europe/Paris")))),
            vector("array.int", new SchemaType.ArrayType(SchemaType.PrimitiveType.INT),
                    new IRValue.ArrayValue(List.of(
                            integral(IRValue.IntegralWidth.INT, 1),
                            integral(IRValue.IntegralWidth.INT, -2)))),
            vector("array.byte-array", new SchemaType.ArrayType(SchemaType.SimpleType.BYTE_ARRAY),
                    new IRValue.ArrayValue(List.of(
                            new IRValue.BytesValue(new byte[] {0x00, (byte) 0xFF})))),
            vector("array.null-boxed-element", new SchemaType.ArrayType(SchemaType.BoxedType.INT),
                    new IRValue.ArrayValue(List.of(
                            IRValue.NullValue.INSTANCE, integral(IRValue.IntegralWidth.INT, 5)))),
            vector("list.string", new SchemaType.ListType(SchemaType.SimpleType.STRING),
                    new IRValue.ListValue(List.of(
                            new IRValue.StringValue("a"), new IRValue.StringValue("b")))),
            vector("set.int", new SchemaType.SetType(SchemaType.PrimitiveType.INT),
                    new IRValue.SetValue(new LinkedHashSet<>(List.of(
                            integral(IRValue.IntegralWidth.INT, 2),
                            integral(IRValue.IntegralWidth.INT, 1))))),
            vector("map.string-int",
                    new SchemaType.MapType(SchemaType.SimpleType.STRING, SchemaType.PrimitiveType.INT),
                    new IRValue.MapValue(linkedMapOf(
                            new IRValue.StringValue("b"), integral(IRValue.IntegralWidth.INT, 2),
                            new IRValue.StringValue("a"), integral(IRValue.IntegralWidth.INT, 1)))),
            vector("map.null-value",
                    new SchemaType.MapType(SchemaType.SimpleType.STRING, SchemaType.BoxedType.INT),
                    new IRValue.MapValue(linkedMapOf(
                            new IRValue.StringValue("a"), IRValue.NullValue.INSTANCE))),
            vector("optional.present-string", new SchemaType.OptionalType(SchemaType.SimpleType.STRING),
                    new IRValue.OptionalValue(new IRValue.StringValue("x"))),
            vector("optional.empty", new SchemaType.OptionalType(SchemaType.SimpleType.STRING),
                    new IRValue.OptionalValue(IRValue.NullValue.INSTANCE)),
            vector("optional.null", new SchemaType.OptionalType(SchemaType.SimpleType.STRING),
                    IRValue.NullValue.INSTANCE),
            vector("oid.reference", new SchemaType.ReferenceType(ClassId.of(42)),
                    new IRValue.OidReference(Oid.of(1))),
            vector("opaque.example", SchemaType.SimpleType.OPAQUE,
                    new IRValue.OpaqueValue(AdapterId.of("example-tokens"), 3,
                            new byte[] {(byte) 0xCA, (byte) 0xFE})),
            vector("nested.array-list-optional",
                    new SchemaType.ArrayType(new SchemaType.ListType(
                            new SchemaType.OptionalType(SchemaType.BoxedType.INT))),
                    new IRValue.ArrayValue(List.of(
                            new IRValue.ListValue(List.of(
                                    new IRValue.OptionalValue(integral(IRValue.IntegralWidth.INT, 7)),
                                    new IRValue.OptionalValue(IRValue.NullValue.INSTANCE))),
                            new IRValue.ListValue(List.of())))));

    private static Map<IRValue, IRValue> linkedMapOf(
            IRValue firstKey, IRValue firstValue, IRValue secondKey, IRValue secondValue) {
        Map<IRValue, IRValue> map = new LinkedHashMap<>();
        map.put(firstKey, firstValue);
        map.put(secondKey, secondValue);
        return map;
    }

    private static Map<IRValue, IRValue> linkedMapOf(IRValue key, IRValue value) {
        Map<IRValue, IRValue> map = new LinkedHashMap<>();
        map.put(key, value);
        return map;
    }

    private static final List<Rejection> DECODE_REJECTIONS = List.of(
            rejection("unknown-tag-12", SchemaType.SimpleType.STRING, 0x12),
            rejection("unknown-tag-ff", SchemaType.SimpleType.STRING, 0xFF),
            rejection("array", SchemaType.SimpleType.STRING, 0x09),
            rejection("list", SchemaType.SimpleType.STRING, 0x0A),
            rejection("set", SchemaType.SimpleType.STRING, 0x0B),
            rejection("map", SchemaType.SimpleType.STRING, 0x0C),
            rejection("present-optional", SchemaType.SimpleType.STRING, 0x0D),
            rejection("empty-optional", SchemaType.SimpleType.STRING, 0x0E),
            rejection("oid-reference", SchemaType.SimpleType.STRING, 0x0F),
            rejection("opaque", SchemaType.SimpleType.STRING, 0x10),
            rejection("temporal", SchemaType.SimpleType.STRING, 0x11),
            rejection("boolean-not-zero-or-one", SchemaType.PrimitiveType.BOOLEAN, 0x01, 0x02),
            rejection("integral-width-three", SchemaType.PrimitiveType.INT, 0x02, 0x03, 0x00, 0x00, 0x00),
            rejection("integral-width-mismatch", SchemaType.PrimitiveType.INT,
                    0x02, 0x08, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x05),
            rejection("floating-width-three", SchemaType.PrimitiveType.FLOAT, 0x03, 0x03),
            rejection("floating-width-mismatch", SchemaType.PrimitiveType.FLOAT, 0x03, 0x08),
            rejection("nan-payload-float", SchemaType.PrimitiveType.FLOAT,
                    0x03, 0x04, 0x7F, 0xC0, 0x00, 0x01),
            rejection("nan-payload-double", SchemaType.PrimitiveType.DOUBLE,
                    0x03, 0x08, 0x7F, 0xF8, 0x00, 0x00, 0x00, 0x00, 0x00, 0x01),
            rejection("nan-negative-float", SchemaType.PrimitiveType.FLOAT,
                    0x03, 0x04, 0xFF, 0xC0, 0x00, 0x00),
            rejection("decimal-exponent-noncanonical", SchemaType.SimpleType.BIG_DECIMAL,
                    0x04, 0x01, 0x00, 0x00, 0x00, 0x05, 0x31, 0x30, 0x45, 0x2B, 0x31),
            rejection("decimal-exponent-missing-plus", SchemaType.SimpleType.BIG_DECIMAL,
                    0x04, 0x01, 0x00, 0x00, 0x00, 0x03, 0x31, 0x45, 0x33),
            rejection("decimal-leading-zero", SchemaType.SimpleType.BIG_DECIMAL,
                    0x04, 0x01, 0x00, 0x00, 0x00, 0x02, 0x30, 0x31),
            rejection("big-integer-leading-zero", SchemaType.SimpleType.BIG_INTEGER,
                    0x04, 0x02, 0x00, 0x00, 0x00, 0x02, 0x30, 0x31),
            rejection("big-integer-minus-zero", SchemaType.SimpleType.BIG_INTEGER,
                    0x04, 0x02, 0x00, 0x00, 0x00, 0x02, 0x2D, 0x30),
            rejection("decimal-kind-mismatch", SchemaType.SimpleType.BIG_DECIMAL,
                    0x04, 0x02, 0x00, 0x00, 0x00, 0x01, 0x31),
            rejection("decimal-unknown-kind", SchemaType.SimpleType.BIG_DECIMAL, 0x04, 0x03),
            rejection("decimal-invalid-text", SchemaType.SimpleType.BIG_DECIMAL,
                    0x04, 0x01, 0x00, 0x00, 0x00, 0x01, 0x78),
            rejection("text-invalid-utf8", SchemaType.SimpleType.STRING,
                    0x05, 0x00, 0x00, 0x00, 0x02, 0xC3, 0x28),
            rejection("text-bom", SchemaType.SimpleType.STRING,
                    0x05, 0x00, 0x00, 0x00, 0x03, 0xEF, 0xBB, 0xBF),
            rejection("text-unpaired-surrogate", SchemaType.SimpleType.STRING,
                    0x05, 0x00, 0x00, 0x00, 0x03, 0xED, 0xA0, 0x80),
            rejection("text-length-beyond-payload", SchemaType.SimpleType.STRING,
                    0x05, 0x00, 0x00, 0x00, 0x05, 0x68),
            rejection("text-length-overflow", SchemaType.SimpleType.STRING,
                    0x05, 0x7F, 0xFF, 0xFF, 0xFF),
            rejection("blob-length-overflow", SchemaType.SimpleType.BYTE_ARRAY,
                    0x08, 0x7F, 0xFF, 0xFF, 0xFF),
            rejection("trailing-byte", SchemaType.PrimitiveType.BOOLEAN, 0x01, 0x01, 0x00),
            rejection("null-for-primitive", SchemaType.PrimitiveType.INT, 0x00),
            rejection("char-surrogate", SchemaType.PrimitiveType.CHAR,
                    0x02, 0x04, 0x00, 0x00, 0xD8, 0x00),
            rejection("char-out-of-range", SchemaType.PrimitiveType.CHAR,
                    0x02, 0x04, 0x00, 0x11, 0x00, 0x00),
            rejection("string-tag-for-int", SchemaType.PrimitiveType.INT, 0x05, 0x00, 0x00, 0x00, 0x00),
            rejection("truncated-integral", SchemaType.PrimitiveType.INT, 0x02),
            rejection("empty", SchemaType.SimpleType.STRING));

    private static final List<Rejection> FULL_REJECTIONS = List.of(
            rejectionHex("array-for-list", new SchemaType.ListType(SchemaType.SimpleType.STRING),
                    "0900000000"),
            rejectionHex("array-count-overflow", new SchemaType.ArrayType(SchemaType.PrimitiveType.INT),
                    "09ffffffff"),
            rejectionHex("array-null-primitive-element",
                    new SchemaType.ArrayType(SchemaType.PrimitiveType.INT), "090000000100"),
            rejectionHex("array-element-tag-mismatch",
                    new SchemaType.ArrayType(SchemaType.PrimitiveType.INT), "09000000010500000000"),
            rejectionHex("array-trailing",
                    new SchemaType.ArrayType(SchemaType.PrimitiveType.INT), "090000000000"),
            rejectionHex("present-optional-null",
                    new SchemaType.OptionalType(SchemaType.BoxedType.INT), "0d00"),
            rejectionHex("empty-optional-for-string", SchemaType.SimpleType.STRING, "0e"),
            rejectionHex("oid-for-int", SchemaType.PrimitiveType.INT, "0f0000000000000001"),
            rejectionHex("oid-zero", new SchemaType.ReferenceType(ClassId.of(1)),
                    "0f0000000000000000"),
            rejectionHex("set-unsorted", new SchemaType.SetType(SchemaType.PrimitiveType.INT),
                    "0b00000002020400000002020400000001"),
            rejectionHex("set-duplicate", new SchemaType.SetType(SchemaType.PrimitiveType.INT),
                    "0b00000002020400000001020400000001"),
            rejectionHex("map-unsorted",
                    new SchemaType.MapType(SchemaType.SimpleType.STRING, SchemaType.PrimitiveType.INT),
                    "0c00000002050000000162020400000002050000000161020400000001"),
            rejectionHex("map-duplicate-key",
                    new SchemaType.MapType(SchemaType.SimpleType.STRING, SchemaType.PrimitiveType.INT),
                    "0c00000002050000000161020400000001050000000161020400000002"),
            rejectionHex("temporal-unknown-kind", SchemaType.SimpleType.INSTANT, "110c"),
            rejectionHex("temporal-kind-mismatch", SchemaType.SimpleType.INSTANT,
                    "1102000000000000000000000000"),
            rejectionHex("instant-nano-overflow", SchemaType.SimpleType.INSTANT,
                    "110100000000000000003b9aca00"),
            rejectionHex("local-date-february-30", SchemaType.SimpleType.LOCAL_DATE,
                    "1104000007e7021e"),
            rejectionHex("local-time-hour-24", SchemaType.SimpleType.LOCAL_TIME,
                    "11061800000000000000"),
            rejectionHex("offset-overflow", SchemaType.SimpleType.ZONE_OFFSET, "110b05f5e100"),
            rejectionHex("zone-id-unknown", SchemaType.SimpleType.ZONE_ID,
                    "110a0000000c4e6f2f537563685f5a6f6e65"),
            rejectionHex("opaque-version-zero", SchemaType.SimpleType.OPAQUE,
                    "1000000001780000000000000000"),
            rejectionHex("opaque-blank-id", SchemaType.SimpleType.OPAQUE,
                    "10000000000000000100000000"));

    private CodecScenarios() {
    }

    static void types() {
        type("primitive.boolean", SchemaType.PrimitiveType.BOOLEAN);
        type("primitive.byte", SchemaType.PrimitiveType.BYTE);
        type("primitive.short", SchemaType.PrimitiveType.SHORT);
        type("primitive.int", SchemaType.PrimitiveType.INT);
        type("primitive.long", SchemaType.PrimitiveType.LONG);
        type("primitive.float", SchemaType.PrimitiveType.FLOAT);
        type("primitive.double", SchemaType.PrimitiveType.DOUBLE);
        type("primitive.char", SchemaType.PrimitiveType.CHAR);

        type("boxed.boolean", SchemaType.BoxedType.BOOLEAN);
        type("boxed.byte", SchemaType.BoxedType.BYTE);
        type("boxed.short", SchemaType.BoxedType.SHORT);
        type("boxed.int", SchemaType.BoxedType.INT);
        type("boxed.long", SchemaType.BoxedType.LONG);
        type("boxed.float", SchemaType.BoxedType.FLOAT);
        type("boxed.double", SchemaType.BoxedType.DOUBLE);
        type("boxed.character", SchemaType.BoxedType.CHARACTER);

        type("simple.string", SchemaType.SimpleType.STRING);
        type("simple.big-decimal", SchemaType.SimpleType.BIG_DECIMAL);
        type("simple.big-integer", SchemaType.SimpleType.BIG_INTEGER);
        type("simple.uuid", SchemaType.SimpleType.UUID);
        type("simple.byte-array", SchemaType.SimpleType.BYTE_ARRAY);
        type("simple.enum", SchemaType.SimpleType.ENUM);
        type("simple.instant", SchemaType.SimpleType.INSTANT);
        type("simple.duration", SchemaType.SimpleType.DURATION);
        type("simple.period", SchemaType.SimpleType.PERIOD);
        type("simple.local-date", SchemaType.SimpleType.LOCAL_DATE);
        type("simple.local-date-time", SchemaType.SimpleType.LOCAL_DATE_TIME);
        type("simple.local-time", SchemaType.SimpleType.LOCAL_TIME);
        type("simple.offset-date-time", SchemaType.SimpleType.OFFSET_DATE_TIME);
        type("simple.offset-time", SchemaType.SimpleType.OFFSET_TIME);
        type("simple.zoned-date-time", SchemaType.SimpleType.ZONED_DATE_TIME);
        type("simple.zone-id", SchemaType.SimpleType.ZONE_ID);
        type("simple.zone-offset", SchemaType.SimpleType.ZONE_OFFSET);
        type("simple.opaque", SchemaType.SimpleType.OPAQUE);

        type("reference.target-42", new SchemaType.ReferenceType(ClassId.of(42)));
        type("array.int", new SchemaType.ArrayType(SchemaType.PrimitiveType.INT));
        type("array.byte-array", new SchemaType.ArrayType(SchemaType.SimpleType.BYTE_ARRAY));
        type("array.array-byte-array",
                new SchemaType.ArrayType(new SchemaType.ArrayType(SchemaType.SimpleType.BYTE_ARRAY)));
        type("list.string", new SchemaType.ListType(SchemaType.SimpleType.STRING));
        type("set.boxed-boolean", new SchemaType.SetType(SchemaType.BoxedType.BOOLEAN));
        type("optional.boxed-long", new SchemaType.OptionalType(SchemaType.BoxedType.LONG));
        type("map.string-int",
                new SchemaType.MapType(SchemaType.SimpleType.STRING, SchemaType.PrimitiveType.INT));
        type("map.string-optional-reference", new SchemaType.MapType(
                SchemaType.SimpleType.STRING,
                new SchemaType.OptionalType(new SchemaType.ReferenceType(ClassId.of(7)))));
        type("list.map-enum-reference", new SchemaType.ListType(new SchemaType.MapType(
                SchemaType.SimpleType.ENUM, new SchemaType.ReferenceType(ClassId.of(9)))));

        LogFixture.print("type.nesting-256.length",
                Integer.toString(SchemaValueCodec.encodeSchemaType(nestedArrayType(256)).length));
        LogFixture.print("type.nesting-257.encodeReject",
                failureOf(() -> SchemaValueCodec.encodeSchemaType(nestedArrayType(257))));
        LogFixture.print("type.nesting-257.decodeReject",
                failureOf(() -> SchemaValueCodec.decodeSchemaType(nestedArrayBytes(257))));

        rejectType("reject.unknown-zero", 0x00);
        rejectType("reject.reserved-7f", 0x7F);
        rejectType("reject.unknown-55", 0x55);
        rejectType("reject.reference-truncated", 0x40, 0x00, 0x01);
        rejectType("reject.reference-zero", 0x40, 0, 0, 0, 0, 0, 0, 0, 0);
        rejectType("reject.array-missing-element", 0x50);
        rejectType("reject.map-missing-value", 0x54, 0x21);
        rejectType("reject.trailing", 0x01, 0x00);
    }

    private static SchemaType nestedArrayType(int depth) {
        SchemaType type = SchemaType.PrimitiveType.INT;
        for (int index = 0; index < depth; index++) {
            type = new SchemaType.ArrayType(type);
        }
        return type;
    }

    private static byte[] nestedArrayBytes(int depth) {
        byte[] bytes = new byte[depth + 1];
        java.util.Arrays.fill(bytes, 0, depth, (byte) 0x50);
        bytes[depth] = 0x04;
        return bytes;
    }

    static void values() {
        for (Vector vector : SCALAR_VECTORS) {
            printVector(vector);
        }
        for (Vector vector : FULL_VECTORS) {
            printVector(vector);
        }

        LogFixture.print("order.set.bytes", Segments.hex(SchemaValueCodec.encodeValue(
                new IRValue.SetValue(new LinkedHashSet<>(List.of(
                        integral(IRValue.IntegralWidth.SHORT, -32768),
                        integral(IRValue.IntegralWidth.BYTE, 127)))))));
        LogFixture.print("encodeReject.deep-nesting",
                failureOf(() -> SchemaValueCodec.encodeValue(deepArrayValue(257))));
        LogFixture.print("decodeReject.deep-nesting",
                failureOf(() -> SchemaValueCodec.decodeValue(deepArrayBytes(257), deepArrayType(257))));

        rejectEncode("integral.byte.out-of-range", integral(IRValue.IntegralWidth.BYTE, 200));
        rejectEncode("integral.short.out-of-range", integral(IRValue.IntegralWidth.SHORT, 40000));
        rejectEncode("integral.int.out-of-range", integral(IRValue.IntegralWidth.INT, 3000000000L));
        rejectEncode("integral.char.surrogate", integral(IRValue.IntegralWidth.CHAR, 0xD800));
        rejectEncode("integral.char.out-of-range", integral(IRValue.IntegralWidth.CHAR, 0x110000));
        rejectEncode("floating.float.inexact", floating(IRValue.FloatingWidth.FLOAT, 0.1));
        rejectEncode("string.unpaired-surrogate", new IRValue.StringValue("\uD800"));
        rejectEncode("string.bom", new IRValue.StringValue("\uFEFFabc"));

        for (Rejection rejection : DECODE_REJECTIONS) {
            LogFixture.print("decodeReject." + rejection.key(), failureOf(
                    () -> SchemaValueCodec.decodeValue(rejection.bytes(), rejection.expectedType())));
        }
        for (Rejection rejection : FULL_REJECTIONS) {
            LogFixture.print("decodeReject." + rejection.key(), failureOf(
                    () -> SchemaValueCodec.decodeValue(rejection.bytes(), rejection.expectedType())));
        }
    }

    private static void printVector(Vector vector) {
        byte[] encoded = SchemaValueCodec.encodeValue(vector.value());
        LogFixture.print("value." + vector.key(), Segments.hex(encoded));
        IRValue decoded = SchemaValueCodec.decodeValue(encoded, vector.expectedType());
        LogFixture.print("decoded." + vector.key(), render(decoded));
        LogFixture.print("roundtrip." + vector.key(), Segments.hex(SchemaValueCodec.encodeValue(decoded)));
    }

    private static IRValue deepArrayValue(int depth) {
        IRValue value = integral(IRValue.IntegralWidth.INT, 1);
        for (int index = 0; index < depth; index++) {
            value = new IRValue.ArrayValue(List.of(value));
        }
        return value;
    }

    private static SchemaType deepArrayType(int depth) {
        SchemaType type = SchemaType.PrimitiveType.INT;
        for (int index = 0; index < depth; index++) {
            type = new SchemaType.ArrayType(type);
        }
        return type;
    }

    private static byte[] deepArrayBytes(int depth) {
        List<byte[]> parts = new ArrayList<>();
        for (int index = 0; index < depth; index++) {
            parts.add(new byte[] {0x09, 0, 0, 0, 1});
        }
        parts.add(new byte[] {0x02, 0x04, 0, 0, 0, 1});
        return Segments.concat(parts.toArray(new byte[0][]));
    }

    static void schemaDefine() {
        byte[] simplePayload = new MutationRecord.SchemaDefine(                        3, 1, SchemaValueCodec.encodeSchemaDefineBody(simpleDescriptor()))
                .encode();
        byte[] fullPayload = new MutationRecord.SchemaDefine(
                        5, 2, SchemaValueCodec.encodeSchemaDefineBody(fullDescriptor()))
                .encode();
        LogFixture.print("payload.simple", Segments.hex(simplePayload));
        LogFixture.print("payload.full", Segments.hex(fullPayload));
        printDescriptor("simple", SchemaValueCodec.decodeSchemaDefinePayload(simplePayload));
        printDescriptor("full", SchemaValueCodec.decodeSchemaDefinePayload(fullPayload));

        SchemaDescriptor grammar = fullGrammarDescriptor();
        byte[] grammarPayload = new MutationRecord.SchemaDefine(
                        9, 1, SchemaValueCodec.encodeSchemaDefineBody(grammar))
                .encode();
        LogFixture.print("payload.fullgrammar", Segments.hex(grammarPayload));
        printDescriptor("fullgrammar", SchemaValueCodec.decodeSchemaDefinePayload(grammarPayload));
        rejectPayload("nested-primitive-component", withByte(grammarPayload, 88, 0x04));
        rejectEncodeDefine("primitive-component", descriptorWithField(new FieldDescriptor(
                FieldId.of(1), "values", new SchemaType.ListType(SchemaType.PrimitiveType.INT),
                null, 0, List.of())));
        rejectEncodeDefine("nested-opaque", descriptorWithField(new FieldDescriptor(
                FieldId.of(1), "values", new SchemaType.ArrayType(SchemaType.SimpleType.OPAQUE),
                AdapterId.of("bin-token"), 1, List.of())));
        rejectEncodeDefine("nested-enum-no-vocabulary", descriptorWithField(new FieldDescriptor(
                FieldId.of(1), "values", new SchemaType.ListType(SchemaType.SimpleType.ENUM),
                null, 0, List.of())));
        rejectEncodeDefine("vocabulary-without-enum", descriptorWithField(new FieldDescriptor(
                FieldId.of(1), "values", SchemaType.SimpleType.STRING,
                null, 0, List.of("A"))));
        rejectEncodeDefine("opaque-no-adapter", descriptorWithField(new FieldDescriptor(
                FieldId.of(1), "data", SchemaType.SimpleType.OPAQUE,
                null, 0, List.of())));
        rejectPayload("opaque-no-adapter", Segments.unhex(
                "01000000" + "000000000000000b" + "00000001" + "0001" + "0000" + "00" + "00"
                        + "00000001" + "0000000000000001" + "00000004" + "64617461" + "32" + "00"
                        + "00000000"));

        // The offsets below index the payload layouts the acceptance suites pin
        // byte for byte; every byte before them is fixed by the contract, so the
        // mutations stay stable as long as the golden vectors do.
        DurableCatalogBinding bindingOnly = new DurableCatalogBinding(
                ClassId.of(3), 1, "com.example.Renamed");
        byte[] bindingOnlyPayload = new MutationRecord.SchemaDefine(
                        3, 1, SchemaValueCodec.encodeSchemaDefineBody(null, bindingOnly, null))
                .encode();
        LogFixture.print("payload.bindingonly", Segments.hex(bindingOnlyPayload));
        printDescriptor("bindingonly", SchemaValueCodec.decodeSchemaDefinePayload(bindingOnlyPayload));

        DurableCatalogBinding binding = new DurableCatalogBinding(ClassId.of(3), 1, null);
        DurableMigrationPath firstPath = new DurableMigrationPath(1, 2, List.of());
        DurableMigrationPath secondPath = new DurableMigrationPath(2, 4, List.of(
                new DurableMigrationStep("up-one", 2, 3),
                new DurableMigrationStep("up-two", 3, 4)));
        byte[] fullDefinePayload = new MutationRecord.SchemaDefine(
                        3, 1, SchemaValueCodec.encodeSchemaDefineBody(
                                simpleDescriptor(), binding, List.of(firstPath, secondPath)))
                .encode();
        LogFixture.print("payload.descriptorbindingpaths", Segments.hex(fullDefinePayload));
        printDescriptor("descriptorbindingpaths",
                SchemaValueCodec.decodeSchemaDefinePayload(fullDefinePayload));
        byte[] pathEntry = SchemaValueCodec.encodeCheckpointMigrationPath(ClassId.of(3), secondPath);
        LogFixture.print("checkpoint.path.entry", Segments.hex(pathEntry));
        byte[] schemaBlock = Segments.concat(Segments.unhex("01000000"), be32(1), pathEntry);
        var decodedEntries = SchemaValueCodec.decodeCheckpointSchemaPayload(schemaBlock);
        LogFixture.print("checkpoint.path.decoded.present",
                decodedEntries.size() == 1 && decodedEntries.get(0).isPath());
        LogFixture.print("checkpoint.path.decoded.classId", decodedEntries.get(0).migrationClassId());
        LogFixture.print("checkpoint.path.decoded.from", decodedEntries.get(0).migrationPath().fromVersion());
        LogFixture.print("checkpoint.path.decoded.to", decodedEntries.get(0).migrationPath().toVersion());
        LogFixture.print("checkpoint.path.decoded.steps",
                decodedEntries.get(0).migrationPath().steps().size());
        rejectPayload("paths-only-anchor", withU16(fullDefinePayload, 16, 4));
        rejectEncodeDefinePaths("paths-unsorted", () -> SchemaValueCodec.encodeSchemaDefineBody(
                simpleDescriptor(), binding, List.of(secondPath, firstPath)));
        rejectEncodeDefinePaths("paths-steps-not-adjacent", () -> SchemaValueCodec.encodeSchemaDefineBody(
                simpleDescriptor(), binding, List.of(new DurableMigrationPath(2, 4, List.of(
                        new DurableMigrationStep("up-two", 3, 4),
                        new DurableMigrationStep("up-one", 2, 3))))));
        byte[] firstOnly = new MutationRecord.SchemaDefine(
                        3, 1, SchemaValueCodec.encodeSchemaDefineBody(
                                simpleDescriptor(), binding, List.of(firstPath)))
                .encode();
        byte[] secondOnly = new MutationRecord.SchemaDefine(
                        3, 1, SchemaValueCodec.encodeSchemaDefineBody(
                                simpleDescriptor(), binding, List.of(secondPath)))
                .encode();
        int descriptorBodyLength = SchemaValueCodec.encodeSchemaDefineBody(simpleDescriptor()).length - 4;
        int pathsBodyOffset = 16 + 4 + descriptorBodyLength + 1 + 4;
        byte[] unsortedHead = withU32(Segments.slice(firstOnly, 0, pathsBodyOffset), pathsBodyOffset - 4, 2);
        rejectPayload("paths-unsorted", Segments.concat(
                unsortedHead,
                Segments.slice(secondOnly, pathsBodyOffset, secondOnly.length - pathsBodyOffset),
                Segments.slice(firstOnly, pathsBodyOffset, firstOnly.length - pathsBodyOffset)));
        rejectPayload("paths-duplicate", Segments.concat(
                unsortedHead,
                Segments.slice(firstOnly, pathsBodyOffset, firstOnly.length - pathsBodyOffset),
                Segments.slice(firstOnly, pathsBodyOffset, firstOnly.length - pathsBodyOffset)));

        rejectPayload("version", withByte(simplePayload, 1, 1));        rejectPayload("reserved", withByte(simplePayload, 2, 1));
        rejectPayload("class-id", withU64(simplePayload, 4, 0));
        rejectPayload("schema-version", withU32(simplePayload, 12, 0));
        rejectPayload("flags-zero", withU16(simplePayload, 16, 0));
        rejectPayload("flags-unknown", withU16(simplePayload, 16, 0x8000));
        rejectPayload("flags-reserved", withU16(simplePayload, 18, 1));
        rejectPayload("superclass-presence", withByte(simplePayload, 20, 2));
        rejectPayload("java-name-presence", withByte(simplePayload, 21, 2));
        rejectPayload("field-count", withU32(simplePayload, 22, 0xFFFFFFFFL));
        rejectPayload("unsorted-fields", withU64(simplePayload, 48, 5));
        rejectPayload("duplicate-fields", withU64(simplePayload, 48, 7));
        rejectPayload("enum-without-vocabulary", withByte(simplePayload, 66, 0x26));
        rejectPayload("enum-count", withU32(fullPayload, 75, 0xFFFFFFFFL));
        rejectPayload("vocabulary-without-enum", withByte(fullPayload, 73, 0x21));
        rejectPayload("unsorted-enum-names", withUnsortedEnumNames(fullPayload));
        rejectPayload("duplicate-enum-names", withDuplicateEnumNames(fullPayload));
        rejectPayload("non-scalar-type", withByte(simplePayload, 42, 0x27));
        rejectPayload("unknown-type", withByte(simplePayload, 42, 0x00));
        rejectPayload("adapter-presence", withByte(simplePayload, 43, 2));
        rejectPayload("adapter-version-zero", withU32(fullPayload, 132, 0));
        rejectPayload("invalid-text", withBytes(simplePayload, 38, 0xC3, 0x28));
        rejectPayload("trailing", Segments.concat(simplePayload, new byte[] {0}));
        rejectPayload("truncated", Segments.slice(simplePayload, 0, simplePayload.length - 1));
    }

    private static IRObject simpleObject() {
        return new IRObject(
                ClassId.of(3),
                1,
                Map.of(
                        FieldId.of(7), new IRValue.StringValue("x"),
                        FieldId.of(9), new IRValue.BooleanValue(true)));
    }

    private static IRObject fullObject() {
        return new IRObject(
                ClassId.of(5),
                2,
                Map.of(
                        FieldId.of(11), new IRValue.EnumValue("SILVER"),
                        FieldId.of(12), new IRValue.DecimalValue(
                                IRValue.DecimalKind.BIG_DECIMAL, new BigDecimal("9.50"))));
    }

    private static SchemaDescriptor simpleDescriptor() {        return new SchemaDescriptor(
                ClassId.of(3),
                1,
                null,
                null,
                List.of(
                        new FieldDescriptor(
                                FieldId.of(7), "name", SchemaType.SimpleType.STRING, null, 0, List.of()),
                        new FieldDescriptor(
                                FieldId.of(9), "active", SchemaType.PrimitiveType.BOOLEAN, null, 0, List.of())));
    }

    private static SchemaDescriptor fullGrammarDescriptor() {
        return new SchemaDescriptor(
                ClassId.of(9),
                1,
                null,
                "com.example.Node",
                List.of(
                        new FieldDescriptor(
                                FieldId.of(1), "created", SchemaType.SimpleType.INSTANT, null, 0, List.of()),
                        new FieldDescriptor(
                                FieldId.of(2), "tags",
                                new SchemaType.ListType(SchemaType.SimpleType.ENUM),
                                null, 0, List.of("A", "B")),
                        new FieldDescriptor(
                                FieldId.of(3), "links",
                                new SchemaType.MapType(
                                        SchemaType.SimpleType.STRING,
                                        new SchemaType.ReferenceType(ClassId.of(9))),
                                null, 0, List.of()),
                        new FieldDescriptor(
                                FieldId.of(4), "token", SchemaType.SimpleType.OPAQUE,
                                AdapterId.of("bin-token"), 3, List.of())));
    }

    private static SchemaDescriptor descriptorWithField(FieldDescriptor field) {
        return new SchemaDescriptor(ClassId.of(11), 1, null, null, List.of(field));
    }

    private static void rejectEncodeDefine(String key, SchemaDescriptor descriptor) {
        LogFixture.print("encodeRejectDefine." + key,
                failureOf(() -> SchemaValueCodec.encodeSchemaDefineBody(descriptor)));
    }

    private static void rejectEncodeDefinePaths(String key, Supplier<byte[]> action) {
        LogFixture.print("encodeRejectDefine." + key, failureOf(action));
    }

    private static IRObject fullGrammarObject() {
        Map<IRValue, IRValue> links = new LinkedHashMap<>();
        links.put(new IRValue.StringValue("self"), new IRValue.OidReference(Oid.of(5)));
        Map<FieldId, IRValue> fields = new LinkedHashMap<>();
        fields.put(FieldId.of(1), new IRValue.TemporalValue(IRValue.TemporalKind.INSTANT, Instant.EPOCH));
        fields.put(FieldId.of(2), new IRValue.ListValue(List.of(
                new IRValue.EnumValue("A"), new IRValue.EnumValue("B"))));
        fields.put(FieldId.of(3), new IRValue.MapValue(links));
        fields.put(FieldId.of(4), new IRValue.OpaqueValue(
                AdapterId.of("bin-token"), 3, new byte[] {0x01}));
        return new IRObject(ClassId.of(9), 1, fields);
    }

    private static SchemaDescriptor fullDescriptor() {
        return new SchemaDescriptor(
                ClassId.of(5),
                2,
                ClassId.of(1),
                "com.example.Account",
                List.of(
                        new FieldDescriptor(
                                FieldId.of(11),
                                "tier",
                                SchemaType.SimpleType.ENUM,
                                null,
                                0,
                                List.of("GOLD", "SILVER")),
                        new FieldDescriptor(
                                FieldId.of(12),
                                "score",
                                SchemaType.SimpleType.BIG_DECIMAL,
                                AdapterId.of("decimal-text"),
                                2,
                                List.of())));
    }

    private static void printDescriptor(String key, DecodedSchemaDefine decoded) {
        SchemaDescriptor descriptor = decoded.descriptor();
        LogFixture.print("decode." + key + ".descriptor.present", descriptor != null);
        if (descriptor != null) {
            LogFixture.print("decode." + key + ".classId", descriptor.classId());
            LogFixture.print("decode." + key + ".schemaVersion", descriptor.schemaVersion());
            LogFixture.print("decode." + key + ".superclass",
                    descriptor.superclassClassId() == null ? "absent" : descriptor.superclassClassId().toString());
            LogFixture.print("decode." + key + ".javaName",
                    descriptor.javaBinaryName() == null
                            ? "absent"
                            : Segments.hex(descriptor.javaBinaryName().getBytes(StandardCharsets.UTF_8)));
            LogFixture.print("decode." + key + ".fields", descriptor.fields().size());
            for (int index = 0; index < descriptor.fields().size(); index++) {
                LogFixture.print("decode." + key + ".field" + index, fieldText(descriptor.fields().get(index)));
            }
        }
        DurableCatalogBinding binding = decoded.binding();
        LogFixture.print("decode." + key + ".binding.present", binding != null);
        if (binding != null) {
            LogFixture.print("decode." + key + ".binding.classId", binding.classId());
            LogFixture.print("decode." + key + ".binding.targetVersion", binding.targetVersion());
            LogFixture.print("decode." + key + ".binding.javaName",
                    binding.javaBinaryName() == null
                            ? "absent"
                            : Segments.hex(binding.javaBinaryName().getBytes(StandardCharsets.UTF_8)));
        }
        LogFixture.print("decode." + key + ".paths", decoded.migrationPaths().size());
        for (int index = 0; index < decoded.migrationPaths().size(); index++) {
            DurableMigrationPath path = decoded.migrationPaths().get(index);
            StringBuilder steps = new StringBuilder();
            for (DurableMigrationStep step : path.steps()) {
                if (steps.length() > 0) {
                    steps.append(',');
                }
                steps.append(step.upcasterId()).append(':')
                        .append(step.fromVersion()).append("->").append(step.toVersion());
            }
            LogFixture.print("decode." + key + ".path" + index,
                    path.fromVersion() + "->" + path.toVersion() + ":" + steps);
        }
        LogFixture.print("decode." + key + ".body",
                Segments.hex(SchemaValueCodec.encodeSchemaDefineBody(
                        descriptor, binding,
                        decoded.migrationPaths().isEmpty() ? null : decoded.migrationPaths())));
    }

    private static String fieldText(FieldDescriptor field) {
        String adapter = field.adapterId() == null
                ? "-"
                : Segments.hex(field.adapterId().value().getBytes(StandardCharsets.UTF_8));
        StringBuilder names = new StringBuilder();
        for (String name : field.enumNames()) {
            if (names.length() > 0) {
                names.append(',');
            }
            names.append(Segments.hex(name.getBytes(StandardCharsets.UTF_8)));
        }
        return field.fieldId().value() + ":"
                + Segments.hex(field.name().getBytes(StandardCharsets.UTF_8)) + ":"
                + Segments.hex(SchemaValueCodec.encodeSchemaType(field.type())) + ":"
                + adapter + ":" + field.adapterVersion() + ":" + names;
    }

    private static void rejectPayload(String key, byte[] payload) {
        LogFixture.print("rejectPayload." + key,
                failureOf(() -> SchemaValueCodec.decodeSchemaDefinePayload(payload)));
    }

    private static byte[] withByte(byte[] payload, int offset, int value) {
        byte[] copy = payload.clone();
        copy[offset] = (byte) value;
        return copy;
    }

    private static byte[] withBytes(byte[] payload, int offset, int... values) {
        byte[] copy = payload.clone();
        for (int index = 0; index < values.length; index++) {
            copy[offset + index] = (byte) values[index];
        }
        return copy;
    }

    private static byte[] withU16(byte[] payload, int offset, int value) {
        byte[] copy = payload.clone();
        Segments.setU16(copy, offset, value);
        return copy;
    }

    private static byte[] withU32(byte[] payload, int offset, long value) {
        byte[] copy = payload.clone();
        Segments.setU32(copy, offset, value);
        return copy;
    }

    private static byte[] withU64(byte[] payload, int offset, long value) {
        byte[] copy = payload.clone();
        Segments.setU64(copy, offset, value);
        return copy;
    }

    private static byte[] withUnsortedEnumNames(byte[] payload) {
        return Segments.concat(
                Segments.slice(payload, 0, 75),
                be32(2),
                be32(6),
                ascii("SILVER"),
                be32(4),
                ascii("GOLD"),
                Segments.slice(payload, 97, payload.length - 97));
    }

    private static byte[] withDuplicateEnumNames(byte[] payload) {
        return Segments.concat(
                Segments.slice(payload, 0, 75),
                be32(2),
                be32(4),
                ascii("GOLD"),
                be32(4),
                ascii("GOLD"),
                Segments.slice(payload, 97, payload.length - 97));
    }

    private static byte[] be32(long value) {
        return new byte[] {
                (byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value};
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    static void object() {
        SchemaDescriptor simple = simpleDescriptor();
        SchemaDescriptor full = fullDescriptor();
        IRObject simpleObject = simpleObject();
        IRObject fullObject = fullObject();
        byte[] simplePayload = new MutationRecord.ObjectPut(
                        1, 3, 1, 2, SchemaValueCodec.encodeObjectPutBody(simpleObject, simple))
                .encode();
        byte[] fullPayload = new MutationRecord.ObjectPut(
                        2, 5, 2, 2, SchemaValueCodec.encodeObjectPutBody(fullObject, full))
                .encode();
        byte[] deletePayload = new MutationRecord.ObjectDelete(1, 3, 1).encode();
        LogFixture.print("payload.object.simple", Segments.hex(simplePayload));
        LogFixture.print("payload.object.full", Segments.hex(fullPayload));
        LogFixture.print("payload.delete", Segments.hex(deletePayload));

        printObject("decode.object.simple", SchemaValueCodec.decodeObjectPutPayload(simplePayload, simple), simple);
        printObject("decode.object.full", SchemaValueCodec.decodeObjectPutPayload(fullPayload, full), full);

        SchemaDescriptor grammar = fullGrammarDescriptor();
        IRObject grammarObject = fullGrammarObject();
        byte[] grammarPayload = new MutationRecord.ObjectPut(
                        5, 9, 1, 4, SchemaValueCodec.encodeObjectPutBody(grammarObject, grammar))
                .encode();
        LogFixture.print("payload.object.fullgrammar", Segments.hex(grammarPayload));
        printObject("decode.object.fullgrammar",
                SchemaValueCodec.decodeObjectPutPayload(grammarPayload, grammar), grammar);
        rejectObject("opaque-version-mismatch", withByte(grammarPayload, 131, 4), grammar);
        DecodedDelete deleted = SchemaValueCodec.decodeObjectDeletePayload(deletePayload);
        LogFixture.print("decode.delete.oid", deleted.oid());
        LogFixture.print("decode.delete.classId", deleted.classId());
        LogFixture.print("decode.delete.schemaVersion", deleted.schemaVersion());

        // The offsets below index the payload layouts the acceptance suites pin
        // byte for byte; every byte before them is fixed by the contract.
        rejectObject("version", withByte(simplePayload, 1, 1), simple);
        rejectObject("reserved", withByte(simplePayload, 2, 1), simple);
        rejectObject("oid-zero", withU64(simplePayload, 4, 0), simple);
        rejectObject("class-id-zero", withU64(simplePayload, 12, 0), simple);
        rejectObject("schema-version-zero", withU32(simplePayload, 20, 0), simple);
        rejectObject("class-id-mismatch", withU64(simplePayload, 12, 4), simple);
        rejectObject("schema-version-mismatch", withU32(simplePayload, 20, 2), simple);
        rejectObject("field-count-mismatch", withU32(simplePayload, 24, 1), simple);
        rejectObject("field-count-overflow", withU32(simplePayload, 24, 0xFFFFFFFFL), simple);
        rejectObject("field-id-mismatch", withU64(simplePayload, 28, 8), simple);
        rejectObject("unsorted-fields", withU64(simplePayload, 42, 5), simple);
        rejectObject("duplicate-fields", withU64(simplePayload, 42, 7), simple);
        rejectObject("wrong-width", withByte(simplePayload, 50, 0x02), simple);
        rejectObject("null-for-primitive", withByte(simplePayload, 50, 0x00), simple);
        rejectObject("unknown-enum-name", withBytes(fullPayload, 41, 'B', 'R', 'O', 'N', 'Z', 'E'), full);
        rejectObject("trailing", Segments.concat(simplePayload, new byte[] {0}), simple);
        rejectObject("truncated", Segments.slice(simplePayload, 0, simplePayload.length - 1), simple);

        rejectDelete("version", withByte(deletePayload, 1, 1));
        rejectDelete("oid-zero", withU64(deletePayload, 4, 0));
        rejectDelete("class-id-zero", withU64(deletePayload, 12, 0));
        rejectDelete("schema-version-zero", withU32(deletePayload, 20, 0));
        rejectDelete("trailing", Segments.concat(deletePayload, new byte[] {0}));

        rejectEncodeObject(
                "class-mismatch", new IRObject(ClassId.of(4), 1, simpleObject.fields()), simple);
        rejectEncodeObject(
                "missing-field",
                new IRObject(ClassId.of(3), 1, Map.of(FieldId.of(7), new IRValue.StringValue("x"))),
                simple);
        rejectEncodeObject(
                "wrong-type",
                new IRObject(
                        ClassId.of(3),
                        1,
                        Map.of(
                                FieldId.of(7), new IRValue.StringValue("x"),
                                FieldId.of(9), new IRValue.StringValue("not-a-boolean"))),
                simple);
        rejectEncodeObject(
                "null-primitive",
                new IRObject(
                        ClassId.of(3),
                        1,
                        Map.of(
                                FieldId.of(7), new IRValue.StringValue("x"),
                                FieldId.of(9), IRValue.NullValue.INSTANCE)),
                simple);
        rejectEncodeObject(
                "unknown-enum",
                new IRObject(
                        ClassId.of(5),
                        2,
                        Map.of(
                                FieldId.of(11), new IRValue.EnumValue("BRONZE"),
                                FieldId.of(12), new IRValue.DecimalValue(
                                        IRValue.DecimalKind.BIG_DECIMAL, new BigDecimal("9.50")))),
                full);

        Map<FieldId, IRValue> opaqueMismatchFields = new LinkedHashMap<>(grammarObject.fields());
        opaqueMismatchFields.put(FieldId.of(4), new IRValue.OpaqueValue(
                AdapterId.of("bin-token"), 4, new byte[] {0x01}));
        rejectEncodeObject("opaque-version-mismatch",
                new IRObject(ClassId.of(9), 1, opaqueMismatchFields), grammar);
        Map<FieldId, IRValue> nestedEnumFields = new LinkedHashMap<>(grammarObject.fields());
        nestedEnumFields.put(FieldId.of(2), new IRValue.ListValue(List.of(new IRValue.EnumValue("ZZ"))));
        rejectEncodeObject("nested-enum-unknown",
                new IRObject(ClassId.of(9), 1, nestedEnumFields), grammar);
    }

    private static void printObject(String key, DecodedObject decoded, SchemaDescriptor descriptor) {
        LogFixture.print(key + ".oid", decoded.oid());
        LogFixture.print(key + ".classId", decoded.object().classId());
        LogFixture.print(key + ".schemaVersion", decoded.object().schemaVersion());
        LogFixture.print(key + ".fields", decoded.object().fields().size());
        int index = 0;
        for (Map.Entry<FieldId, IRValue> entry : decoded.object().fields().entrySet()) {
            LogFixture.print(key + ".field" + index,
                    entry.getKey().value() + ":" + Segments.hex(SchemaValueCodec.encodeValue(entry.getValue())));
            index++;
        }
        LogFixture.print(key + ".body",
                Segments.hex(SchemaValueCodec.encodeObjectPutBody(decoded.object(), descriptor)));
    }

    private static void rejectObject(String key, byte[] payload, SchemaDescriptor descriptor) {
        LogFixture.print("rejectObject." + key,
                failureOf(() -> SchemaValueCodec.decodeObjectPutPayload(payload, descriptor)));
    }

    private static void rejectDelete(String key, byte[] payload) {
        LogFixture.print("rejectDelete." + key,
                failureOf(() -> SchemaValueCodec.decodeObjectDeletePayload(payload)));
    }

    private static void rejectEncodeObject(String key, IRObject object, SchemaDescriptor descriptor) {
        LogFixture.print("encodeReject.object." + key,
                failureOf(() -> SchemaValueCodec.encodeObjectPutBody(object, descriptor)));
    }

    static void logRoundTrip(Path directory, IntegrityMode mode) throws IOException {
        SchemaDescriptor descriptor = simpleDescriptor();
        IRObject object = simpleObject();
        IntegrityContext context = IntegrityContext.of(mode);
        try (MutationLog log = LogFixture.open(
                directory, mode, new NioDurableStorage(), 4096)) {
            LogTransaction first = log.begin();
            first.append(new MutationRecord.SchemaDefine(
                    3, 1, SchemaValueCodec.encodeSchemaDefineBody(descriptor)));
            first.append(new MutationRecord.ObjectPut(
                    1, 3, 1, 2, SchemaValueCodec.encodeObjectPutBody(object, descriptor)));
            context.commit(first, 1_700_000_000L);

            LogTransaction second = log.begin();
            second.append(new MutationRecord.ObjectDelete(1, 3, 1));
            context.commit(second, 1_700_000_001L);
        }
        LogFixture.printSegments(directory);

        LogScan scan = MutationLog.inspect(LogFixture.config(
                directory, mode, new NioDurableStorage(), 4096));
        LogFixture.print("roundtrip.scan.clean", scan.isClean());
        LogFixture.print("roundtrip.scan.records", scan.records().size());
        LogFixture.print("roundtrip.scan.mutations", scan.mutationRecordCount());
        LogFixture.print("roundtrip.scan.committed", scan.committedTransactionCount());
        LogFixture.print("roundtrip.scan.transactionHighWater", scan.highWaterMarks().transactionHighWater());
        LogFixture.print("roundtrip.scan.oidHighWater", scan.highWaterMarks().oidHighWater());
        List<LogRecord> records = scan.records();
        for (int index = 0; index < records.size(); index++) {
            LogFixture.print("roundtrip.record." + index + ".type", records.get(index).type().name());
            LogFixture.print("roundtrip.record." + index + ".payload", Segments.hex(records.get(index).payload()));
        }

        SchemaDescriptor retained = null;
        for (LogRecord record : records) {
            if (record.type() == RecordType.SCHEMA_DEFINE) {
                retained = SchemaValueCodec.decodeSchemaDefinePayload(record.payload()).descriptor();
                break;
            }
        }
        if (retained == null) {
            throw new IllegalStateException("The scan holds no SCHEMA_DEFINE record");
        }
        LogFixture.print("roundtrip.decoded.classId", retained.classId());
        LogFixture.print("roundtrip.decoded.schemaVersion", retained.schemaVersion());
        LogFixture.print("roundtrip.decoded.fields", retained.fields().size());
        LogFixture.print("roundtrip.decoded.body",
                Segments.hex(SchemaValueCodec.encodeSchemaDefineBody(retained)));

        for (LogRecord record : records) {
            if (record.type() == RecordType.OBJECT_PUT) {
                DecodedObject decoded = SchemaValueCodec.decodeObjectPutPayload(record.payload(), retained);
                LogFixture.print("roundtrip.decoded.oid", decoded.oid());
                LogFixture.print("roundtrip.decoded.classId.object", decoded.object().classId());
                LogFixture.print("roundtrip.decoded.schemaVersion.object", decoded.object().schemaVersion());
                LogFixture.print("roundtrip.decoded.fields.object", decoded.object().fields().size());
                int fieldIndex = 0;
                for (Map.Entry<FieldId, IRValue> entry : decoded.object().fields().entrySet()) {
                    LogFixture.print("roundtrip.decoded.field" + fieldIndex,
                            entry.getKey().value() + ":"
                                    + Segments.hex(SchemaValueCodec.encodeValue(entry.getValue())));
                    fieldIndex++;
                }
                LogFixture.print("roundtrip.decoded.object.body",
                        Segments.hex(SchemaValueCodec.encodeObjectPutBody(decoded.object(), retained)));
            }
            if (record.type() == RecordType.OBJECT_DELETE) {
                DecodedDelete deleted = SchemaValueCodec.decodeObjectDeletePayload(record.payload());
                LogFixture.print("roundtrip.decoded.delete.oid", deleted.oid());
                LogFixture.print("roundtrip.decoded.delete.classId", deleted.classId());
                LogFixture.print("roundtrip.decoded.delete.schemaVersion", deleted.schemaVersion());
            }
        }
    }

    static void catalogLogRoundTrip(Path directory, IntegrityMode mode) throws IOException {
        SchemaDescriptor grammar = fullGrammarDescriptor();
        DurableCatalogBinding binding = new DurableCatalogBinding(ClassId.of(3), 1, null);
        List<DurableMigrationPath> paths = List.of(
                new DurableMigrationPath(1, 2, List.of()),
                new DurableMigrationPath(2, 4, List.of(
                        new DurableMigrationStep("up-one", 2, 3),
                        new DurableMigrationStep("up-two", 3, 4))));
        DurableCatalogBinding renamed = new DurableCatalogBinding(
                ClassId.of(3), 1, "com.example.Renamed");
        IntegrityContext context = IntegrityContext.of(mode);
        try (MutationLog log = LogFixture.open(directory, mode, new NioDurableStorage(), 4096)) {
            LogTransaction first = log.begin();
            first.append(new MutationRecord.SchemaDefine(
                    3, 1, SchemaValueCodec.encodeSchemaDefineBody(simpleDescriptor(), binding, paths)));
            first.append(new MutationRecord.SchemaDefine(
                    9, 1, SchemaValueCodec.encodeSchemaDefineBody(grammar)));
            first.append(new MutationRecord.ObjectPut(
                    5, 9, 1, 4, SchemaValueCodec.encodeObjectPutBody(fullGrammarObject(), grammar)));
            context.commit(first, 1_700_000_100L);

            LogTransaction second = log.begin();
            second.append(new MutationRecord.SchemaDefine(
                    3, 1, SchemaValueCodec.encodeSchemaDefineBody(null, renamed, null)));
            context.commit(second, 1_700_000_101L);
        }

        LogScan scan = MutationLog.inspect(LogFixture.config(
                directory, mode, new NioDurableStorage(), 4096));
        LogFixture.print("roundtrip2.scan.clean", scan.isClean());
        LogFixture.print("roundtrip2.scan.records", scan.records().size());
        LogFixture.print("roundtrip2.scan.mutations", scan.mutationRecordCount());
        LogFixture.print("roundtrip2.scan.committed", scan.committedTransactionCount());
        List<LogRecord> records = scan.records();
        for (int index = 0; index < records.size(); index++) {
            LogFixture.print("roundtrip2.record." + index + ".type", records.get(index).type().name());
            LogFixture.print("roundtrip2.record." + index + ".payload", Segments.hex(records.get(index).payload()));
        }
        DecodedSchemaDefine define = SchemaValueCodec.decodeSchemaDefinePayload(records.get(1).payload());
        LogFixture.print("roundtrip2.define.descriptor.present", define.descriptor() != null);
        LogFixture.print("roundtrip2.define.binding.present", define.binding() != null);
        LogFixture.print("roundtrip2.define.binding.name",
                define.binding().javaBinaryName() == null ? "absent" : "present");
        LogFixture.print("roundtrip2.define.paths", define.migrationPaths().size());
        LogFixture.print("roundtrip2.define.path1.steps",
                define.migrationPaths().get(1).steps().size());
        LogFixture.print("roundtrip2.define.path1.step0",
                define.migrationPaths().get(1).steps().get(0).upcasterId());
        DecodedSchemaDefine rename = SchemaValueCodec.decodeSchemaDefinePayload(records.get(6).payload());
        LogFixture.print("roundtrip2.rename.descriptor.present", rename.descriptor() != null);
        LogFixture.print("roundtrip2.rename.binding.name",
                Segments.hex(rename.binding().javaBinaryName().getBytes(StandardCharsets.UTF_8)));
        DecodedObject decoded = SchemaValueCodec.decodeObjectPutPayload(records.get(3).payload(), grammar);
        LogFixture.print("roundtrip2.object.oid", decoded.oid());
        LogFixture.print("roundtrip2.object.fields", decoded.object().fields().size());
        LogFixture.print("roundtrip2.object.body",
                Segments.hex(SchemaValueCodec.encodeObjectPutBody(decoded.object(), grammar)));
    }

    private static void type(String key, SchemaType type) {
        byte[] encoded = SchemaValueCodec.encodeSchemaType(type);
        LogFixture.print("type." + key, Segments.hex(encoded));
        SchemaType decoded = SchemaValueCodec.decodeSchemaType(encoded);
        LogFixture.print("roundtrip." + key, Segments.hex(SchemaValueCodec.encodeSchemaType(decoded)));
    }

    private static void rejectType(String key, int... bytes) {
        LogFixture.print(key, failureOf(() -> SchemaValueCodec.decodeSchemaType(toBytes(bytes))));
    }

    private static void rejectEncode(String key, IRValue value) {
        LogFixture.print("encodeReject." + key, failureOf(() -> SchemaValueCodec.encodeValue(value)));
    }

    private static String render(IRValue value) {
        if (value instanceof IRValue.NullValue) {
            return "null";
        }
        if (value instanceof IRValue.BooleanValue booleanValue) {
            return "boolean:" + booleanValue.value();
        }
        if (value instanceof IRValue.IntegralValue integral) {
            return "integral:" + integral.width() + ":" + integral.value();
        }
        if (value instanceof IRValue.FloatingValue floating) {
            String bits = floating.width() == IRValue.FloatingWidth.FLOAT
                    ? String.format("%08x", Float.floatToRawIntBits((float) floating.value()))
                    : String.format("%016x", Double.doubleToRawLongBits(floating.value()));
            return "floating:" + floating.width() + ":" + bits;
        }
        if (value instanceof IRValue.DecimalValue decimal) {
            return "decimal:" + decimal.kind() + ":" + decimal.value();
        }
        if (value instanceof IRValue.StringValue string) {
            return "string:" + Segments.hex(string.value().getBytes(StandardCharsets.UTF_8));
        }
        if (value instanceof IRValue.EnumValue enumValue) {
            return "enum:" + Segments.hex(enumValue.value().getBytes(StandardCharsets.UTF_8));
        }
        if (value instanceof IRValue.UuidValue uuid) {
            return "uuid:" + uuid.value();
        }
        if (value instanceof IRValue.BytesValue bytes) {
            return "bytes:" + Segments.hex(bytes.value());
        }
        if (value instanceof IRValue.ArrayValue array) {
            return "array:[" + renderAll(array.values()) + "]";
        }
        if (value instanceof IRValue.ListValue list) {
            return "list:[" + renderAll(list.values()) + "]";
        }
        if (value instanceof IRValue.SetValue set) {
            return "set:{" + renderAll(set.values()) + "}";
        }
        if (value instanceof IRValue.MapValue map) {
            StringBuilder rendered = new StringBuilder("map:{");
            boolean first = true;
            for (Map.Entry<IRValue, IRValue> entry : map.values().entrySet()) {
                if (!first) {
                    rendered.append(',');
                }
                first = false;
                rendered.append(render(entry.getKey())).append('=').append(render(entry.getValue()));
            }
            return rendered.append('}').toString();
        }
        if (value instanceof IRValue.OptionalValue optional) {
            return optional.value() instanceof IRValue.NullValue
                    ? "optional:empty"
                    : "optional:" + render(optional.value());
        }
        if (value instanceof IRValue.TemporalValue temporal) {
            return "temporal:" + temporal.kind() + ":" + temporal.value();
        }
        if (value instanceof IRValue.OidReference reference) {
            return "oid-reference:" + reference.oid().value();
        }
        if (value instanceof IRValue.OpaqueValue opaque) {
            return "opaque:" + opaque.adapterId().value() + ":" + opaque.adapterVersion()
                    + ":" + Segments.hex(opaque.value());
        }
        throw new IllegalStateException("Unexpected decoded value " + value);
    }

    private static String renderAll(Iterable<IRValue> values) {
        StringBuilder rendered = new StringBuilder();
        boolean first = true;
        for (IRValue value : values) {
            if (!first) {
                rendered.append(',');
            }
            first = false;
            rendered.append(render(value));
        }
        return rendered.toString();
    }

    private static String failureOf(Supplier<?> action) {
        try {
            action.get();
            return "ACCEPTED";
        } catch (SchemaValueCodecException exception) {
            return exception.failure().name();
        }
    }

    private static byte[] toBytes(int... values) {
        byte[] bytes = new byte[values.length];
        for (int index = 0; index < values.length; index++) {
            bytes[index] = (byte) values[index];
        }
        return bytes;
    }

    private static Vector vector(String key, SchemaType expectedType, IRValue value) {
        return new Vector(key, expectedType, value);
    }

    private static Rejection rejection(String key, SchemaType expectedType, int... bytes) {
        return new Rejection(key, expectedType, toBytes(bytes));
    }

    private static Rejection rejectionHex(String key, SchemaType expectedType, String hex) {
        return new Rejection(key, expectedType, Segments.unhex(hex));
    }

    private static IRValue integral(IRValue.IntegralWidth width, long value) {
        return new IRValue.IntegralValue(width, value);
    }

    private static IRValue floating(IRValue.FloatingWidth width, double value) {
        return new IRValue.FloatingValue(width, value);
    }

    private static IRValue decimal(IRValue.DecimalKind kind, Number value) {
        return new IRValue.DecimalValue(kind, value);
    }

    private record Vector(String key, SchemaType expectedType, IRValue value) {
    }

    private record Rejection(String key, SchemaType expectedType, byte[] bytes) {
    }
}
