package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the sort, pagination, and page-hydration fixture of ticket 19.
 *
 * <p>The fixture is a plain class-path consumer of the public API. Every scenario runs
 * against a fresh database directory and prints the contract-level observations (result
 * identities in order, construction and decode counts, error codes) its acceptance suite
 * pins, so expected orders are literal values derived from the governed decisions, never
 * recomputed through the code under test.</p>
 */
final class SortPaginationFixtureSources {

    private SortPaginationFixtureSources() {
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.sortpage;

                import java.lang.reflect.Field;
                import java.math.BigDecimal;
                import java.nio.file.Path;
                import java.time.OffsetDateTime;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.UUID;
                import java.util.concurrent.atomic.AtomicInteger;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.query.FieldRef;
                import org.ozim.db.api.query.Query;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.FieldId;
                import org.ozim.db.api.schema.IRObject;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.MigrationPath;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.SchemaType;
                import org.ozim.db.api.schema.Upcaster;
                import org.ozim.db.api.schema.UpcasterId;

                public final class SortPageMain {

                    private static Path directory;
                    private static final Map<String, String> options = new HashMap<>();

                    private SortPageMain() {
                    }

                    public static void main(String[] args) {
                        directory = Path.of(args[0]);
                        for (int index = 1; index < args.length; index++) {
                            int equals = args[index].indexOf('=');
                            if (equals > 0) {
                                options.put(args[index].substring(0, equals), args[index].substring(equals + 1));
                            }
                        }
                        String scenario = options.getOrDefault("scenario", "order");
                        try {
                            switch (scenario) {
                                case "order" -> order();
                                case "ordertypes" -> orderTypes();
                                case "page" -> page();
                                case "pagehydration" -> pageHydration();
                                case "cycle" -> cycle();
                                case "migrated" -> migrated();
                                case "validity" -> validity();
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

                    public record Row(String id, Integer age, String name) {}

                    public record PageRow(String id, int score) {}

                    public enum Color { ZEBRA, APPLE, MANGO }

                    public record TypedSort(String id, BigDecimal amount, UUID token, byte[] blob,
                            Float ratio, Color color, String text, OffsetDateTime at,
                            Boolean flag, Character ch) {}

                    public record Fragile(String name) {
                        public static final AtomicInteger CONSTRUCTIONS = new AtomicInteger();
                        public static final AtomicInteger BOOM_ATTEMPTS = new AtomicInteger();
                        public static volatile boolean armed;
                        public Fragile {
                            CONSTRUCTIONS.incrementAndGet();
                            if (armed && name.equals("b-boom")) {
                                BOOM_ATTEMPTS.incrementAndGet();
                                throw new IllegalStateException("boom");
                            }
                        }
                    }

                    public record AdaptedRow(String id, String secret) {}

                    public static final class ArmedAdapter implements TypeAdapter<String> {
                        public static volatile boolean armed;
                        public static final AtomicInteger DECODE_CALLS = new AtomicInteger();
                        @Override public AdapterId id() { return AdapterId.of("sortpage-armed"); }
                        @Override public int version() { return 1; }
                        @Override public SchemaType schemaType() { return SchemaType.SimpleType.STRING; }
                        @Override public IRValue encode(String value) { return new IRValue.StringValue(value); }
                        @Override public String decode(IRValue value) {
                            DECODE_CALLS.incrementAndGet();
                            String text = ((IRValue.StringValue) value).value();
                            if (armed && text.equals("bad")) {
                                throw new IllegalStateException("armed decode");
                            }
                            return text;
                        }
                    }

                    public static class NodeV1 {
                        private String label;
                        private NodeV1 next;
                        private long value;
                        public NodeV1() {}
                        public String getLabel() { return label; }
                        public void setLabel(String label) { this.label = label; }
                        public NodeV1 getNext() { return next; }
                        public void setNext(NodeV1 next) { this.next = next; }
                        public long getValue() { return value; }
                        public void setValue(long value) { this.value = value; }
                    }

                    public record NodeV2(String label, NodeV2 next, int value) {
                        public static final AtomicInteger CONSTRUCTIONS = new AtomicInteger();
                        public NodeV2 {
                            CONSTRUCTIONS.incrementAndGet();
                        }
                    }

                    public static final class CycleUpcaster implements Upcaster {
                        @Override public UpcasterId id() { return UpcasterId.of("sortpage-cycle-1-2"); }
                        @Override public ClassId classId() { return ClassId.of(910); }
                        @Override public int fromVersion() { return 1; }
                        @Override public int toVersion() { return 2; }
                        @Override public IRObject upgrade(IRObject source) {
                            Map<FieldId, IRValue> fields = new java.util.LinkedHashMap<>();
                            fields.put(FieldId.of(1), source.fields().get(FieldId.of(1)));
                            fields.put(FieldId.of(2), source.fields().get(FieldId.of(2)));
                            long value = ((IRValue.IntegralValue) source.fields().get(FieldId.of(3))).value();
                            fields.put(FieldId.of(3), new IRValue.IntegralValue(
                                    IRValue.IntegralWidth.INT, (int) value));
                            return new IRObject(source.classId(), 2, fields);
                        }
                    }

                    public static final class MigratedV1 {
                        private String label;
                        private long rank;
                        public MigratedV1() {
                        }
                        public String getLabel() { return label; }
                        public void setLabel(String label) { this.label = label; }
                        public long getRank() { return rank; }
                        public void setRank(long rank) { this.rank = rank; }
                    }

                    public record MigratedV2(String label, int rank) {
                        public static final AtomicInteger CONSTRUCTIONS = new AtomicInteger();
                        public MigratedV2 {
                            CONSTRUCTIONS.incrementAndGet();
                        }
                    }

                    public static final class RewriteUpcaster implements Upcaster {
                        @Override public UpcasterId id() { return UpcasterId.of("sortpage-rewrite-1-2"); }
                        @Override public ClassId classId() { return ClassId.of(920); }
                        @Override public int fromVersion() { return 1; }
                        @Override public int toVersion() { return 2; }
                        @Override public IRObject upgrade(IRObject source) {
                            String label = ((IRValue.StringValue) source.fields().get(FieldId.of(1))).value();
                            long rank = ((IRValue.IntegralValue) source.fields().get(FieldId.of(2))).value();
                            Map<FieldId, IRValue> fields = new java.util.LinkedHashMap<>();
                            fields.put(FieldId.of(1), new IRValue.StringValue("M:" + label));
                            fields.put(FieldId.of(2), new IRValue.IntegralValue(
                                    IRValue.IntegralWidth.INT, (int) (100 - rank)));
                            return new IRObject(source.classId(), 2, fields);
                        }
                    }

                    // ---------- scenarios ----------

                    private static void order() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(rowDefinition());
                                tx.persist(new Row("r1", null, "m"));
                                tx.persist(new Row("r2", null, "a"));
                                tx.persist(new Row("r3", 10, null));
                                tx.persist(new Row("r4", 10, "z"));
                                tx.persist(new Row("r5", 10, "a"));
                                tx.persist(new Row("r6", 20, "a"));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Row, Integer> age = FieldRef.field(Row::age);
                                FieldRef<Row, String> name = FieldRef.field(Row::name);
                                print("order.ascAgeName", ids(read.query(Row.class)
                                        .orderBy(age.asc(), name.asc()).list()));
                                print("order.descAgeName", ids(read.query(Row.class)
                                        .orderBy(age.desc(), name.desc()).list()));
                                print("order.mixedDirections", ids(read.query(Row.class)
                                        .orderBy(age.asc()).orderBy(name.desc()).list()));
                                print("order.ascAgeOnly", ids(read.query(Row.class)
                                        .orderBy(age.asc()).list()));
                                print("order.descNameOnly", ids(read.query(Row.class)
                                        .orderBy(name.desc()).list()));
                                print("order.noSort", ids(read.query(Row.class).list()));
                                print("order.appendedKeys", ids(read.query(Row.class)
                                        .orderBy(age.asc()).orderBy(name.asc()).list()));
                                print("order.residualNullPage", ids(read.query(Row.class)
                                        .where(age.ge(10)).orderBy(name.asc()).limit(2).list()));
                                print("order.tieSplitPage1", ids(read.query(Row.class)
                                        .orderBy(age.asc()).offset(1).limit(2).list()));
                                print("order.tieSplitPage2", ids(read.query(Row.class)
                                        .orderBy(age.asc()).offset(3).limit(2).list()));
                            }
                        }
                    }

                    private static void orderTypes() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(typedSortDefinition());
                                tx.persist(new TypedSort("a", new BigDecimal("1.00"),
                                        UUID.fromString("00000000-0000-0000-0000-000000000001"),
                                        new byte[] {1, 0}, -0.0f, Color.ZEBRA,
                                        Character.toString(0xE000),
                                        OffsetDateTime.parse("2024-01-01T02:00:00+02:00"),
                                        Boolean.TRUE, Character.valueOf('a')));
                                tx.persist(new TypedSort("b", new BigDecimal("1.0"),
                                        UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff"),
                                        new byte[] {1}, 0.0f, Color.APPLE,
                                        new String(Character.toChars(0x10000)),
                                        OffsetDateTime.parse("2024-01-01T01:00:00Z"),
                                        Boolean.FALSE, Character.valueOf((char) 0xFF)));
                                tx.persist(new TypedSort("c", new BigDecimal("2.0"),
                                        UUID.fromString("80000000-0000-0000-0000-000000000000"),
                                        new byte[] {(byte) 0x80}, Float.NaN, Color.MANGO,
                                        "a", OffsetDateTime.parse("2024-01-01T00:30:00-01:00"),
                                        Boolean.TRUE, Character.valueOf('Z')));
                                tx.persist(new TypedSort("d", new BigDecimal("10.0"),
                                        UUID.fromString("7fffffff-ffff-ffff-ffff-ffffffffffff"),
                                        new byte[] {0x7f}, Float.NEGATIVE_INFINITY, Color.APPLE,
                                        Character.toString(0xD7FF),
                                        OffsetDateTime.parse("2023-12-31T23:00:00Z"),
                                        Boolean.FALSE, Character.valueOf((char) 0x100)));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("otypes.amountAsc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::amount).asc()).list()));
                                print("otypes.amountAscIdDesc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::amount).asc(),
                                                FieldRef.field(TypedSort::id).desc()).list()));
                                print("otypes.tokenAsc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::token).asc()).list()));
                                print("otypes.tokenDesc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::token).desc()).list()));
                                print("otypes.blobAsc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::blob).asc()).list()));
                                print("otypes.ratioAsc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::ratio).asc()).list()));
                                print("otypes.ratioDesc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::ratio).desc()).list()));
                                print("otypes.colorAsc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::color).asc()).list()));
                                print("otypes.textAsc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::text).asc()).list()));
                                print("otypes.atAsc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::at).asc()).list()));
                                print("otypes.flagAsc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::flag).asc()).list()));
                                print("otypes.chAsc", ids(read.query(TypedSort.class)
                                        .orderBy(FieldRef.field(TypedSort::ch).asc()).list()));
                            }
                        }
                    }

                    private static void page() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pageRowDefinition());
                                for (int index = 1; index <= 6; index++) {
                                    tx.persist(new PageRow("p" + index, index * 10));
                                }
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<PageRow, Integer> score = FieldRef.field(PageRow::score);
                                FieldRef<PageRow, String> id = FieldRef.field(PageRow::id);
                                print("page.repeatedWhere", ids(read.query(PageRow.class)
                                        .where(score.ge(20)).where(score.le(50)).where(id.ne("p3"))
                                        .orderBy(score.asc()).list()));
                                print("page.residualBeforeLimit", ids(read.query(PageRow.class)
                                        .where(score.ge(30)).orderBy(score.asc()).limit(2).list()));
                                print("page.residualBeforeOffsetLimitDesc", ids(read.query(PageRow.class)
                                        .where(score.ge(30)).orderBy(score.desc()).offset(1).limit(2).list()));
                                print("page.walk0", ids(read.query(PageRow.class).offset(0).limit(2).list()));
                                print("page.walk2", ids(read.query(PageRow.class).offset(2).limit(2).list()));
                                print("page.walk4", ids(read.query(PageRow.class).offset(4).limit(2).list()));
                                print("page.offsetAtEnd", read.query(PageRow.class).offset(6).limit(2).list().size());
                                print("page.offsetBeyond", read.query(PageRow.class).offset(99).list().size());
                                print("page.limitBeyondEnd", ids(read.query(PageRow.class)
                                        .offset(4).limit(99).list()));
                                List<PageRow> zero = read.query(PageRow.class)
                                        .where(score.ge(30)).offset(2).limit(0).list();
                                print("page.limitZero", zero.size() + ":" + isUnmodifiable(zero));
                                Query<PageRow> base = read.query(PageRow.class).orderBy(score.asc());
                                print("page.baseLimited", ids(base.limit(2).list()));
                                print("page.baseUnlimited", ids(base.list()));
                                print("page.emptyOrderBy", ids(read.query(PageRow.class)
                                        .orderBy().limit(2).list()));
                                print("page.negativeOffset", codeOf(() -> read.query(PageRow.class).offset(-1)));
                                print("page.negativeLimit", codeOf(() -> read.query(PageRow.class).limit(-1)));
                                print("page.negativeLimitMin",
                                        codeOf(() -> read.query(PageRow.class).limit(Long.MIN_VALUE)));
                            }
                        }
                    }

                    private static void pageHydration() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(fragileDefinition(), adaptedRowDefinition());
                                Fragile.armed = false;
                                tx.persist(new Fragile("b-boom"));
                                tx.persist(new Fragile("a-ok"));
                                tx.persist(new Fragile("c-ok"));
                                ArmedAdapter.armed = false;
                                tx.persist(new AdaptedRow("a-good", "good"));
                                tx.persist(new AdaptedRow("b-bad", "bad"));
                                tx.persist(new AdaptedRow("c-good", "good2"));
                                tx.commit();
                            }
                            Fragile.armed = true;
                            FieldRef<Fragile, String> fragileName = FieldRef.field(Fragile::name);
                            resetFragile();
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                List<Fragile> first = read.query(Fragile.class)
                                        .orderBy(fragileName.asc()).limit(1).list();
                                print("hyd.limit1", first.get(0).name() + ":" + first.size()
                                        + ":" + Fragile.CONSTRUCTIONS.get() + ":" + Fragile.BOOM_ATTEMPTS.get());
                            }
                            resetFragile();
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                List<Fragile> third = read.query(Fragile.class)
                                        .orderBy(fragileName.asc()).offset(2).limit(1).list();
                                print("hyd.offsetPage", third.get(0).name() + ":" + third.size()
                                        + ":" + Fragile.CONSTRUCTIONS.get() + ":" + Fragile.BOOM_ATTEMPTS.get());
                            }
                            resetFragile();
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                List<Fragile> zero = read.query(Fragile.class)
                                        .orderBy(fragileName.asc()).offset(1).limit(0).list();
                                print("hyd.limitZero", zero.size() + ":" + isUnmodifiable(zero)
                                        + ":" + Fragile.CONSTRUCTIONS.get() + ":" + Fragile.BOOM_ATTEMPTS.get());
                            }
                            resetFragile();
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                String code = codeOf(() -> read.query(Fragile.class)
                                        .orderBy(fragileName.asc()).list());
                                print("hyd.fullCode", code);
                                print("hyd.fullCounts", Fragile.CONSTRUCTIONS.get()
                                        + ":" + Fragile.BOOM_ATTEMPTS.get());
                                print("hyd.unaffectedAfterFailure", ids(read.query(Fragile.class)
                                        .where(fragileName.eq("a-ok")).list()));
                            }
                            Fragile.armed = false;

                            ArmedAdapter.armed = true;
                            try {
                                FieldRef<AdaptedRow, String> adaptedId = FieldRef.field(AdaptedRow::id);
                                ArmedAdapter.DECODE_CALLS.set(0);
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    List<AdaptedRow> first = read.query(AdaptedRow.class)
                                            .orderBy(adaptedId.asc()).limit(1).list();
                                    print("adapt.limit1", first.get(0).id() + ":" + first.get(0).secret()
                                            + ":" + ArmedAdapter.DECODE_CALLS.get());
                                }
                                ArmedAdapter.DECODE_CALLS.set(0);
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("adapt.offsetPageCode", codeOf(() -> read.query(AdaptedRow.class)
                                            .orderBy(adaptedId.asc()).offset(1).limit(1).list()));
                                }
                                ArmedAdapter.DECODE_CALLS.set(0);
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    List<AdaptedRow> zero = read.query(AdaptedRow.class)
                                            .orderBy(adaptedId.asc()).limit(0).list();
                                    print("adapt.limitZero", zero.size() + ":" + isUnmodifiable(zero)
                                            + ":" + ArmedAdapter.DECODE_CALLS.get());
                                }
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("adapt.fullCode", codeOf(() -> read.query(AdaptedRow.class)
                                            .orderBy(adaptedId.asc()).list()));
                                }
                            } finally {
                                ArmedAdapter.armed = false;
                            }
                        }
                    }

                    private static void cycle() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(nodeV1Definition());
                                NodeV1 good = new NodeV1();
                                good.setLabel("b-good");
                                good.setValue(7L);
                                tx.persist(good);
                                NodeV1 cyclic = new NodeV1();
                                cyclic.setLabel("a-cyc");
                                cyclic.setValue(9L);
                                cyclic.setNext(cyclic);
                                tx.persist(cyclic);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(nodeV2Definition());
                                tx.commit();
                            }
                            FieldRef<NodeV2, String> label = FieldRef.field(NodeV2::label);
                            NodeV2.CONSTRUCTIONS.set(0);
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                List<NodeV2> zero = read.query(NodeV2.class)
                                        .orderBy(label.asc()).limit(0).list();
                                print("cycle.limitZero", zero.size() + ":" + isUnmodifiable(zero)
                                        + ":" + NodeV2.CONSTRUCTIONS.get());
                            }
                            NodeV2.CONSTRUCTIONS.set(0);
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                List<NodeV2> goodOnly = read.query(NodeV2.class)
                                        .orderBy(label.asc()).offset(1).limit(1).list();
                                NodeV2 good = goodOnly.get(0);
                                print("cycle.offsetPage", good.label() + ":" + good.value()
                                        + ":" + good.next() + ":" + NodeV2.CONSTRUCTIONS.get());
                            }
                            NodeV2.CONSTRUCTIONS.set(0);
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("cycle.onPageCode", codeOf(() -> read.query(NodeV2.class)
                                        .orderBy(label.asc()).limit(1).list()));
                                print("cycle.onPageConstructions", NodeV2.CONSTRUCTIONS.get());
                                print("cycle.unaffectedAfterFailure", ids(read.query(NodeV2.class)
                                        .where(label.eq("b-good")).list()));
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("cycle.fullCode", codeOf(() -> read.query(NodeV2.class)
                                        .orderBy(label.asc()).list()));
                            }
                        }
                    }

                    private static void migrated() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(migratedV1Definition());
                                MigratedV1 alpha = new MigratedV1();
                                alpha.setLabel("alpha");
                                alpha.setRank(1L);
                                tx.persist(alpha);
                                MigratedV1 beta = new MigratedV1();
                                beta.setLabel("beta");
                                beta.setRank(2L);
                                tx.persist(beta);
                                MigratedV1 gamma = new MigratedV1();
                                gamma.setLabel("gamma");
                                gamma.setRank(3L);
                                tx.persist(gamma);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(migratedV2Definition(true));
                                tx.commit();
                            }
                            FieldRef<MigratedV2, String> label = FieldRef.field(MigratedV2::label);
                            FieldRef<MigratedV2, Integer> rank = FieldRef.field(MigratedV2::rank);
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("migrated.whereRewritten", ids(read.query(MigratedV2.class)
                                        .where(label.eq("M:alpha")).list()));
                                print("migrated.whereStored", ids(read.query(MigratedV2.class)
                                        .where(label.eq("alpha")).list()));
                                print("migrated.sortRank", ids(read.query(MigratedV2.class)
                                        .orderBy(rank.asc()).list()));
                                MigratedV2.CONSTRUCTIONS.set(0);
                                List<MigratedV2> zero = read.query(MigratedV2.class)
                                        .where(label.eq("M:beta")).limit(0).list();
                                print("migrated.limitZero", zero.size() + ":" + MigratedV2.CONSTRUCTIONS.get());
                            }
                        }
                        try (Database database = Database.builder(directory)
                                .schema(migratedV2Definition(false)).open();
                             Session session = database.session();
                             ReadTransaction read = session.read()) {
                            FieldRef<MigratedV2, String> label = FieldRef.field(MigratedV2::label);
                            print("migrated.missingWhereCode", codeOf(() -> read.query(MigratedV2.class)
                                    .where(label.eq("M:alpha")).list()));
                            print("migrated.missingSortCode", codeOf(() -> read.query(MigratedV2.class)
                                    .orderBy(label.asc()).list()));
                            print("migrated.missingUnaffected", read.schemas().currentVersion(ClassId.of(920)));
                        }
                    }

                    private static void validity() {
                        List<PageRow> page;
                        Query<PageRow> afterClose;
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pageRowDefinition());
                                tx.persist(new PageRow("d1", 1));
                                tx.persist(new PageRow("d2", 2));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                page = read.query(PageRow.class)
                                        .orderBy(FieldRef.field(PageRow::score).desc()).list();
                                Query<PageRow> bound = read.query(PageRow.class);
                                afterClose = bound;
                                print("valid.onPage", ids(page));
                                String[] foreign = new String[5];
                                Thread thread = new Thread(() -> {
                                    foreign[0] = codeOf(() -> bound.list());
                                    foreign[1] = codeOf(() -> bound
                                            .where(FieldRef.field(PageRow::id).eq("d1")));
                                    foreign[2] = codeOf(() -> bound
                                            .orderBy(FieldRef.field(PageRow::score).asc()));
                                    foreign[3] = codeOf(() -> bound.offset(1));
                                    foreign[4] = codeOf(() -> bound.limit(1));
                                });
                                thread.start();
                                try {
                                    thread.join();
                                } catch (InterruptedException failure) {
                                    Thread.currentThread().interrupt();
                                    throw new IllegalStateException("Interrupted joining the foreign thread", failure);
                                }
                                print("valid.foreignList", foreign[0]);
                                print("valid.foreignWhere", foreign[1]);
                                print("valid.foreignOrderBy", foreign[2]);
                                print("valid.foreignOffset", foreign[3]);
                                print("valid.foreignLimit", foreign[4]);
                            }
                            print("valid.afterClose", ids(page) + ":" + page.size()
                                    + ":" + isUnmodifiable(page));
                            print("valid.listAfterClose", codeOf(() -> afterClose.list()));
                            print("valid.whereAfterClose", codeOf(() -> afterClose
                                    .where(FieldRef.field(PageRow::id).eq("d1"))));
                            print("valid.orderByAfterClose", codeOf(() -> afterClose
                                    .orderBy(FieldRef.field(PageRow::score).asc())));
                            print("valid.offsetAfterClose", codeOf(() -> afterClose.offset(1)));
                            print("valid.limitAfterClose", codeOf(() -> afterClose.limit(1)));
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.persist(new PageRow("d3", 3));
                                tx.commit();
                            }
                            print("valid.afterLaterCommit", ids(page) + ":" + page.size()
                                    + ":" + isUnmodifiable(page));
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("valid.freshAfterCommit", ids(read.query(PageRow.class)
                                        .orderBy(FieldRef.field(PageRow::score).desc()).list()));
                            }
                        }
                    }

                    // ---------- definitions & helpers ----------

                    private static SchemaDefinition rowDefinition() {
                        return SchemaDefinition.builder(Row.class)
                                .field(Row::id).field(Row::age).field(Row::name).build();
                    }

                    private static SchemaDefinition pageRowDefinition() {
                        return SchemaDefinition.builder(PageRow.class)
                                .field(PageRow::id).field(PageRow::score).build();
                    }

                    private static SchemaDefinition typedSortDefinition() {
                        return SchemaDefinition.builder(TypedSort.class)
                                .field(TypedSort::id).field(TypedSort::amount).field(TypedSort::token)
                                .field(TypedSort::blob).field(TypedSort::ratio).field(TypedSort::color)
                                .field(TypedSort::text).field(TypedSort::at).field(TypedSort::flag)
                                .field(TypedSort::ch).build();
                    }

                    private static SchemaDefinition fragileDefinition() {
                        return SchemaDefinition.builder(Fragile.class).field(Fragile::name).build();
                    }

                    private static SchemaDefinition adaptedRowDefinition() {
                        return SchemaDefinition.builder(AdaptedRow.class)
                                .field(AdaptedRow::id).field(AdaptedRow::secret)
                                .adapter(AdaptedRow::secret, new ArmedAdapter()).build();
                    }

                    private static SchemaDefinition nodeV1Definition() {
                        return SchemaDefinition.builder(NodeV1.class)
                                .classId(ClassId.of(910))
                                .field(field(NodeV1.class, "label"), NodeV1::getLabel)
                                .field(field(NodeV1.class, "next"), NodeV1::getNext)
                                .field(field(NodeV1.class, "value"), NodeV1::getValue)
                                .build();
                    }

                    private static SchemaDefinition nodeV2Definition() {
                        return SchemaDefinition.builder(NodeV2.class)
                                .classId(ClassId.of(910))
                                .field(NodeV2::label).field(NodeV2::next).field(NodeV2::value)
                                .migration(MigrationPath.builder(ClassId.of(910), 1, 2)
                                        .step(new CycleUpcaster()).build())
                                .build();
                    }

                    private static SchemaDefinition migratedV1Definition() {
                        return SchemaDefinition.builder(MigratedV1.class)
                                .classId(ClassId.of(920))
                                .field(field(MigratedV1.class, "label"), MigratedV1::getLabel)
                                .field(field(MigratedV1.class, "rank"), MigratedV1::getRank)
                                .build();
                    }

                    private static SchemaDefinition migratedV2Definition(boolean withPath) {
                        SchemaDefinition.Builder<MigratedV2> builder = SchemaDefinition.builder(MigratedV2.class)
                                .classId(ClassId.of(920))
                                .field(MigratedV2::label).field(MigratedV2::rank);
                        if (withPath) {
                            builder = builder.migration(MigrationPath.builder(ClassId.of(920), 1, 2)
                                    .step(new RewriteUpcaster()).build());
                        }
                        return builder.build();
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException failure) {
                            throw new IllegalStateException("Missing fixture field " + name, failure);
                        }
                    }

                    private static void resetFragile() {
                        Fragile.CONSTRUCTIONS.set(0);
                        Fragile.BOOM_ATTEMPTS.set(0);
                    }

                    private static String ids(List<?> rows) {
                        StringBuilder joined = new StringBuilder();
                        for (Object row : rows) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            if (row instanceof Row typed) {
                                joined.append(typed.id());
                            } else if (row instanceof PageRow typed) {
                                joined.append(typed.id());
                            } else if (row instanceof TypedSort typed) {
                                joined.append(typed.id());
                            } else if (row instanceof Fragile typed) {
                                joined.append(typed.name());
                            } else if (row instanceof AdaptedRow typed) {
                                joined.append(typed.id());
                            } else if (row instanceof NodeV2 typed) {
                                joined.append(typed.label());
                            } else if (row instanceof MigratedV2 typed) {
                                joined.append(typed.label()).append('/').append(typed.rank());
                            } else {
                                joined.append(row);
                            }
                        }
                        return joined.toString();
                    }

                    private static boolean isUnmodifiable(List<?> list) {
                        try {
                            list.add(null);
                            return false;
                        } catch (UnsupportedOperationException failure) {
                            return true;
                        }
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
        sources.put("org/ozimdb/test/sortpage/SortPageMain.java", mainClass());
        return sources;
    }
}
