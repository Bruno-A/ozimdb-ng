package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the deterministic-planner fixture of ticket 21.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It prints the
 * contract-level observations (result ids, error codes, catalog identities, and
 * recorded internal plans) its acceptance suite pins. Every indexed result is
 * pinned against an independent literal row set, and a baseline scan subset
 * runs before any index exists.</p>
 */
final class QueryPlannerFixtureSources {

    private QueryPlannerFixtureSources() {
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.plan;

                import java.nio.file.Path;
                import java.util.List;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.index.IndexDefinition;
                import org.ozim.db.api.query.FieldRef;
                import org.ozim.db.api.query.Predicate;
                import org.ozim.db.api.query.Query;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.test.support.storage.EngineQueryPlanRecorder;
                import org.ozim.db.test.support.storage.QueryPlanRecorder;

                public final class PlanMain {

                    private static Path directory;
                    private static QueryPlanRecorder plans;

                    private PlanMain() {
                    }

                    public record Row(String id, Integer age, String city, String name, String bio) {}

                    public static void main(String[] args) {
                        directory = Path.of(args[0]);
                        try (QueryPlanRecorder recorder = EngineQueryPlanRecorder.install()) {
                            plans = recorder;
                            planner();
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    private static void planner() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(rowDefinition());
                                seed(tx);
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Row, Integer> age = FieldRef.field(Row::age);
                                FieldRef<Row, String> city = FieldRef.field(Row::city);
                                FieldRef<Row, String> name = FieldRef.field(Row::name);
                                FieldRef<Row, String> bio = FieldRef.field(Row::bio);
                                print("base.andSingles", whereIds(read, age.eq(30).and(name.eq("bob"))));
                                print("base.andSinglesPlan", planOf());
                                print("base.orComplete", whereIds(read, age.eq(20).or(city.eq("B"))));
                                print("base.orCompletePlan", planOf());
                                print("base.composite", whereIds(read, city.eq("A").and(age.ge(30))));
                                print("base.compositePlan", planOf());
                                print("base.ft", whereIds(read, Predicate.fullText(bio, "java")));
                                print("base.ftPlan", planOf());
                                print("base.notNull", whereIds(read, age.isNotNull()));
                                print("base.notNullPlan", planOf());
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                FieldRef<Row, Integer> age = FieldRef.field(Row::age);
                                FieldRef<Row, String> name = FieldRef.field(Row::name);
                                Query<Row> pinnedBefore = tx.query(Row.class)
                                        .where(age.eq(30).and(name.eq("bob")));
                                print("idx.ageId", tx.indexes().define(
                                        IndexDefinition.builder(Row.class).singleField(Row::age).build()).value());
                                print("idx.cityId", tx.indexes().define(
                                        IndexDefinition.builder(Row.class).singleField(Row::city).build()).value());
                                print("idx.nameId", tx.indexes().define(
                                        IndexDefinition.builder(Row.class).singleField(Row::name).build()).value());
                                print("idx.compositeId", tx.indexes().define(
                                        IndexDefinition.builder(Row.class).composite(Row::city, Row::age).build()).value());
                                print("idx.ftId", tx.indexes().define(
                                        IndexDefinition.builder(Row.class).fullText(Row::bio).build()).value());
                                print("staged.pinnedBefore", idsOf(pinnedBefore.list()));
                                print("staged.pinnedBeforePlan", planOf());
                                print("staged.afterDefine", whereIds(tx, age.eq(30).and(name.eq("bob"))));
                                print("staged.afterDefinePlan", planOf());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                queries(read);
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("idx.abortedId", tx.indexes().define(
                                        IndexDefinition.builder(Row.class).singleField(Row::bio).build()).value());
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("abort.catalogSize", read.indexes().all().size());
                                print("abort.bioEq", whereIds(read, FieldRef.field(Row::bio).eq("java tea")));
                                print("abort.bioEqPlan", planOf());
                            }
                        }
                    }

                    private static void queries(ReadTransaction read) {
                        FieldRef<Row, Integer> age = FieldRef.field(Row::age);
                        FieldRef<Row, String> city = FieldRef.field(Row::city);
                        FieldRef<Row, String> name = FieldRef.field(Row::name);
                        FieldRef<Row, String> bio = FieldRef.field(Row::bio);
                        print("and.singles", whereIds(read, age.eq(30).and(name.eq("bob"))));
                        print("and.singlesPlan", planOf());
                        print("and.composite", whereIds(read, city.eq("A").and(age.ge(30))));
                        print("and.compositePlan", planOf());
                        print("and.compositeEq", whereIds(read, city.eq("A").and(age.eq(20))));
                        print("and.compositeEqPlan", planOf());
                        print("and.ft", whereIds(read, age.eq(30).and(Predicate.fullText(bio, "java"))));
                        print("and.ftPlan", planOf());
                        print("and.residual", whereIds(read, age.eq(30).and(bio.eq("java tea"))));
                        print("and.residualPlan", planOf());
                        print("or.singles", whereIds(read, age.eq(20).or(city.eq("B"))));
                        print("or.singlesPlan", planOf());
                        print("or.ft", whereIds(read, age.eq(20).or(Predicate.fullText(bio, "java"))));
                        print("or.ftPlan", planOf());
                        print("or.compositeBranch", whereIds(read, city.eq("A").and(age.eq(20)).or(name.eq("dan"))));
                        print("or.compositeBranchPlan", planOf());
                        print("or.overlap", whereIds(read, age.eq(30).or(city.eq("A"))));
                        print("or.overlapPlan", planOf());
                        print("or.nested", whereIds(read, age.eq(20).or(age.eq(10)).or(city.eq("C"))));
                        print("or.nestedPlan", planOf());
                        print("or.incompleteUnindexed", whereIds(read, age.eq(20).or(bio.eq("tea"))));
                        print("or.incompleteUnindexedPlan", planOf());
                        print("or.incompleteNe", whereIds(read, age.eq(30).or(age.ne(30))));
                        print("or.incompleteNePlan", planOf());
                        print("or.incompleteInsideAnd", whereIds(read, age.eq(20).or(bio.eq("tea")).and(name.eq("ann"))));
                        print("or.incompleteInsideAndPlan", planOf());
                        print("or.completeInsideAnd", whereIds(read, age.eq(20).or(age.eq(10)).and(city.eq("A"))));
                        print("or.completeInsideAndPlan", planOf());
                        print("not.double", whereIds(read, Predicate.not(Predicate.not(age.eq(30)))));
                        print("not.doublePlan", planOf());
                        print("not.isNull", whereIds(read, Predicate.not(age.isNull())));
                        print("not.isNullPlan", planOf());
                        print("not.isNotNull", whereIds(read, Predicate.not(age.isNotNull())));
                        print("not.isNotNullPlan", planOf());
                        print("not.doubleAnd", whereIds(read, Predicate.not(Predicate.not(city.eq("A").and(age.eq(20))))));
                        print("not.doubleAndPlan", planOf());
                        print("not.generalEq", whereIds(read, Predicate.not(age.eq(30))));
                        print("not.generalEqPlan", planOf());
                        print("not.generalRange", whereIds(read, Predicate.not(age.gt(30))));
                        print("not.generalRangePlan", planOf());
                        print("not.generalOr", whereIds(read, Predicate.not(age.eq(20).or(age.eq(10)))));
                        print("not.generalOrPlan", planOf());
                        print("not.selfOr", whereIds(read, age.eq(20).or(Predicate.not(age.eq(20)))));
                        print("not.selfOrPlan", planOf());
                        print("ne.scan", whereIds(read, age.ne(30)));
                        print("ne.scanPlan", planOf());
                        contradiction(read, "c.rangeEmpty", age.gt(30).and(age.lt(20)));
                        contradiction(read, "c.eqOutside", age.eq(20).and(age.gt(30)));
                        contradiction(read, "c.twoEq", age.eq(20).and(age.eq(30)));
                        contradiction(read, "c.nullBoth", age.isNull().and(age.isNotNull()));
                        contradiction(read, "c.nullAndEq", age.isNull().and(age.eq(20)));
                        contradiction(read, "c.pAndNotP", age.eq(20).and(Predicate.not(age.eq(20))));
                        contradiction(read, "c.equalExclusive", age.ge(20).and(age.lt(20)));
                        contradiction(read, "c.eqAndNe", age.eq(20).and(age.ne(20)));
                        print("c.insideOr", whereIds(read, age.gt(30).and(age.lt(20)).or(city.eq("B"))));
                        print("c.insideOrPlan", planOf());
                        print("c.withFt", whereIds(read, Predicate.fullText(bio, "java").and(age.gt(30)).and(age.lt(20))));
                        print("c.withFtPlan", planOf());
                        print("sort.indexed", idsOf(read.query(Row.class).where(age.isNotNull())
                                .orderBy(age.desc(), name.asc()).offset(1).limit(3).list()));
                        print("sort.indexedPlan", planOf());
                        print("sort.compositeDesc", idsOf(read.query(Row.class)
                                .where(city.eq("A").and(age.ge(10))).orderBy(age.desc()).list()));
                        print("sort.compositeDescPlan", planOf());
                        print("sort.unionPage", idsOf(read.query(Row.class)
                                .where(age.eq(20).or(age.eq(30))).orderBy(age.asc()).offset(1).limit(2).list()));
                        print("sort.unionPagePlan", planOf());
                    }

                    private static void contradiction(ReadTransaction read, String key,
                            Predicate<? super Row> predicate) {
                        print(key, whereIds(read, predicate));
                        print(key + "Plan", planOf());
                    }

                    private static SchemaDefinition rowDefinition() {
                        return SchemaDefinition.builder(Row.class)
                                .field(Row::id).field(Row::age).field(Row::city)
                                .field(Row::name).field(Row::bio).build();
                    }

                    private static void seed(WriteTransaction tx) {
                        tx.persist(new Row("p1", 20, "A", "ann", "java tea"));
                        tx.persist(new Row("p2", 30, "B", "bob", "java coffee"));
                        tx.persist(new Row("p3", null, "A", "cat", "tea"));
                        tx.persist(new Row("p4", 40, null, "dan", "coffee"));
                        tx.persist(new Row("p5", 30, "A", "eve", null));
                        tx.persist(new Row("p6", null, null, "fin", "java"));
                        tx.persist(new Row("p7", 10, "C", "gus", "!!!"));
                    }

                    private static String whereIds(ReadTransaction read, Predicate<? super Row> predicate) {
                        return idsOf(read.query(Row.class).where(predicate).list());
                    }

                    private static String whereIds(WriteTransaction tx, Predicate<? super Row> predicate) {
                        return idsOf(tx.query(Row.class).where(predicate).list());
                    }

                    private static String idsOf(List<Row> rows) {
                        StringBuilder joined = new StringBuilder();
                        for (Row row : rows) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(row.id());
                        }
                        return joined.toString();
                    }

                    private static String planOf() {
                        QueryPlanRecorder.Plan plan = plans.lastPlan();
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

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        Map<String, String> sources = new java.util.HashMap<>();
        sources.put("org/ozimdb/test/plan/PlanMain.java", mainClass());
        return sources;
    }
}
