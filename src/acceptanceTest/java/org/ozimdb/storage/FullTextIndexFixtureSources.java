package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the full-text-index fixture of ticket 21.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It prints the
 * contract-level observations (result ids, error codes, catalog identities, and
 * recorded internal plans) its acceptance suite pins.</p>
 */
final class FullTextIndexFixtureSources {

    private FullTextIndexFixtureSources() {
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.ft;

                import java.nio.charset.StandardCharsets;
                import java.nio.file.Path;
                import java.util.ArrayList;
                import java.util.List;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.index.IndexDefinition;
                import org.ozim.db.api.index.Tokenizer;
                import org.ozim.db.api.index.TokenizerId;
                import org.ozim.db.api.query.FieldRef;
                import org.ozim.db.api.query.Predicate;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.SchemaType;
                import org.ozim.db.test.support.storage.EngineQueryPlanRecorder;
                import org.ozim.db.test.support.storage.QueryPlanRecorder;

                public final class FtMain {

                    private static Path directory;

                    private FtMain() {
                    }

                    public record Doc(String id, String body, String title) {}

                    public record AdaptedDoc(String id, String body, String secret) {}

                    public static final class CaseTokenizer implements Tokenizer {
                        @Override public TokenizerId id() { return TokenizerId.of("case-sensitive"); }
                        @Override public List<String> tokenize(String text) {
                            if (text == null) {
                                throw new IllegalArgumentException("Text cannot be null");
                            }
                            List<String> tokens = new ArrayList<>();
                            StringBuilder current = new StringBuilder();
                            text.codePoints().forEach(codePoint -> {
                                if (Character.isLetterOrDigit(codePoint)) {
                                    current.appendCodePoint(codePoint);
                                } else if (current.length() > 0) {
                                    tokens.add(current.toString());
                                    current.setLength(0);
                                }
                            });
                            if (current.length() > 0) {
                                tokens.add(current.toString());
                            }
                            return List.copyOf(tokens);
                        }
                    }

                    public static final class UnregisteredTokenizer implements Tokenizer {
                        @Override public TokenizerId id() { return TokenizerId.of("ft-unregistered"); }
                        @Override public List<String> tokenize(String text) { return List.of(text); }
                    }

                    public static final class StringAdapter implements TypeAdapter<String> {
                        @Override public AdapterId id() { return AdapterId.of("ft-string"); }
                        @Override public int version() { return 1; }
                        @Override public SchemaType schemaType() { return SchemaType.SimpleType.STRING; }
                        @Override public IRValue encode(String value) { return new IRValue.StringValue(value); }
                        @Override public String decode(IRValue value) { return ((IRValue.StringValue) value).value(); }
                    }

                    public static final class OpaqueStringAdapter implements TypeAdapter<String> {
                        @Override public AdapterId id() { return AdapterId.of("ft-opaque"); }
                        @Override public int version() { return 1; }
                        @Override public IRValue encode(String value) {
                            return new IRValue.OpaqueValue(AdapterId.of("ft-opaque"), 1,
                                    value.getBytes(StandardCharsets.UTF_8));
                        }
                        @Override public String decode(IRValue value) {
                            return new String(((IRValue.OpaqueValue) value).value(), StandardCharsets.UTF_8);
                        }
                    }

                    public static void main(String[] args) {
                        directory = Path.of(args[0]);
                        String scenario = "indexed";
                        for (int index = 1; index < args.length; index++) {
                            if (args[index].startsWith("scenario=")) {
                                scenario = args[index].substring("scenario=".length());
                            }
                        }
                        try {
                            switch (scenario) {
                                case "indexed" -> indexed();
                                case "mismatch" -> mismatch();
                                case "adapted" -> adapted();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    private static Database openRegistered() {
                        return Database.builder(directory).tokenizer(new CaseTokenizer()).open();
                    }

                    private static void indexed() {
                        try (QueryPlanRecorder plans = EngineQueryPlanRecorder.install()) {
                          try (Database database = openRegistered()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(docDefinition());
                                seed(tx);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("idx.builtinId", tx.indexes().define(IndexDefinition.builder(Doc.class)
                                        .fullText(Doc::body).build()).value());
                                print("idx.customId", tx.indexes().define(IndexDefinition.builder(Doc.class)
                                        .fullText(Doc::body, new CaseTokenizer()).build()).value());
                                print("idx.titleId", tx.indexes().define(IndexDefinition.builder(Doc.class)
                                        .fullText(Doc::title).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Doc, String> body = FieldRef.field(Doc::body);
                                FieldRef<Doc, String> title = FieldRef.field(Doc::title);
                                print("ft.builtinJava", whereIds(read, Predicate.fullText(body, "JAVA")));
                                print("ft.builtinJavaPlan", planOf(plans));
                                print("ft.builtinAnd", whereIds(read, Predicate.fullText(body, "java", "coffee")));
                                print("ft.builtinAndPlan", planOf(plans));
                                print("ft.builtinAny", whereIds(read, Predicate.fullTextAny(body, "coffee", "tea")));
                                print("ft.builtinAnyPlan", planOf(plans));
                                print("ft.builtinSplitTerm", whereIds(read, Predicate.fullText(body, "well-known")));
                                print("ft.builtinDedup", whereIds(read, Predicate.fullText(body, "Java", "JAVA", "java")));
                                print("ft.builtinDedupPlan", planOf(plans));
                                print("ft.builtinAccent", whereIds(read, Predicate.fullText(body, "\\u00e9clair")));
                                print("ft.builtinAccentPlan", planOf(plans));
                                print("ft.builtinMissing", whereIds(read, Predicate.fullText(body, "missing")));
                                print("ft.builtinMissingPlan", planOf(plans));
                                print("ft.titleJava", whereIds(read, Predicate.fullText(title, "java")));
                                print("ft.titleJavaPlan", planOf(plans));
                                print("ft.customCap", whereIds(read, Predicate.fullText(body, new CaseTokenizer(), "Java")));
                                print("ft.customCapPlan", planOf(plans));
                                print("ft.customUpper", whereIds(read, Predicate.fullText(body, new CaseTokenizer(), "JAVA")));
                                print("ft.customLower", whereIds(read, Predicate.fullText(body, new CaseTokenizer(), "java")));
                                print("ft.customLowerPlan", planOf(plans));
                                print("ft.zeroTerm", codeOf(() -> read.query(Doc.class)
                                        .where(Predicate.fullText(body, "!!!"))));
                                print("ft.unregistered", codeOf(() -> read.query(Doc.class)
                                        .where(Predicate.fullText(body, new UnregisteredTokenizer(), "java"))));
                                print("ft.andOrdinary", whereIds(read, Predicate.fullText(body, "java")
                                        .and(title.eq("beta"))));
                                print("ft.andOrdinaryPlan", planOf(plans));
                                print("ft.notJava", whereIds(read, Predicate.not(Predicate.fullText(body, "java"))));
                                print("ft.notJavaPlan", planOf(plans));
                                print("ft.catalog", catalogOf(read));
                            }
                          }
                          try (Database database = Database.builder(directory)
                                  .tokenizer(new CaseTokenizer()).schema(docDefinition()).open();
                                  Session session = database.session(); ReadTransaction read = session.read()) {
                              print("ft.reopenCatalog", catalogOf(read));
                              print("ft.reopenJava", whereIds(read, Predicate.fullText(FieldRef.field(Doc::body), "JAVA")));
                              print("ft.reopenJavaPlan", planOf(plans));
                          }
                        }
                    }

                    private static void mismatch() {
                        try (QueryPlanRecorder plans = EngineQueryPlanRecorder.install();
                                Database database = openRegistered()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(docDefinition());
                                seed(tx);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("mm.customId", tx.indexes().define(IndexDefinition.builder(Doc.class)
                                        .fullText(Doc::body, new CaseTokenizer()).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Doc, String> body = FieldRef.field(Doc::body);
                                FieldRef<Doc, String> title = FieldRef.field(Doc::title);
                                print("mm.builtinScan", whereIds(read, Predicate.fullText(body, "JAVA")));
                                print("mm.builtinScanPlan", planOf(plans));
                                print("mm.customProbe", whereIds(read, Predicate.fullText(body, new CaseTokenizer(), "Java")));
                                print("mm.customProbePlan", planOf(plans));
                                print("mm.titleScan", whereIds(read, Predicate.fullText(title, "java")));
                                print("mm.titleScanPlan", planOf(plans));
                            }
                        }
                    }

                    private static void adapted() {
                        try (QueryPlanRecorder plans = EngineQueryPlanRecorder.install();
                                Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(SchemaDefinition.builder(AdaptedDoc.class)
                                        .field(AdaptedDoc::id).field(AdaptedDoc::body).field(AdaptedDoc::secret)
                                        .adapter(AdaptedDoc::body, new StringAdapter())
                                        .adapter(AdaptedDoc::secret, new OpaqueStringAdapter())
                                        .build());
                                tx.persist(new AdaptedDoc("a1", "Java tea", "java"));
                                tx.persist(new AdaptedDoc("a2", "coffee", "java"));
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("ad.indexId", tx.indexes().define(IndexDefinition.builder(AdaptedDoc.class)
                                        .fullText(AdaptedDoc::body).build()).value());
                                print("ad.opaqueIndex", codeOf(() -> tx.indexes().define(
                                        IndexDefinition.builder(AdaptedDoc.class).fullText(AdaptedDoc::secret).build())));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("ad.java", idsOf(read.query(AdaptedDoc.class)
                                        .where(Predicate.fullText(FieldRef.field(AdaptedDoc::body), "JAVA")).list(),
                                        AdaptedDoc::id));
                                print("ad.javaPlan", planOf(plans));
                            }
                        }
                    }

                    private static SchemaDefinition docDefinition() {
                        return SchemaDefinition.builder(Doc.class)
                                .field(Doc::id).field(Doc::body).field(Doc::title).build();
                    }

                    private static void seed(WriteTransaction tx) {
                        tx.persist(new Doc("d1", "Java coffee, JAVA tea!", "Alpha beta"));
                        tx.persist(new Doc("d2", "java Tea", "beta"));
                        tx.persist(new Doc("d3", "Coffee-drink java", "gamma"));
                        tx.persist(new Doc("d4", null, "java"));
                        tx.persist(new Doc("d5", "!!!", ""));
                        tx.persist(new Doc("d6", "Well-Known Java", "delta java"));
                        tx.persist(new Doc("d7", "\\u00c9CLAIR java", "plain"));
                    }

                    private static String whereIds(ReadTransaction read, Predicate<? super Doc> predicate) {
                        return idsOf(read.query(Doc.class).where(predicate).list(), Doc::id);
                    }

                    private static <T> String idsOf(java.util.List<T> rows,
                            java.util.function.Function<T, String> idOf) {
                        StringBuilder joined = new StringBuilder();
                        for (T row : rows) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(idOf.apply(row));
                        }
                        return joined.toString();
                    }

                    private static String catalogOf(ReadTransaction read) {
                        StringBuilder joined = new StringBuilder();
                        for (var descriptor : read.indexes().all()) {
                            if (joined.length() > 0) {
                                joined.append(';');
                            }
                            joined.append(descriptor.indexId().value()).append(':')
                                    .append(descriptor.kind()).append(':')
                                    .append(descriptor.tokenizerId() == null ? "-" : descriptor.tokenizerId().value());
                        }
                        return joined.toString();
                    }

                    private static String planOf(QueryPlanRecorder recorder) {
                        QueryPlanRecorder.Plan plan = recorder == null ? null : recorder.lastPlan();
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
        sources.put("org/ozimdb/test/ft/FtMain.java", mainClass());
        return sources;
    }
}
