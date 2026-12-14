package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the composite-index fixture of ticket 21.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It prints the
 * contract-level observations (result ids in OID order, error codes, catalog
 * identities, and recorded internal plans) its acceptance suite pins.</p>
 */
final class CompositeIndexFixtureSources {

    private CompositeIndexFixtureSources() {
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.comp;

                import java.nio.file.Path;
                import java.util.Arrays;
                import java.util.List;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.index.IndexDefinition;
                import org.ozim.db.api.query.FieldAccessor;
                import org.ozim.db.api.query.FieldRef;
                import org.ozim.db.api.query.Predicate;
                import org.ozim.db.api.query.Query;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.test.support.storage.EngineQueryPlanRecorder;
                import org.ozim.db.test.support.storage.QueryPlanRecorder;

                public final class CompMain {

                    private static Path directory;

                    private CompMain() {
                    }

                    public record Item(String id, String group, Integer score, String label,
                            Integer rank, List<String> tags) {}

                    public record Wide(int f1, int f2, int f3, int f4, int f5, int f6, int f7, int f8,
                            int f9, int f10, int f11, int f12, int f13, int f14, int f15, int f16,
                            int f17, int f18, int f19, int f20, int f21, int f22, int f23, int f24,
                            int f25, int f26, int f27, int f28, int f29, int f30, int f31, int f32) {}

                    public static void main(String[] args) {
                        directory = Path.of(args[0]);
                        String scenario = "composite";
                        for (int index = 1; index < args.length; index++) {
                            if (args[index].startsWith("scenario=")) {
                                scenario = args[index].substring("scenario=".length());
                            }
                        }
                        try {
                            switch (scenario) {
                                case "composite" -> composite();
                                case "arity" -> arity();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    private static void composite() {
                        try (QueryPlanRecorder plans = EngineQueryPlanRecorder.install();
                                Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(itemDefinition());
                                seed(tx);
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Item, String> group = FieldRef.field(Item::group);
                                FieldRef<Item, Integer> score = FieldRef.field(Item::score);
                                print("base.prefix", whereIds(read, group.eq("a").and(score.eq(20))));
                                print("base.prefixPlan", planOf(plans));
                                print("base.nonLeading", whereIds(read, score.eq(20)));
                                print("base.nonLeadingPlan", planOf(plans));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                FieldRef<Item, String> group = FieldRef.field(Item::group);
                                FieldRef<Item, Integer> score = FieldRef.field(Item::score);
                                Query<Item> beforeDefine = tx.query(Item.class)
                                        .where(group.eq("a").and(score.eq(20)));
                                print("defs.compId", tx.indexes().define(IndexDefinition.builder(Item.class)
                                        .composite(Item::group, Item::score, Item::label).build()).value());
                                print("defs.oneField", codeOf(() -> IndexDefinition.builder(Item.class)
                                        .composite(Item::group).build()));
                                print("defs.dupField", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(Item.class)
                                                .composite(Item::group, Item::group).build())));
                                print("defs.ineligible", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(Item.class)
                                                .composite(Item::group, Item::tags).build())));
                                tx.persist(new Item("r10", "a", 20, "x", 10, List.of("x")));
                                print("staged.before", idsOf(beforeDefine.list()));
                                print("staged.beforePlan", planOf(plans));
                                print("staged.after", whereIds(tx, group.eq("a").and(score.eq(20))
                                        .and(FieldRef.field(Item::label).eq("x"))));
                                print("staged.afterPlan", planOf(plans));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Item, String> group = FieldRef.field(Item::group);
                                FieldRef<Item, Integer> score = FieldRef.field(Item::score);
                                FieldRef<Item, String> label = FieldRef.field(Item::label);
                                print("q.prefix2", whereIds(read, group.eq("a").and(score.eq(20))));
                                print("q.prefix2Plan", planOf(plans));
                                print("q.prefix3", whereIds(read, group.eq("a").and(score.eq(20)).and(label.eq("x"))));
                                print("q.prefix3Plan", planOf(plans));
                                print("q.prefixRange", whereIds(read, group.eq("a").and(score.ge(20))));
                                print("q.prefixRangePlan", planOf(plans));
                                print("q.rangeMerge", whereIds(read, group.eq("a").and(score.ge(10)).and(score.lt(20))));
                                print("q.rangeMergePlan", planOf(plans));
                                print("q.gap", whereIds(read, group.eq("a").and(label.eq("x"))));
                                print("q.gapPlan", planOf(plans));
                                print("q.nonLeadingEq", whereIds(read, score.eq(20)));
                                print("q.nonLeadingEqPlan", planOf(plans));
                                print("q.nonLeadingRange", whereIds(read, score.ge(20)));
                                print("q.nonLeadingRangePlan", planOf(plans));
                                print("q.afterRange", whereIds(read, group.eq("a").and(score.ge(20)).and(label.eq("x"))));
                                print("q.afterRangePlan", planOf(plans));
                                print("q.residualRank", whereIds(read, group.eq("a").and(score.eq(20))
                                        .and(label.eq("x")).and(FieldRef.field(Item::rank).eq(3))));
                                print("q.residualRankPlan", planOf(plans));
                                print("q.nullEq", whereIds(read, group.isNull().and(score.eq(20))));
                                print("q.nullEqPlan", planOf(plans));
                                print("q.eqNull", whereIds(read, group.eq("a").and(score.isNull())));
                                print("q.eqNullPlan", planOf(plans));
                                print("q.eqEqNull", whereIds(read, group.eq("a").and(score.eq(10)).and(label.isNull())));
                                print("q.eqEqNullPlan", planOf(plans));
                                print("q.nullAlone", whereIds(read, group.isNull()));
                                print("q.nullAlonePlan", planOf(plans));
                                print("q.presentEq", whereIds(read, group.isNotNull().and(score.eq(20))));
                                print("q.presentEqPlan", planOf(plans));
                                print("q.ne", whereIds(read, group.ne("a")));
                                print("q.nePlan", planOf(plans));
                                print("q.prefixNe", whereIds(read, group.eq("a").and(score.ne(20))));
                                print("q.prefixNePlan", planOf(plans));
                                print("q.sortPage", idsOf(read.query(Item.class)
                                        .where(group.eq("a").and(label.eq("x")))
                                        .orderBy(score.desc()).offset(1).limit(2).list()));
                                print("q.sortPagePlan", planOf(plans));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("defs.twoFieldId", tx.indexes().define(IndexDefinition.builder(Item.class)
                                        .composite(Item::group, Item::score).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Item, String> group = FieldRef.field(Item::group);
                                FieldRef<Item, Integer> score = FieldRef.field(Item::score);
                                print("q.multiComposite", whereIds(read, group.eq("a").and(score.eq(20))));
                                print("q.multiCompositePlan", planOf(plans));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("defs.dupId", tx.indexes().define(IndexDefinition.builder(Item.class)
                                        .composite(Item::group, Item::score, Item::label).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("q.dupComposite", whereIds(read, FieldRef.field(Item::group).eq("a")
                                        .and(FieldRef.field(Item::score).eq(20))
                                        .and(FieldRef.field(Item::label).eq("x"))));
                                print("q.dupCompositePlan", planOf(plans));
                                print("catalog.ids", catalogIds(read));
                            }
                        }
                    }

                    private static void arity() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(SchemaDefinition.builder(Wide.class)
                                        .field(Wide::f1).field(Wide::f2).field(Wide::f3).field(Wide::f4)
                                        .field(Wide::f5).field(Wide::f6).field(Wide::f7).field(Wide::f8)
                                        .field(Wide::f9).field(Wide::f10).field(Wide::f11).field(Wide::f12)
                                        .field(Wide::f13).field(Wide::f14).field(Wide::f15).field(Wide::f16)
                                        .field(Wide::f17).field(Wide::f18).field(Wide::f19).field(Wide::f20)
                                        .field(Wide::f21).field(Wide::f22).field(Wide::f23).field(Wide::f24)
                                        .field(Wide::f25).field(Wide::f26).field(Wide::f27).field(Wide::f28)
                                        .field(Wide::f29).field(Wide::f30).field(Wide::f31).field(Wide::f32)
                                        .build());
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("arity.one", codeOf(() -> IndexDefinition.builder(Wide.class)
                                        .composite(Wide::f1).build()));
                                print("arity.thirtyThree", codeOf(() -> IndexDefinition.builder(Wide.class)
                                        .composite(repeated(Wide::f1, 33)).build()));
                                print("arity.thirtyTwoId", tx.indexes().define(IndexDefinition.builder(Wide.class)
                                        .composite(Wide::f1, Wide::f2, Wide::f3, Wide::f4, Wide::f5, Wide::f6,
                                                Wide::f7, Wide::f8, Wide::f9, Wide::f10, Wide::f11, Wide::f12,
                                                Wide::f13, Wide::f14, Wide::f15, Wide::f16, Wide::f17, Wide::f18,
                                                Wide::f19, Wide::f20, Wide::f21, Wide::f22, Wide::f23, Wide::f24,
                                                Wide::f25, Wide::f26, Wide::f27, Wide::f28, Wide::f29, Wide::f30,
                                                Wide::f31, Wide::f32).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("arity.catalogSize", read.indexes().all().size());
                                print("arity.catalogFields", read.indexes().all().get(0).fieldIds().size());
                            }
                        }
                    }

                    private static FieldAccessor<Wide, ?>[] repeated(FieldAccessor<Wide, ?> first, int count) {
                        FieldAccessor<Wide, ?>[] many = new FieldAccessor[count];
                        Arrays.fill(many, first);
                        return many;
                    }

                    private static SchemaDefinition itemDefinition() {
                        return SchemaDefinition.builder(Item.class)
                                .field(Item::id).field(Item::group).field(Item::score)
                                .field(Item::label).field(Item::rank).field(Item::tags).build();
                    }

                    private static void seed(WriteTransaction tx) {
                        tx.persist(new Item("r1", "a", 10, "x", 1, List.of("x")));
                        tx.persist(new Item("r2", "a", 20, "y", 2, List.of("x")));
                        tx.persist(new Item("r3", "a", 20, "x", 3, List.of("x")));
                        tx.persist(new Item("r4", "b", 20, "x", 4, List.of("x")));
                        tx.persist(new Item("r5", null, 20, "x", 5, List.of("x")));
                        tx.persist(new Item("r6", "a", null, "x", 6, List.of("x")));
                        tx.persist(new Item("r7", "a", 10, null, 7, List.of("x")));
                        tx.persist(new Item("r8", "b", null, null, 8, List.of("x")));
                        tx.persist(new Item("r9", null, null, "z", 9, List.of("x")));
                    }

                    private static String whereIds(ReadTransaction read, Predicate<? super Item> predicate) {
                        return idsOf(read.query(Item.class).where(predicate).list());
                    }

                    private static String whereIds(WriteTransaction tx, Predicate<? super Item> predicate) {
                        return idsOf(tx.query(Item.class).where(predicate).list());
                    }

                    private static String idsOf(List<Item> rows) {
                        StringBuilder joined = new StringBuilder();
                        for (Item row : rows) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(row.id());
                        }
                        return joined.toString();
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
        sources.put("org/ozimdb/test/comp/CompMain.java", mainClass());
        return sources;
    }
}
