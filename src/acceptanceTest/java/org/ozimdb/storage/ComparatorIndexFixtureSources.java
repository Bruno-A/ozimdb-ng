package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the comparator and single-field-index fixture of ticket 20.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It prints the
 * contract-level observations (sorted/equality/range row ids, error codes, catalog
 * identities, and recorded internal plans) its acceptance suite pins. Every
 * scenario runs against a fresh database directory.</p>
 */
final class ComparatorIndexFixtureSources {

    private ComparatorIndexFixtureSources() {
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.cmp;

                import java.math.BigDecimal;
                import java.math.BigInteger;
                import java.nio.charset.StandardCharsets;
                import java.nio.file.Path;
                import java.time.Duration;
                import java.time.Instant;
                import java.time.LocalDate;
                import java.time.LocalDateTime;
                import java.time.LocalTime;
                import java.time.OffsetDateTime;
                import java.time.OffsetTime;
                import java.time.Period;
                import java.time.ZoneId;
                import java.time.ZoneOffset;
                import java.time.ZonedDateTime;
                import java.util.LinkedHashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.Optional;
                import java.util.Set;
                import java.util.UUID;
                import java.util.function.Function;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.index.IndexDefinition;
                import org.ozim.db.api.index.IndexId;
                import org.ozim.db.api.query.FieldRef;
                import org.ozim.db.api.query.Predicate;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.test.support.storage.CheckpointControl;
                import org.ozim.db.test.support.storage.EngineCheckpointControl;
                import org.ozim.db.test.support.storage.EngineQueryPlanRecorder;
                import org.ozim.db.test.support.storage.QueryPlanRecorder;

                public final class CmpMain {

                    private static Path directory;

                    private CmpMain() {
                    }

                    public static void main(String[] args) {
                        directory = Path.of(args[0]);
                        String scenario = "vectors";
                        for (int index = 1; index < args.length; index++) {
                            if (args[index].startsWith("scenario=")) {
                                scenario = args[index].substring("scenario=".length());
                            }
                        }
                        try {
                            switch (scenario) {
                                case "vectors" -> vectors();
                                case "ineligible" -> ineligible();
                                case "indexes" -> indexes();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    // ---------- models ----------

                    public record BoolRow(String id, boolean v, Boolean bv) {}
                    public record ByteRow(String id, byte v, Byte bv) {}
                    public record ShortRow(String id, short v, Short bv) {}
                    public record IntRow(String id, int v, Integer bv) {}
                    public record LongRow(String id, long v, Long bv) {}
                    public record FloatRow(String id, float v, Float bv) {}
                    public record DoubleRow(String id, double v, Double bv) {}
                    public record CharRow(String id, char v, Character bv) {}
                    public record TextRow(String id, String v) {}
                    public record DecRow(String id, BigDecimal dec, BigInteger big) {}
                    public record UuidRow(String id, UUID v) {}
                    public record BytesRow(String id, byte[] v) {}
                    public enum Fruit { ZEBRA, APPLE, MANGO }
                    public record EnumRow(String id, Fruit v) {}
                    public record TemporalRow(String id, Instant instant, Duration duration,
                            LocalDate date, LocalDateTime dateTime, LocalTime time,
                            OffsetDateTime offsetDateTime, OffsetTime offsetTime, ZoneOffset zoneOffset) {}
                    public record Pet(String name) {}
                    public record OpaqueVal(String text) {}
                    public record BadRow(String id, Period period, ZonedDateTime zoned, ZoneId zone,
                            OpaqueVal opaque, String[] arr, List<String> tags, Set<String> set,
                            Map<String, String> map, Optional<String> opt, Pet pet) {}
                    public record Idx(String id, Integer age, String name, BigDecimal amount, List<String> tags) {}

                    public static final class OpaqueAdapter implements TypeAdapter<OpaqueVal> {
                        @Override public AdapterId id() { return AdapterId.of("opaque-val"); }
                        @Override public int version() { return 1; }
                        @Override public IRValue encode(OpaqueVal value) {
                            return new IRValue.OpaqueValue(AdapterId.of("opaque-val"), 1,
                                    value.text().getBytes(StandardCharsets.UTF_8));
                        }
                        @Override public OpaqueVal decode(IRValue value) {
                            return new OpaqueVal(new String(((IRValue.OpaqueValue) value).value(), StandardCharsets.UTF_8));
                        }
                    }

                    // ---------- eligible comparator vectors ----------

                    private static void vectors() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(
                                        SchemaDefinition.builder(BoolRow.class).field(BoolRow::id).field(BoolRow::v).field(BoolRow::bv).build(),
                                        SchemaDefinition.builder(ByteRow.class).field(ByteRow::id).field(ByteRow::v).field(ByteRow::bv).build(),
                                        SchemaDefinition.builder(ShortRow.class).field(ShortRow::id).field(ShortRow::v).field(ShortRow::bv).build(),
                                        SchemaDefinition.builder(IntRow.class).field(IntRow::id).field(IntRow::v).field(IntRow::bv).build(),
                                        SchemaDefinition.builder(LongRow.class).field(LongRow::id).field(LongRow::v).field(LongRow::bv).build(),
                                        SchemaDefinition.builder(FloatRow.class).field(FloatRow::id).field(FloatRow::v).field(FloatRow::bv).build(),
                                        SchemaDefinition.builder(DoubleRow.class).field(DoubleRow::id).field(DoubleRow::v).field(DoubleRow::bv).build(),
                                        SchemaDefinition.builder(CharRow.class).field(CharRow::id).field(CharRow::v).field(CharRow::bv).build(),
                                        SchemaDefinition.builder(TextRow.class).field(TextRow::id).field(TextRow::v).build(),
                                        SchemaDefinition.builder(DecRow.class).field(DecRow::id).field(DecRow::dec).field(DecRow::big).build(),
                                        SchemaDefinition.builder(UuidRow.class).field(UuidRow::id).field(UuidRow::v).build(),
                                        SchemaDefinition.builder(BytesRow.class).field(BytesRow::id).field(BytesRow::v).build(),
                                        SchemaDefinition.builder(EnumRow.class).field(EnumRow::id).field(EnumRow::v).build(),
                                        SchemaDefinition.builder(TemporalRow.class).field(TemporalRow::id).field(TemporalRow::instant)
                                                .field(TemporalRow::duration).field(TemporalRow::date).field(TemporalRow::dateTime)
                                                .field(TemporalRow::time).field(TemporalRow::offsetDateTime).field(TemporalRow::offsetTime)
                                                .field(TemporalRow::zoneOffset).build());
                                tx.persist(new BoolRow("bt", true, Boolean.TRUE));
                                tx.persist(new BoolRow("bn", false, null));
                                tx.persist(new BoolRow("bf", false, Boolean.FALSE));
                                tx.persist(new ByteRow("hi", (byte) 127, (byte) 127));
                                tx.persist(new ByteRow("lo", Byte.MIN_VALUE, Byte.MIN_VALUE));
                                tx.persist(new ByteRow("zero", (byte) 0, (byte) 0));
                                tx.persist(new ShortRow("hi", Short.MAX_VALUE, Short.MAX_VALUE));
                                tx.persist(new ShortRow("lo", Short.MIN_VALUE, Short.MIN_VALUE));
                                tx.persist(new ShortRow("neg", (short) -1, (short) -1));
                                tx.persist(new IntRow("max", Integer.MAX_VALUE, Integer.MAX_VALUE));
                                tx.persist(new IntRow("min", Integer.MIN_VALUE, Integer.MIN_VALUE));
                                tx.persist(new IntRow("neg", -1, -1));
                                tx.persist(new IntRow("zero", 0, 0));
                                tx.persist(new LongRow("max", Long.MAX_VALUE, Long.MAX_VALUE));
                                tx.persist(new LongRow("min", Long.MIN_VALUE, Long.MIN_VALUE));
                                tx.persist(new LongRow("neg", -5L, -5L));
                                tx.persist(new FloatRow("nan", Float.NaN, Float.NaN));
                                tx.persist(new FloatRow("pinf", Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY));
                                tx.persist(new FloatRow("ninf", Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY));
                                tx.persist(new FloatRow("neg", -1.5f, -1.5f));
                                tx.persist(new FloatRow("nzero", -0.0f, -0.0f));
                                tx.persist(new FloatRow("pzero", 0.0f, 0.0f));
                                tx.persist(new FloatRow("tiny", Float.MIN_VALUE, Float.MIN_VALUE));
                                tx.persist(new FloatRow("val", 2.5f, 2.5f));
                                tx.persist(new DoubleRow("nan", Double.NaN, Double.NaN));
                                tx.persist(new DoubleRow("pinf", Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY));
                                tx.persist(new DoubleRow("ninf", Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY));
                                tx.persist(new DoubleRow("neg", -1.5d, -1.5d));
                                tx.persist(new DoubleRow("nzero", -0.0d, -0.0d));
                                tx.persist(new DoubleRow("pzero", 0.0d, 0.0d));
                                tx.persist(new DoubleRow("tiny", Double.MIN_VALUE, Double.MIN_VALUE));
                                tx.persist(new DoubleRow("val", 2.5d, 2.5d));
                                tx.persist(new CharRow("hi", '\\uFFFF', '\\uFFFF'));
                                tx.persist(new CharRow("lo", '\\0', '\\0'));
                                tx.persist(new CharRow("mid", 'A', 'A'));
                                tx.persist(new CharRow("edge", '\\uD7FF', '\\uD7FF'));
                                String emoji = new String(Character.toChars(0x1F600));
                                tx.persist(new TextRow("emoji", emoji));
                                tx.persist(new TextRow("fffd", "\\uFFFD"));
                                tx.persist(new TextRow("b", "b"));
                                tx.persist(new TextRow("empty", ""));
                                tx.persist(new TextRow("a", "a"));
                                tx.persist(new TextRow("aa", "aa"));
                                tx.persist(new DecRow("dec1000", new BigDecimal("1000"), new BigInteger("1000000000000000000000000000000")));
                                tx.persist(new DecRow("dec2", new BigDecimal("2.0"), BigInteger.valueOf(-1)));
                                tx.persist(new DecRow("dec10", new BigDecimal("10.0"), BigInteger.ZERO));
                                tx.persist(new DecRow("dec1a", new BigDecimal("1.00"), new BigInteger("12345678901234567890")));
                                tx.persist(new DecRow("dec1b", new BigDecimal("1.0"), BigInteger.valueOf(5)));
                                tx.persist(new DecRow("decneg", new BigDecimal("-5.00"), new BigInteger("-1000000000000000000000000000000")));
                                tx.persist(new UuidRow("hiF", UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff")));
                                tx.persist(new UuidRow("mid8", UUID.fromString("80000000-0000-0000-0000-000000000000")));
                                tx.persist(new UuidRow("lo", UUID.fromString("00000000-0000-0000-0000-000000000001")));
                                tx.persist(new UuidRow("hi7", UUID.fromString("7fff0000-0000-0000-0000-000000000000")));
                                tx.persist(new BytesRow("ff", new byte[] {(byte) 0xFF}));
                                tx.persist(new BytesRow("p12", new byte[] {1, 2}));
                                tx.persist(new BytesRow("empty", new byte[0]));
                                tx.persist(new BytesRow("p1", new byte[] {1}));
                                tx.persist(new BytesRow("p10", new byte[] {1, 0}));
                                tx.persist(new BytesRow("two", new byte[] {2}));
                                tx.persist(new BytesRow("zero", new byte[] {0}));
                                tx.persist(new EnumRow("zebra", Fruit.ZEBRA));
                                tx.persist(new EnumRow("apple", Fruit.APPLE));
                                tx.persist(new EnumRow("mango", Fruit.MANGO));
                                tx.persist(new TemporalRow("a",
                                        Instant.parse("2025-01-01T00:00:00Z"), Duration.ofSeconds(3),
                                        LocalDate.parse("2024-01-01"), LocalDateTime.parse("2024-01-01T00:00:00"),
                                        LocalTime.parse("12:00:00"), OffsetDateTime.parse("2024-01-01T12:00:00+02:00"),
                                        OffsetTime.parse("12:00:00+00:00"), ZoneOffset.ofHours(2)));
                                tx.persist(new TemporalRow("b",
                                        Instant.parse("2024-01-01T00:00:00Z"), Duration.ofSeconds(1),
                                        LocalDate.parse("2024-03-01"), LocalDateTime.parse("2024-03-01T00:00:00"),
                                        LocalTime.parse("01:00:00"), OffsetDateTime.parse("2024-01-01T11:00:00Z"),
                                        OffsetTime.parse("12:00:00+02:00"), ZoneOffset.ofHours(-5)));
                                tx.persist(new TemporalRow("c",
                                        Instant.parse("2024-06-01T00:00:00Z"), Duration.ofSeconds(2),
                                        LocalDate.parse("2024-02-01"), LocalDateTime.parse("2024-02-01T00:00:00"),
                                        LocalTime.parse("23:00:00"), OffsetDateTime.parse("2024-01-02T00:00:00Z"),
                                        OffsetTime.parse("13:00:00-05:00"), ZoneOffset.UTC));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("bool.asc", sortedIds(read, BoolRow.class, FieldRef.field(BoolRow::v), BoolRow::id));
                                print("bool.desc", descIds(read, BoolRow.class, FieldRef.field(BoolRow::v), BoolRow::id));
                                print("bool.boxedAsc", sortedIds(read, BoolRow.class, FieldRef.field(BoolRow::bv), BoolRow::id));
                                print("bool.eqTrue", whereIds(read, BoolRow.class, FieldRef.field(BoolRow::v).eq(true), BoolRow::id));
                                print("bool.gtFalse", whereIds(read, BoolRow.class, FieldRef.field(BoolRow::v).gt(false), BoolRow::id));
                                print("byte.asc", sortedIds(read, ByteRow.class, FieldRef.field(ByteRow::v), ByteRow::id));
                                print("byte.boxedAsc", sortedIds(read, ByteRow.class, FieldRef.field(ByteRow::bv), ByteRow::id));
                                print("byte.eqMin", whereIds(read, ByteRow.class, FieldRef.field(ByteRow::v).eq(Byte.MIN_VALUE), ByteRow::id));
                                print("byte.gtZero", whereIds(read, ByteRow.class, FieldRef.field(ByteRow::v).gt((byte) 0), ByteRow::id));
                                print("short.asc", sortedIds(read, ShortRow.class, FieldRef.field(ShortRow::v), ShortRow::id));
                                print("short.boxedAsc", sortedIds(read, ShortRow.class, FieldRef.field(ShortRow::bv), ShortRow::id));
                                print("short.ltZero", whereIds(read, ShortRow.class, FieldRef.field(ShortRow::v).lt((short) 0), ShortRow::id));
                                print("int.asc", sortedIds(read, IntRow.class, FieldRef.field(IntRow::v), IntRow::id));
                                print("int.boxedAsc", sortedIds(read, IntRow.class, FieldRef.field(IntRow::bv), IntRow::id));
                                print("int.eqMax", whereIds(read, IntRow.class, FieldRef.field(IntRow::v).eq(Integer.MAX_VALUE), IntRow::id));
                                print("int.ltZero", whereIds(read, IntRow.class, FieldRef.field(IntRow::v).lt(0), IntRow::id));
                                print("int.geMax", whereIds(read, IntRow.class, FieldRef.field(IntRow::v).ge(Integer.MAX_VALUE), IntRow::id));
                                print("long.asc", sortedIds(read, LongRow.class, FieldRef.field(LongRow::v), LongRow::id));
                                print("long.boxedAsc", sortedIds(read, LongRow.class, FieldRef.field(LongRow::bv), LongRow::id));
                                print("long.gtNeg", whereIds(read, LongRow.class, FieldRef.field(LongRow::v).gt(-5L), LongRow::id));
                                print("float.asc", sortedIds(read, FloatRow.class, FieldRef.field(FloatRow::v), FloatRow::id));
                                print("float.desc", descIds(read, FloatRow.class, FieldRef.field(FloatRow::v), FloatRow::id));
                                print("float.boxedAsc", sortedIds(read, FloatRow.class, FieldRef.field(FloatRow::bv), FloatRow::id));
                                print("float.eqNaN", whereIds(read, FloatRow.class, FieldRef.field(FloatRow::v).eq(Float.NaN), FloatRow::id));
                                print("float.ltNaN", whereIds(read, FloatRow.class, FieldRef.field(FloatRow::v).lt(Float.NaN), FloatRow::id));
                                print("float.gtNaN", whereIds(read, FloatRow.class, FieldRef.field(FloatRow::v).gt(Float.NaN), FloatRow::id));
                                print("float.eqNegZero", whereIds(read, FloatRow.class, FieldRef.field(FloatRow::v).eq(-0.0f), FloatRow::id));
                                print("float.eqPosZero", whereIds(read, FloatRow.class, FieldRef.field(FloatRow::v).eq(0.0f), FloatRow::id));
                                print("float.geNegZero", whereIds(read, FloatRow.class, FieldRef.field(FloatRow::v).ge(-0.0f), FloatRow::id));
                                print("float.ltPosZero", whereIds(read, FloatRow.class, FieldRef.field(FloatRow::v).lt(0.0f), FloatRow::id));
                                print("double.asc", sortedIds(read, DoubleRow.class, FieldRef.field(DoubleRow::v), DoubleRow::id));
                                print("double.desc", descIds(read, DoubleRow.class, FieldRef.field(DoubleRow::v), DoubleRow::id));
                                print("double.boxedAsc", sortedIds(read, DoubleRow.class, FieldRef.field(DoubleRow::bv), DoubleRow::id));
                                print("double.eqNaN", whereIds(read, DoubleRow.class, FieldRef.field(DoubleRow::v).eq(Double.NaN), DoubleRow::id));
                                print("double.ltNaN", whereIds(read, DoubleRow.class, FieldRef.field(DoubleRow::v).lt(Double.NaN), DoubleRow::id));
                                print("double.gtNaN", whereIds(read, DoubleRow.class, FieldRef.field(DoubleRow::v).gt(Double.NaN), DoubleRow::id));
                                print("double.eqNegZero", whereIds(read, DoubleRow.class, FieldRef.field(DoubleRow::v).eq(-0.0d), DoubleRow::id));
                                print("double.eqPosZero", whereIds(read, DoubleRow.class, FieldRef.field(DoubleRow::v).eq(0.0d), DoubleRow::id));
                                print("char.asc", sortedIds(read, CharRow.class, FieldRef.field(CharRow::v), CharRow::id));
                                print("char.boxedAsc", sortedIds(read, CharRow.class, FieldRef.field(CharRow::bv), CharRow::id));
                                print("char.eqNul", whereIds(read, CharRow.class, FieldRef.field(CharRow::v).eq('\\0'), CharRow::id));
                                print("char.gtA", whereIds(read, CharRow.class, FieldRef.field(CharRow::v).gt('A'), CharRow::id));
                                print("text.asc", sortedIds(read, TextRow.class, FieldRef.field(TextRow::v), TextRow::id));
                                print("text.desc", descIds(read, TextRow.class, FieldRef.field(TextRow::v), TextRow::id));
                                print("text.eqAa", whereIds(read, TextRow.class, FieldRef.field(TextRow::v).eq("aa"), TextRow::id));
                                print("text.gtB", whereIds(read, TextRow.class, FieldRef.field(TextRow::v).gt("b"), TextRow::id));
                                print("text.ltB", whereIds(read, TextRow.class, FieldRef.field(TextRow::v).lt("b"), TextRow::id));
                                print("text.geEmoji", whereIds(read, TextRow.class,
                                        FieldRef.field(TextRow::v).ge(new String(Character.toChars(0x1F600))), TextRow::id));
                                print("dec.asc", sortedIds(read, DecRow.class, FieldRef.field(DecRow::dec), DecRow::id));
                                print("dec.desc", descIds(read, DecRow.class, FieldRef.field(DecRow::dec), DecRow::id));
                                print("dec.eqScale", whereIds(read, DecRow.class, FieldRef.field(DecRow::dec).eq(new BigDecimal("1.0")), DecRow::id));
                                print("dec.eqExp", whereIds(read, DecRow.class, FieldRef.field(DecRow::dec).eq(new BigDecimal("1E+3")), DecRow::id));
                                print("dec.gtScale", whereIds(read, DecRow.class, FieldRef.field(DecRow::dec).gt(new BigDecimal("1.00")), DecRow::id));
                                print("big.asc", sortedIds(read, DecRow.class, FieldRef.field(DecRow::big), DecRow::id));
                                print("big.eq5", whereIds(read, DecRow.class, FieldRef.field(DecRow::big).eq(BigInteger.valueOf(5)), DecRow::id));
                                print("uuid.asc", sortedIds(read, UuidRow.class, FieldRef.field(UuidRow::v), UuidRow::id));
                                print("uuid.gt7", whereIds(read, UuidRow.class,
                                        FieldRef.field(UuidRow::v).gt(UUID.fromString("7fff0000-0000-0000-0000-000000000000")), UuidRow::id));
                                print("uuid.eqLo", whereIds(read, UuidRow.class,
                                        FieldRef.field(UuidRow::v).eq(UUID.fromString("00000000-0000-0000-0000-000000000001")), UuidRow::id));
                                print("bytes.asc", sortedIds(read, BytesRow.class, FieldRef.field(BytesRow::v), BytesRow::id));
                                print("bytes.eq12", whereIds(read, BytesRow.class, FieldRef.field(BytesRow::v).eq(new byte[] {1, 2}), BytesRow::id));
                                print("bytes.gt1", whereIds(read, BytesRow.class, FieldRef.field(BytesRow::v).gt(new byte[] {1}), BytesRow::id));
                                print("bytes.lt1", whereIds(read, BytesRow.class, FieldRef.field(BytesRow::v).lt(new byte[] {1}), BytesRow::id));
                                print("enum.asc", sortedIds(read, EnumRow.class, FieldRef.field(EnumRow::v), EnumRow::id));
                                print("enum.gtApple", whereIds(read, EnumRow.class, FieldRef.field(EnumRow::v).gt(Fruit.APPLE), EnumRow::id));
                                print("temp.instantAsc", sortedIds(read, TemporalRow.class, FieldRef.field(TemporalRow::instant), TemporalRow::id));
                                print("temp.durationAsc", sortedIds(read, TemporalRow.class, FieldRef.field(TemporalRow::duration), TemporalRow::id));
                                print("temp.dateAsc", sortedIds(read, TemporalRow.class, FieldRef.field(TemporalRow::date), TemporalRow::id));
                                print("temp.dateTimeAsc", sortedIds(read, TemporalRow.class, FieldRef.field(TemporalRow::dateTime), TemporalRow::id));
                                print("temp.timeAsc", sortedIds(read, TemporalRow.class, FieldRef.field(TemporalRow::time), TemporalRow::id));
                                print("temp.offsetDateTimeAsc", sortedIds(read, TemporalRow.class, FieldRef.field(TemporalRow::offsetDateTime), TemporalRow::id));
                                print("temp.offsetTimeAsc", sortedIds(read, TemporalRow.class, FieldRef.field(TemporalRow::offsetTime), TemporalRow::id));
                                print("temp.zoneOffsetAsc", sortedIds(read, TemporalRow.class, FieldRef.field(TemporalRow::zoneOffset), TemporalRow::id));
                                print("temp.instantGt", whereIds(read, TemporalRow.class,
                                        FieldRef.field(TemporalRow::instant).gt(Instant.parse("2024-01-01T00:00:00Z")), TemporalRow::id));
                                print("temp.offsetDateTimeEqInstant", whereIds(read, TemporalRow.class,
                                        FieldRef.field(TemporalRow::offsetDateTime).eq(OffsetDateTime.parse("2024-01-01T10:00:00Z")), TemporalRow::id));
                                print("temp.zoneOffsetEq", whereIds(read, TemporalRow.class,
                                        FieldRef.field(TemporalRow::zoneOffset).eq(ZoneOffset.ofHours(2)), TemporalRow::id));
                                print("temp.durationEq", whereIds(read, TemporalRow.class,
                                        FieldRef.field(TemporalRow::duration).eq(Duration.ofSeconds(2)), TemporalRow::id));
                                print("temp.offsetTimeGt", whereIds(read, TemporalRow.class,
                                        FieldRef.field(TemporalRow::offsetTime).gt(OffsetTime.parse("12:00:00+00:00")), TemporalRow::id));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("kind.compositeId", tx.indexes().define(
                                        IndexDefinition.builder(TextRow.class)
                                                .composite(TextRow::id, TextRow::v).build()).value());
                                print("kind.fullTextId", tx.indexes().define(
                                        IndexDefinition.builder(TextRow.class)
                                                .fullText(TextRow::v).build()).value());
                                print("kind.dupComposite", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(TextRow.class)
                                                .composite(TextRow::v, TextRow::v).build())));
                                print("kind.badTokenizer", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(TextRow.class)
                                                .fullText(TextRow::v, new UnregisteredTokenizer()).build())));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("kind.catalogSize", read.indexes().all().size());
                                print("kind.catalogKinds", read.indexes().all().stream()
                                        .map(d -> d.kind().name()).reduce("", (a, b) -> a.isEmpty() ? b : a + "," + b));
                            }
                        }
                    }

                    public static final class UnregisteredTokenizer implements org.ozim.db.api.index.Tokenizer {
                        @Override public org.ozim.db.api.index.TokenizerId id() {
                            return org.ozim.db.api.index.TokenizerId.of("unregistered-cmp");
                        }
                        @Override public List<String> tokenize(String text) {
                            if (text == null) {
                                throw new IllegalArgumentException("Text cannot be null");
                            }
                            return List.of(text.toLowerCase(java.util.Locale.ROOT));
                        }
                    }

                    // ---------- ineligible types: equality-only ----------

                    private static void ineligible() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(
                                        SchemaDefinition.builder(Pet.class).field(Pet::name).build(),
                                        SchemaDefinition.builder(OpaqueVal.class).field(OpaqueVal::text)
                                                .adapter(OpaqueVal::text, new OpaqueAdapter()).build(),
                                        badDefinition());
                                tx.persist(new BadRow("r1", Period.of(1, 2, 3),
                                        ZonedDateTime.parse("2024-01-01T10:00:00+01:00[Europe/Paris]"),
                                        ZoneId.of("Europe/Paris"), new OpaqueVal("x"),
                                        new String[] {"a", "b"}, List.of("a", "b"), Set.of("a", "b"),
                                        Map.of("a", "1", "b", "2"), Optional.of("x"), new Pet("rex")));
                                tx.persist(new BadRow("r2", Period.of(0, 0, 1),
                                        ZonedDateTime.parse("2024-01-01T10:00:00Z[UTC]"),
                                        ZoneId.of("UTC"), new OpaqueVal("y"),
                                        new String[] {"a"}, List.of("a"), Set.of("a"),
                                        Map.of("a", "1"), Optional.empty(), new Pet("fido")));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("bad.periodEq", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::period).eq(Period.of(1, 2, 3)), BadRow::id));
                                print("bad.zonedEq", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::zoned).eq(ZonedDateTime.parse("2024-01-01T10:00:00+01:00[Europe/Paris]")), BadRow::id));
                                print("bad.zoneEq", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::zone).eq(ZoneId.of("Europe/Paris")), BadRow::id));
                                print("bad.opaqueEq", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::opaque).eq(new OpaqueVal("x")), BadRow::id));
                                print("bad.arrayEq", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::arr).eq(new String[] {"a", "b"}), BadRow::id));
                                print("bad.listEq", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::tags).eq(List.of("a", "b")), BadRow::id));
                                print("bad.setEq", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::set).eq(Set.of("b", "a")), BadRow::id));
                                Map<String, String> reversed = new LinkedHashMap<>();
                                reversed.put("b", "2");
                                reversed.put("a", "1");
                                print("bad.mapEq", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::map).eq(reversed), BadRow::id));
                                print("bad.optEq", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::opt).eq(Optional.of("x")), BadRow::id));
                                print("bad.optEmptyEq", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::opt).eq(Optional.empty()), BadRow::id));
                                Pet rex = read.query(Pet.class)
                                        .where(FieldRef.field(Pet::name).eq("rex")).list().get(0);
                                print("bad.refEq", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::pet).eq(rex), BadRow::id));
                                print("bad.refDetached", codeOf(() -> read.query(BadRow.class)
                                        .where(FieldRef.field(BadRow::pet).eq(new Pet("rex")))));
                                print("bad.periodRange", codeOf(() -> read.query(BadRow.class)
                                        .where(FieldRef.field(BadRow::period).gt(Period.of(1, 2, 3)))));
                                print("bad.zonedRange", codeOf(() -> read.query(BadRow.class)
                                        .where(FieldRef.field(BadRow::zoned).gt(ZonedDateTime.parse("2024-01-01T10:00:00Z[UTC]")))));
                                print("bad.zoneRange", codeOf(() -> read.query(BadRow.class)
                                        .where(FieldRef.field(BadRow::zone).gt(ZoneId.of("UTC")))));
                                print("bad.opaqueRange", codeOf(() -> read.query(BadRow.class)
                                        .where(FieldRef.field(BadRow::opaque).gt(new OpaqueVal("x")))));
                                print("bad.arrayRange", codeOf(() -> read.query(BadRow.class)
                                        .where(FieldRef.field(BadRow::arr).gt(new String[] {"a"}))));
                                print("bad.listRange", codeOf(() -> read.query(BadRow.class)
                                        .where(FieldRef.field(BadRow::tags).gt(List.of("a")))));
                                print("bad.setRange", codeOf(() -> read.query(BadRow.class)
                                        .where(FieldRef.field(BadRow::set).gt(Set.of("a")))));
                                print("bad.mapRange", codeOf(() -> read.query(BadRow.class)
                                        .where(FieldRef.field(BadRow::map).gt(Map.of("a", "1")))));
                                print("bad.optRange", codeOf(() -> read.query(BadRow.class)
                                        .where(FieldRef.field(BadRow::opt).gt(Optional.of("x")))));
                                print("bad.refRange", codeOf(() -> read.query(BadRow.class)
                                        .where(FieldRef.field(BadRow::pet).gt(rex))));
                                print("bad.periodSort", codeOf(() -> read.query(BadRow.class)
                                        .orderBy(FieldRef.field(BadRow::period).asc())));
                                print("bad.zonedSort", codeOf(() -> read.query(BadRow.class)
                                        .orderBy(FieldRef.field(BadRow::zoned).asc())));
                                print("bad.zoneSort", codeOf(() -> read.query(BadRow.class)
                                        .orderBy(FieldRef.field(BadRow::zone).asc())));
                                print("bad.opaqueSort", codeOf(() -> read.query(BadRow.class)
                                        .orderBy(FieldRef.field(BadRow::opaque).asc())));
                                print("bad.arraySort", codeOf(() -> read.query(BadRow.class)
                                        .orderBy(FieldRef.field(BadRow::arr).asc())));
                                print("bad.listSort", codeOf(() -> read.query(BadRow.class)
                                        .orderBy(FieldRef.field(BadRow::tags).asc())));
                                print("bad.setSort", codeOf(() -> read.query(BadRow.class)
                                        .orderBy(FieldRef.field(BadRow::set).asc())));
                                print("bad.mapSort", codeOf(() -> read.query(BadRow.class)
                                        .orderBy(FieldRef.field(BadRow::map).asc())));
                                print("bad.optSort", codeOf(() -> read.query(BadRow.class)
                                        .orderBy(FieldRef.field(BadRow::opt).asc())));
                                print("bad.refSort", codeOf(() -> read.query(BadRow.class)
                                        .orderBy(FieldRef.field(BadRow::pet).asc())));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("bad.periodIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(BadRow.class).singleField(BadRow::period).build())));
                                print("bad.zonedIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(BadRow.class).singleField(BadRow::zoned).build())));
                                print("bad.zoneIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(BadRow.class).singleField(BadRow::zone).build())));
                                print("bad.opaqueIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(BadRow.class).singleField(BadRow::opaque).build())));
                                print("bad.arrayIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(BadRow.class).singleField(BadRow::arr).build())));
                                print("bad.listIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(BadRow.class).singleField(BadRow::tags).build())));
                                print("bad.setIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(BadRow.class).singleField(BadRow::set).build())));
                                print("bad.mapIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(BadRow.class).singleField(BadRow::map).build())));
                                print("bad.optIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(BadRow.class).singleField(BadRow::opt).build())));
                                print("bad.refIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(BadRow.class).singleField(BadRow::pet).build())));
                                print("bad.compositeIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(BadRow.class).composite(BadRow::id, BadRow::period).build())));
                                tx.persist(new BadRow("r3", Period.of(9, 9, 9),
                                        ZonedDateTime.parse("2024-01-01T10:00:00Z[UTC]"),
                                        ZoneId.of("UTC"), new OpaqueVal("z"),
                                        new String[] {"z"}, List.of("z"), Set.of("z"),
                                        Map.of("z", "9"), Optional.empty(), new Pet("zed")));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("bad.catalogAfterRejects", read.indexes().all().size());
                                print("bad.txStillUsable", whereIds(read, BadRow.class,
                                        FieldRef.field(BadRow::period).eq(Period.of(9, 9, 9)), BadRow::id));
                            }
                        }
                    }

                    private static SchemaDefinition badDefinition() {
                        return SchemaDefinition.builder(BadRow.class)
                                .field(BadRow::id).field(BadRow::period).field(BadRow::zoned).field(BadRow::zone)
                                .field(BadRow::opaque).field(BadRow::arr).field(BadRow::tags).field(BadRow::set)
                                .field(BadRow::map).field(BadRow::opt).field(BadRow::pet)
                                .adapter(BadRow::opaque, new OpaqueAdapter())
                                .build();
                    }

                    // ---------- transactional single-field indexes ----------

                    private static void indexes() {
                        try (QueryPlanRecorder plans = EngineQueryPlanRecorder.install();
                                CheckpointControl checkpoints = EngineCheckpointControl.install(1000)) {
                            String ageId;
                            try (Database database = Database.open(directory)) {
                                ageId = commitSeed(database);
                                print("idx.seedCatalog", catalogIds(database));
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    FieldRef<Idx, Integer> age = FieldRef.field(Idx::age);
                                    print("idx.scanEq", whereIds(read, Idx.class, age.eq(30), Idx::id));
                                    print("idx.scanEqPlan", planOf(plans));
                                    print("idx.scanNullAge", whereIds(read, Idx.class, age.isNull(), Idx::id));
                                    print("idx.scanGt", whereIds(read, Idx.class, age.gt(30), Idx::id));
                                    print("idx.scanAmountEq", whereIds(read, Idx.class,
                                            FieldRef.field(Idx::amount).eq(new BigDecimal("1.0")), Idx::id));
                                    print("idx.scanAmountPlan", planOf(plans));
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    var beforeDefine = tx.query(Idx.class)
                                            .where(FieldRef.field(Idx::age).eq(30));
                                    IndexId ageIndex = tx.indexes().define(
                                            IndexDefinition.builder(Idx.class).singleField(Idx::age).build());
                                    print("idx.ageIndexId", ageIndex.value());
                                    tx.persist(new Idx("e", 30, "e-name", new BigDecimal("3.0"), List.of("y")));
                                    print("idx.stagedBeforeDefine", idsOf(beforeDefine.list()));
                                    print("idx.stagedBeforePlan", planOf(plans));
                                    print("idx.stagedAfterDefine", whereIds(tx, Idx.class,
                                            FieldRef.field(Idx::age).eq(30), Idx::id));
                                    print("idx.stagedAfterPlan", planOf(plans));
                                    tx.commit();
                                }
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("idx.catalogAfterDefine", catalogIds(read));
                                    FieldRef<Idx, Integer> age = FieldRef.field(Idx::age);
                                    print("idx.indexEq", whereIds(read, Idx.class, age.eq(30), Idx::id));
                                    print("idx.indexEqPlan", planOf(plans));
                                    print("idx.indexNull", whereIds(read, Idx.class, age.isNull(), Idx::id));
                                    print("idx.indexNullPlan", planOf(plans));
                                    print("idx.indexNotNull", whereIds(read, Idx.class, age.isNotNull(), Idx::id));
                                    print("idx.indexRange", whereIds(read, Idx.class,
                                            age.ge(30).and(age.lt(41)), Idx::id));
                                    print("idx.indexRangePlan", planOf(plans));
                                    print("idx.indexResidual", whereIds(read, Idx.class,
                                            age.eq(30).and(FieldRef.field(Idx::tags).eq(List.of("x"))), Idx::id));
                                    print("idx.indexResidualPlan", planOf(plans));
                                    print("idx.indexNe", whereIds(read, Idx.class, age.ne(30), Idx::id));
                                    print("idx.indexNePlan", planOf(plans));
                                    print("idx.indexOr", whereIds(read, Idx.class,
                                            age.eq(30).or(FieldRef.field(Idx::name).eq("a-name")), Idx::id));
                                    print("idx.indexOrPlan", planOf(plans));
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    IndexId aborted = tx.indexes().define(
                                            IndexDefinition.builder(Idx.class).singleField(Idx::name).build());
                                    print("idx.abortedDefineId", aborted.value());
                                    tx.persist(new Idx("f", 99, "f-name", new BigDecimal("9.0"), List.of("z")));
                                    tx.rollback();
                                }
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("idx.catalogAfterAbort", catalogIds(read));
                                    print("idx.abortedRowAbsent", whereIds(read, Idx.class,
                                            FieldRef.field(Idx::name).eq("f-name"), Idx::id));
                                    print("idx.abortedRowPlan", planOf(plans));
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    IndexId nameIndex = tx.indexes().define(
                                            IndexDefinition.builder(Idx.class).singleField(Idx::name).build());
                                    print("idx.nameIndexId", nameIndex.value());
                                    IndexId amountIndex = tx.indexes().define(
                                            IndexDefinition.builder(Idx.class).singleField(Idx::amount).build());
                                    print("idx.amountIndexId", amountIndex.value());
                                    IndexId dupAge = tx.indexes().define(
                                            IndexDefinition.builder(Idx.class).singleField(Idx::age).build());
                                    print("idx.dupAgeIndexId", dupAge.value());
                                    tx.persist(new Idx("g", 41, "g-name", new BigDecimal("1.00"), List.of("x")));
                                    tx.commit();
                                }
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("idx.catalogDuplicates", catalogIds(read));
                                    print("idx.amountEqScale", whereIds(read, Idx.class,
                                            FieldRef.field(Idx::amount).eq(new BigDecimal("1.0")), Idx::id));
                                    print("idx.amountEqPlan", planOf(plans));
                                    print("idx.dupAgeEq", whereIds(read, Idx.class,
                                            FieldRef.field(Idx::age).eq(30), Idx::id));
                                    print("idx.dupAgePlan", planOf(plans));
                                    print("idx.nameEq", whereIds(read, Idx.class,
                                            FieldRef.field(Idx::name).eq("a-name"), Idx::id));
                                    print("idx.nameEqPlan", planOf(plans));
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    print("idx.dropUnknown", codeOf(() -> tx.indexes().drop(IndexId.of(999))));
                                    print("idx.defineTags", codeOf(() -> tx.indexes().define(
                                            IndexDefinition.builder(Idx.class).singleField(Idx::tags).build())));
                                    IndexId net = tx.indexes().define(
                                            IndexDefinition.builder(Idx.class).singleField(Idx::name).build());
                                    print("idx.netDefineId", net.value());
                                    tx.indexes().drop(net);
                                    tx.persist(new Idx("h", 7, "h-name", new BigDecimal("7.0"), List.of("x")));
                                    tx.commit();
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    IndexId reused = tx.indexes().define(
                                            IndexDefinition.builder(Idx.class).singleField(Idx::name).build());
                                    print("idx.reusedAfterNetId", reused.value());
                                    tx.commit();
                                }
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("idx.catalogAfterNetReuse", catalogIds(read));
                                }
                                checkpoints.requestAndAwait();
                            }
                            String afterCheckpoint;
                            try (Database database = openBound()) {
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    afterCheckpoint = catalogIds(read);
                                    print("idx.indexEqAfterCheckpoint", whereIds(read, Idx.class,
                                            FieldRef.field(Idx::age).eq(30), Idx::id));
                                    print("idx.planAfterCheckpoint", planOf(plans));
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.indexes().drop(IndexId.of(5));
                                    tx.commit();
                                }
                            }
                            print("idx.catalogAfterCheckpoint", afterCheckpoint);
                            try (Database database = openBound()) {
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    IndexId fresh = tx.indexes().define(
                                            IndexDefinition.builder(Idx.class).singleField(Idx::amount).build());
                                    print("idx.freshAfterDropId", fresh.value());
                                    tx.commit();
                                }
                                checkpoints.requestAndAwait();
                            }
                            try (Database database = openBound()) {
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("idx.finalCatalog", catalogIds(read));
                                    print("idx.finalAmountEq", whereIds(read, Idx.class,
                                            FieldRef.field(Idx::amount).eq(new BigDecimal("1.0")), Idx::id));
                                    print("idx.finalAmountPlan", planOf(plans));
                                }
                            }
                            print("idx.ageIndexIdAgain", ageId);
                        }
                    }

                    private static SchemaDefinition idxDefinition() {
                        return SchemaDefinition.builder(Idx.class)
                                .field(Idx::id).field(Idx::age).field(Idx::name)
                                .field(Idx::amount).field(Idx::tags).build();
                    }

                    private static Database openBound() {
                        return Database.builder(directory).schema(idxDefinition()).open();
                    }

                    private static String commitSeed(Database database) {
                        try (Session session = database.session(); WriteTransaction tx = session.write()) {
                            tx.schemas().register(idxDefinition());
                            tx.persist(new Idx("a", 30, "a-name", new BigDecimal("1.00"), List.of("x")));
                            tx.persist(new Idx("b", null, "b-name", new BigDecimal("2.0"), List.of("x")));
                            tx.persist(new Idx("c", 41, "c-name", new BigDecimal("1.0"), List.of("x")));
                            tx.persist(new Idx("d", 30, "d-name", new BigDecimal("10.0"), List.of("x")));
                            tx.commit();
                        }
                        return "seeded";
                    }

                    // ---------- helpers ----------

                    private static <T> String sortedIds(ReadTransaction read, Class<T> type,
                            FieldRef<T, ?> field, Function<T, String> idOf) {
                        return idsOf(read.query(type).orderBy(field.asc()).list(), idOf);
                    }

                    private static <T> String descIds(ReadTransaction read, Class<T> type,
                            FieldRef<T, ?> field, Function<T, String> idOf) {
                        return idsOf(read.query(type).orderBy(field.desc()).list(), idOf);
                    }

                    private static <T> String whereIds(ReadTransaction read, Class<T> type,
                            Predicate<? super T> predicate, Function<T, String> idOf) {
                        return idsOf(read.query(type).where(predicate).list(), idOf);
                    }

                    private static <T> String whereIds(WriteTransaction tx, Class<T> type,
                            Predicate<? super T> predicate, Function<T, String> idOf) {
                        return idsOf(tx.query(type).where(predicate).list(), idOf);
                    }

                    private static <T> String idsOf(List<T> rows, Function<T, String> idOf) {
                        StringBuilder joined = new StringBuilder();
                        for (T row : rows) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(idOf.apply(row));
                        }
                        return joined.toString();
                    }

                    private static String idsOf(List<Idx> rows) {
                        return idsOf(rows, Idx::id);
                    }

                    private static String catalogIds(Database database) {
                        try (Session session = database.session(); ReadTransaction read = session.read()) {
                            return catalogIds(read);
                        }
                    }

                    private static String catalogIds(ReadTransaction read) {
                        StringBuilder joined = new StringBuilder();
                        for (var descriptor : read.indexes().all()) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(descriptor.indexId().value());
                        }
                        return joined.toString();
                    }

                    private static String planOf(QueryPlanRecorder recorder) {
                        QueryPlanRecorder.Plan plan = recorder.lastPlan();
                        if (plan == null) {
                            return "none";
                        }
                        return "op=" + plan.operation()
                                + ";used=" + joinLongs(plan.usedIndexIds())
                                + ";fallback=" + String.join(",", plan.fallbackReasons())
                                + ";residual=" + plan.residual();
                    }

                    private static String joinLongs(List<Long> values) {
                        StringBuilder joined = new StringBuilder();
                        for (Long value : values) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(value);
                        }
                        return joined.toString();
                    }

                    private static String codeOf(Runnable action) {
                        try {
                            action.run();
                            return "none";
                        } catch (OzimdbException failure) {
                            return failure.code().name();
                        } catch (RuntimeException failure) {
                            return failure.getClass().getSimpleName();
                        }
                    }

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        Map<String, String> sources = new java.util.HashMap<>();
        sources.put("org/ozimdb/test/cmp/CmpMain.java", mainClass());
        return sources;
    }
}
