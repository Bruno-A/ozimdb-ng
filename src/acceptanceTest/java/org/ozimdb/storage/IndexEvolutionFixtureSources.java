package org.ozimdb.storage;

import java.util.HashMap;
import java.util.Map;

/**
 * The inline sources of the index-evolution engine fixture of ticket 22.
 *
 * <p>The fixture is a plain class-path consumer of the public API. Versioned
 * shapes of one persisted identity live side by side as distinct Java classes
 * bound to one explicit Class ID, so binaries compiled against the earlier and
 * later declarations can be exercised in one child JVM. It prints the
 * contract-level observations (catalog identities, query results, error
 * codes, and recorded internal plans) its acceptance suites pin.</p>
 */
final class IndexEvolutionFixtureSources {

    private IndexEvolutionFixtureSources() {
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.idxev;

                import java.lang.reflect.Field;
                import java.nio.file.Path;
                import java.util.ArrayList;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.function.Function;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.index.IndexDefinition;
                import org.ozim.db.api.index.IndexId;
                import org.ozim.db.api.index.Tokenizer;
                import org.ozim.db.api.index.TokenizerId;
                import org.ozim.db.api.query.FieldRef;
                import org.ozim.db.api.query.Predicate;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.FieldId;
                import org.ozim.db.api.schema.IRObject;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.MigrationPath;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.SchemaType;
                import org.ozim.db.api.schema.Upcaster;
                import org.ozim.db.api.schema.UpcasterId;
                import org.ozim.db.test.support.storage.CheckpointControl;
                import org.ozim.db.test.support.storage.EngineCheckpointControl;
                import org.ozim.db.test.support.storage.EngineQueryPlanRecorder;
                import org.ozim.db.test.support.storage.QueryPlanRecorder;

                public final class IdxEvMain {

                    private static final ClassId PERSON = ClassId.of(101);
                    private static final ClassId DOCP = ClassId.of(102);
                    private static final ClassId ENTRY = ClassId.of(103);
                    private static final ClassId SWATCH = ClassId.of(104);
                    private static final ClassId PATH = ClassId.of(105);
                    private static final ClassId BAG = ClassId.of(106);
                    private static final ClassId DOCT = ClassId.of(107);
                    private static final ClassId PRICE = ClassId.of(108);
                    private static final ClassId BASE = ClassId.of(109);
                    private static final ClassId CHILD = ClassId.of(110);
                    private static final ClassId DOCC = ClassId.of(111);

                    private static Path directory;
                    private static QueryPlanRecorder plans;

                    private IdxEvMain() {
                    }

                    public record PersonV1(String name, Integer age, String legacy) {
                    }

                    public record PersonV2(String name, Integer age) {
                    }

                    public record PersonV3(String name, Integer age, String legacy) {
                    }

                    public record PersonNamed(String fullName, Integer age, String legacy) {
                    }

                    public record RenamedPerson(String name, Integer age, String legacy) {
                    }

                    public record EntryV1(String label, Integer count) {
                    }

                    public record EntryV2(String label, Long count) {
                    }

                    public enum ShadeV1 { RED, GREEN }

                    public enum ShadeV2 { RED, GREEN, BLUE }

                    public record SwatchV1(ShadeV1 shade) {
                    }

                    public record SwatchV2(ShadeV2 shade) {
                    }

                    public record PathV1(long value) {
                    }

                    public record PathV2(int value) {
                    }

                    public record BagV1(String tag) {
                    }

                    public record BagV2(List<String> tag) {
                    }

                    public record DocT(String title) {
                    }

                    public record DocT2(int title) {
                    }

                    public record DocC(String body) {
                    }

                    public record Amount(long cents) {
                    }

                    public static final class PriceV1 {

                        private Amount amount;

                        public PriceV1() {
                        }

                        public Amount getAmount() {
                            return amount;
                        }

                        public void setAmount(Amount amount) {
                            this.amount = amount;
                        }
                    }

                    public static final class PriceV2 {

                        private Amount amount;

                        public PriceV2() {
                        }

                        public Amount getAmount() {
                            return amount;
                        }

                        public void setAmount(Amount amount) {
                            this.amount = amount;
                        }
                    }

                    public static final class DocP1 {

                        private String title;
                        private String body;

                        public DocP1() {
                        }

                        public String getTitle() {
                            return title;
                        }

                        public void setTitle(String title) {
                            this.title = title;
                        }

                        public String getBody() {
                            return body;
                        }

                        public void setBody(String body) {
                            this.body = body;
                        }
                    }

                    public static final class DocP2 {

                        private String title;
                        private String body;

                        public DocP2() {
                        }

                        public String getTitle() {
                            return title;
                        }

                        public void setTitle(String title) {
                            this.title = title;
                        }

                        public String getBody() {
                            return body;
                        }

                        public void setBody(String body) {
                            this.body = body;
                        }
                    }

                    public static class BaseV1 {

                        private String name;
                        private String legacy;

                        public BaseV1() {
                        }

                        public String getName() {
                            return name;
                        }

                        public void setName(String name) {
                            this.name = name;
                        }

                        public String getLegacy() {
                            return legacy;
                        }

                        public void setLegacy(String legacy) {
                            this.legacy = legacy;
                        }
                    }

                    public static class BaseV2 {

                        private String name;

                        public BaseV2() {
                        }

                        public String getName() {
                            return name;
                        }

                        public void setName(String name) {
                            this.name = name;
                        }
                    }

                    public static final class ChildV1 extends BaseV1 {

                        private String extra;

                        public ChildV1() {
                        }

                        public String getExtra() {
                            return extra;
                        }

                        public void setExtra(String extra) {
                            this.extra = extra;
                        }
                    }

                    public static final class ChildV2 extends BaseV2 {

                        private String extra;

                        public ChildV2() {
                        }

                        public String getExtra() {
                            return extra;
                        }

                        public void setExtra(String extra) {
                            this.extra = extra;
                        }
                    }

                    public static final class CaseTokenizer implements Tokenizer {

                        @Override
                        public TokenizerId id() {
                            return TokenizerId.of("case-sensitive");
                        }

                        @Override
                        public List<String> tokenize(String text) {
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

                    public static final class AmtA implements TypeAdapter<Amount> {

                        @Override
                        public AdapterId id() {
                            return AdapterId.of("amt-a");
                        }

                        @Override
                        public int version() {
                            return 1;
                        }

                        @Override
                        public SchemaType schemaType() {
                            return SchemaType.PrimitiveType.LONG;
                        }

                        @Override
                        public IRValue encode(Amount value) {
                            return new IRValue.IntegralValue(IRValue.IntegralWidth.LONG, value.cents());
                        }

                        @Override
                        public Amount decode(IRValue value) {
                            return new Amount(((IRValue.IntegralValue) value).value());
                        }
                    }

                    public static final class AmtB implements TypeAdapter<Amount> {

                        @Override
                        public AdapterId id() {
                            return AdapterId.of("amt-b");
                        }

                        @Override
                        public int version() {
                            return 1;
                        }

                        @Override
                        public SchemaType schemaType() {
                            return SchemaType.PrimitiveType.LONG;
                        }

                        @Override
                        public IRValue encode(Amount value) {
                            return new IRValue.IntegralValue(IRValue.IntegralWidth.LONG, value.cents());
                        }

                        @Override
                        public Amount decode(IRValue value) {
                            return new Amount(((IRValue.IntegralValue) value).value());
                        }
                    }

                    public static final class NarrowUpcaster implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("idxev-narrow-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return PATH;
                        }

                        @Override
                        public int fromVersion() {
                            return 1;
                        }

                        @Override
                        public int toVersion() {
                            return 2;
                        }

                        @Override
                        public IRObject upgrade(IRObject source) {
                            long value = ((IRValue.IntegralValue) source.fields().get(FieldId.of(1))).value();
                            return new IRObject(PATH, 2, Map.of(FieldId.of(1),
                                    new IRValue.IntegralValue(IRValue.IntegralWidth.INT, Math.toIntExact(value))));
                        }
                    }

                    public static final class BagUpcaster implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("idxev-bag-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return BAG;
                        }

                        @Override
                        public int fromVersion() {
                            return 1;
                        }

                        @Override
                        public int toVersion() {
                            return 2;
                        }

                        @Override
                        public IRObject upgrade(IRObject source) {
                            IRValue value = source.fields().get(FieldId.of(1));
                            IRValue out = value instanceof IRValue.StringValue text
                                    ? new IRValue.ListValue(List.of(text))
                                    : IRValue.NullValue.INSTANCE;
                            return new IRObject(BAG, 2, Map.of(FieldId.of(1), out));
                        }
                    }

                    public static final class DocUpcaster implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("idxev-doc-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return DOCT;
                        }

                        @Override
                        public int fromVersion() {
                            return 1;
                        }

                        @Override
                        public int toVersion() {
                            return 2;
                        }

                        @Override
                        public IRObject upgrade(IRObject source) {
                            IRValue value = source.fields().get(FieldId.of(1));
                            IRValue out = value instanceof IRValue.StringValue text
                                    ? new IRValue.IntegralValue(IRValue.IntegralWidth.INT, text.value().length())
                                    : IRValue.NullValue.INSTANCE;
                            return new IRObject(DOCT, 2, Map.of(FieldId.of(1), out));
                        }
                    }

                    public static final class PriceUpcaster implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("idxev-price-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return PRICE;
                        }

                        @Override
                        public int fromVersion() {
                            return 1;
                        }

                        @Override
                        public int toVersion() {
                            return 2;
                        }

                        @Override
                        public IRObject upgrade(IRObject source) {
                            return new IRObject(PRICE, 2,
                                    Map.of(FieldId.of(1), source.fields().get(FieldId.of(1))));
                        }
                    }

                    public static void main(String[] args) {
                        directory = Path.of(args[0]);
                        String scenario = "removal";
                        for (int index = 1; index < args.length; index++) {
                            if (args[index].startsWith("scenario=")) {
                                scenario = args[index].substring("scenario=".length());
                            }
                        }
                        try (QueryPlanRecorder recorder = EngineQueryPlanRecorder.install()) {
                            plans = recorder;
                            switch (scenario) {
                                case "removal" -> removal();
                                case "transient" -> transientDoc();
                                case "rename" -> rename();
                                case "retype" -> retype();
                                case "migration" -> migration();
                                case "hierarchy" -> hierarchy();
                                case "abort" -> abort();
                                case "pendingcustom" -> pendingCustom();
                                case "pendingmigration" -> pendingMigration();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    // ---------- field removal, re-add, checkpoint high-water ----------

                    private static void removal() {
                        try (CheckpointControl checkpoints = EngineCheckpointControl.install(1000)) {
                            try (Database database = open()) {
                                ReadTransaction pinned;
                                Session pinnedSession;
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personV1Definition());
                                    tx.persist(new PersonV1("ada", 42, "FORMER"));
                                    tx.persist(new PersonV1("bob", 7, "OLD"));
                                    tx.persist(new PersonV1("cy", 42, null));
                                    print("rem.legacyIndex", tx.indexes().define(IndexDefinition.builder(PersonV1.class)
                                            .singleField(PersonV1::legacy).build()).value());
                                    print("rem.ageIndex", tx.indexes().define(IndexDefinition.builder(PersonV1.class)
                                            .singleField(PersonV1::age).build()).value());
                                    print("rem.compositeIndex", tx.indexes().define(IndexDefinition.builder(PersonV1.class)
                                            .composite(PersonV1::name, PersonV1::legacy).build()).value());
                                    tx.commit();
                                }
                                pinnedSession = database.session();
                                pinned = pinnedSession.read();
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personV2Definition());
                                    print("rem.replacementAgeIndex", tx.indexes().define(
                                            IndexDefinition.builder(PersonV2.class)
                                                    .singleField(PersonV2::age).build()).value());
                                    tx.commit();
                                }
                                print("rem.pinnedCatalog", catalogIds(pinned));
                                print("rem.pinnedLegacy", whereIds(pinned, PersonV1.class,
                                        FieldRef.field(PersonV1::legacy).eq("OLD"), PersonV1::name));
                                print("rem.pinnedLegacyPlan", planOf(plans));
                                pinned.close();
                                pinnedSession.close();
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("rem.version", read.schemas().currentVersion(PERSON));
                                    print("rem.catalogAfterDrop", catalogIds(read));
                                    print("rem.ageEq", whereIds(read, PersonV2.class,
                                            FieldRef.field(PersonV2::age).eq(42), PersonV2::name));
                                    print("rem.ageEqPlan", planOf(plans));
                                    print("rem.nameEqPlan", planOf2(read, plans));
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(personV3Definition());
                                    tx.commit();
                                }
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("rem.version3", read.schemas().currentVersion(PERSON));
                                    print("rem.v3FieldIds", fieldIds(read.schemas().descriptor(PERSON, 3)));
                                    print("rem.catalogAfterReadd", catalogIds(read));
                                    print("rem.readdedLegacy", whereIds(read, PersonV3.class,
                                            FieldRef.field(PersonV3::legacy).eq("OLD"), PersonV3::name));
                                    print("rem.readdedLegacyPlan", planOf(plans));
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    print("rem.newLegacyIndex", tx.indexes().define(
                                            IndexDefinition.builder(PersonV3.class)
                                                    .singleField(PersonV3::legacy).build()).value());
                                    tx.persist(new PersonV3("dan", 3, "OLD"));
                                    tx.commit();
                                }
                                checkpoints.requestAndAwait();
                            }
                            try (Database database = openBound(personV3Definition())) {
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("rem.catalogAfterCheckpoint", catalogIds(read));
                                    print("rem.legacyAfterReopen", whereIds(read, PersonV3.class,
                                            FieldRef.field(PersonV3::legacy).eq("OLD"), PersonV3::name));
                                    print("rem.legacyAfterReopenPlan", planOf(plans));
                                }
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    print("rem.freshAfterCheckpoint", tx.indexes().define(
                                            IndexDefinition.builder(PersonV3.class)
                                                    .singleField(PersonV3::name).build()).value());
                                    tx.commit();
                                }
                            }
                        }
                    }

                    private static String planOf2(ReadTransaction read, QueryPlanRecorder recorder) {
                        read.query(PersonV2.class).where(FieldRef.field(PersonV2::name).eq("ada")).list();
                        return planOf(recorder);
                    }

                    // ---------- persisted -> transient ----------

                    private static void transientDoc() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(docP1Definition());
                                DocP1 first = new DocP1();
                                first.setTitle("t1");
                                first.setBody("b1");
                                tx.persist(first);
                                print("tr.titleIndex", tx.indexes().define(IndexDefinition.builder(DocP1.class)
                                        .singleField(DocP1::getTitle).build()).value());
                                print("tr.bodyIndex", tx.indexes().define(IndexDefinition.builder(DocP1.class)
                                        .singleField(DocP1::getBody).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(docP2Definition());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("tr.version", read.schemas().currentVersion(DOCP));
                                print("tr.catalogAfterTransient", catalogIds(read));
                                print("tr.bodyQuery", codeOf(() -> read.query(DocP2.class)
                                        .where(FieldRef.field(DocP2::getBody).eq("b1")).list()));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(docP1Definition());
                                DocP1 fresh = new DocP1();
                                fresh.setTitle("t2");
                                fresh.setBody("b1");
                                tx.persist(fresh);
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("tr.version3", read.schemas().currentVersion(DOCP));
                                print("tr.catalogAfterReadd", catalogIds(read));
                                print("tr.bodyAfterReadd", whereIds(read, DocP1.class,
                                        FieldRef.field(DocP1::getBody).eq("b1"), DocP1::getTitle));
                                print("tr.bodyAfterReaddPlan", planOf(plans));
                            }
                        }
                    }

                    // ---------- pure renames ----------

                    private static void rename() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV1Definition());
                                tx.persist(new PersonV1("ada", 42, "FORMER"));
                                tx.persist(new PersonV1("bob", 7, "OLD"));
                                print("ren.nameIndex", tx.indexes().define(IndexDefinition.builder(PersonV1.class)
                                        .singleField(PersonV1::name).build()).value());
                                print("ren.ageIndex", tx.indexes().define(IndexDefinition.builder(PersonV1.class)
                                        .singleField(PersonV1::age).build()).value());
                                tx.commit();
                            }
                            Session pinnedSession = database.session();
                            ReadTransaction pinned = pinnedSession.read();
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personNamedDefinition());
                                tx.persist(new PersonNamed("cy", 9, "NEW"));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("ren.versionAfterFieldRename", read.schemas().currentVersion(PERSON));
                                print("ren.catalogAfterFieldRename", catalogIds(read));
                                print("ren.v1FieldNames", fieldNames(read.schemas().descriptor(PERSON, 1)));
                                print("ren.namedEq", whereIds(read, PersonNamed.class,
                                        FieldRef.field(PersonNamed::fullName).eq("ada"), PersonNamed::fullName));
                                print("ren.namedEqPlan", planOf(plans));
                            }
                            print("ren.pinnedEq", whereIds(pinned, PersonV1.class,
                                    FieldRef.field(PersonV1::name).eq("ada"), PersonV1::name));
                            print("ren.pinnedEqPlan", planOf(plans));
                            pinned.close();
                            pinnedSession.close();
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(renamedPersonDefinition());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("ren.versionAfterClassRename", read.schemas().currentVersion(PERSON));
                                print("ren.catalogAfterClassRename", catalogIds(read));
                                print("ren.classEq", whereIds(read, RenamedPerson.class,
                                        FieldRef.field(RenamedPerson::name).eq("ada"), RenamedPerson::name));
                                print("ren.classEqPlan", planOf(plans));
                            }
                        }
                        try (Database database = Database.builder(directory)
                                .schema(renamedPersonDefinition()).open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("ren.reopenCatalog", catalogIds(read));
                                print("ren.reopenEq", whereIds(read, RenamedPerson.class,
                                        FieldRef.field(RenamedPerson::name).eq("ada"), RenamedPerson::name));
                                print("ren.reopenEqPlan", planOf(plans));
                            }
                        }
                    }

                    // ---------- widening and enum append rebuilds ----------

                    private static void retype() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(entryV1Definition());
                                tx.persist(new EntryV1("a", 5));
                                tx.persist(new EntryV1("b", null));
                                tx.persist(new EntryV1("c", 9));
                                print("ret.countIndex", tx.indexes().define(IndexDefinition.builder(EntryV1.class)
                                        .singleField(EntryV1::count).build()).value());
                                print("ret.compositeIndex", tx.indexes().define(IndexDefinition.builder(EntryV1.class)
                                        .composite(EntryV1::label, EntryV1::count).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(entryV2Definition());
                                tx.persist(new EntryV2("d", 5L));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("ret.version", read.schemas().currentVersion(ENTRY));
                                print("ret.catalog", catalogIds(read));
                                print("ret.countEq5", whereIds(read, EntryV2.class,
                                        FieldRef.field(EntryV2::count).eq(5L), EntryV2::label));
                                print("ret.countEq5Plan", planOf(plans));
                                print("ret.compositeEq", whereIds(read, EntryV2.class,
                                        FieldRef.field(EntryV2::label).eq("a").and(
                                                FieldRef.field(EntryV2::count).eq(5L)), EntryV2::label));
                                print("ret.compositeEqPlan", planOf(plans));
                                print("ret.countNull", whereIds(read, EntryV2.class,
                                        FieldRef.field(EntryV2::count).isNull(), EntryV2::label));
                                print("ret.countNullPlan", planOf(plans));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(swatchV1Definition());
                                tx.persist(new SwatchV1(ShadeV1.GREEN));
                                tx.persist(new SwatchV1(ShadeV1.RED));
                                print("ret.shadeIndex", tx.indexes().define(IndexDefinition.builder(SwatchV1.class)
                                        .singleField(SwatchV1::shade).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(swatchV2Definition());
                                tx.persist(new SwatchV2(ShadeV2.BLUE));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("ret.swatchVersion", read.schemas().currentVersion(SWATCH));
                                print("ret.catalogAfterEnum", catalogIds(read));
                                print("ret.blueEq", namesOf(read.query(SwatchV2.class)
                                        .where(FieldRef.field(SwatchV2::shade).eq(ShadeV2.BLUE)).list()));
                                print("ret.blueEqPlan", planOf(plans));
                                print("ret.greenEq", namesOf(read.query(SwatchV2.class)
                                        .where(FieldRef.field(SwatchV2::shade).eq(ShadeV2.GREEN)).list()));
                                print("ret.greenEqPlan", planOf(plans));
                            }
                        }
                    }

                    // ---------- migration retypes, ineligible drops, adapter change ----------

                    private static void migration() {
                        DatabaseBuilder builder = Database.builder(directory)
                                .adapter(new AmtA()).adapter(new AmtB());
                        try (Database database = builder.open()) {
                            Oid oldPath;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pathV1Definition());
                                oldPath = tx.persist(new PathV1(9L));
                                tx.persist(new PathV1(5L));
                                print("mig.pathIndex", tx.indexes().define(IndexDefinition.builder(PathV1.class)
                                        .singleField(PathV1::value).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pathV2Definition());
                                tx.persist(new PathV2(5));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("mig.pathVersion", read.schemas().currentVersion(PATH));
                                print("mig.pathCatalog", catalogIds(read));
                                print("mig.pathEq9", valuesOf(read.query(PathV2.class)
                                        .where(FieldRef.field(PathV2::value).eq(9)).list()));
                                print("mig.pathEq9Plan", planOf(plans));
                                print("mig.pathMigratedGet", read.get(oldPath, PathV2.class).value());
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(bagV1Definition());
                                tx.persist(new BagV1("x"));
                                print("mig.bagIndex", tx.indexes().define(IndexDefinition.builder(BagV1.class)
                                        .singleField(BagV1::tag).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(bagV2Definition());
                                tx.persist(new BagV2(List.of("x")));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("mig.bagVersion", read.schemas().currentVersion(BAG));
                                print("mig.catalogAfterBagDrop", catalogIds(read));
                                print("mig.bagEq", sizesOf(read.query(BagV2.class)
                                        .where(FieldRef.field(BagV2::tag).eq(List.of("x"))).list()));
                                print("mig.bagEqPlan", planOf(plans));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(docTDefinition());
                                tx.persist(new DocT("hello"));
                                print("mig.docIndex", tx.indexes().define(IndexDefinition.builder(DocT.class)
                                        .fullText(DocT::title).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(docT2Definition());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("mig.docVersion", read.schemas().currentVersion(DOCT));
                                print("mig.catalogAfterDocDrop", catalogIds(read));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(priceV1Definition());
                                PriceV1 stored = new PriceV1();
                                stored.setAmount(new Amount(700L));
                                tx.persist(stored);
                                print("mig.priceIndex", tx.indexes().define(IndexDefinition.builder(PriceV1.class)
                                        .singleField(PriceV1::getAmount).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(priceV2Definition());
                                PriceV2 fresh = new PriceV2();
                                fresh.setAmount(new Amount(700L));
                                tx.persist(fresh);
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("mig.priceVersion", read.schemas().currentVersion(PRICE));
                                print("mig.finalCatalog", catalogIds(read));
                                print("mig.priceEqCount", read.query(PriceV2.class)
                                        .where(FieldRef.field(PriceV2::getAmount).eq(new Amount(700L)))
                                        .list().size());
                                print("mig.priceEqPlan", planOf(plans));
                            }
                        }
                    }

                    // ---------- hierarchy: per-concrete-owner evaluation ----------

                    private static void hierarchy() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(baseV1Definition(), childV1Definition());
                                ChildV1 child = new ChildV1();
                                child.setName("n1");
                                child.setLegacy("L");
                                child.setExtra("e1");
                                tx.persist(child);
                                BaseV1 base = new BaseV1();
                                base.setName("n2");
                                base.setLegacy("L");
                                tx.persist(base);
                                print("hier.childLegacyIndex", tx.indexes().define(
                                        IndexDefinition.builder(ChildV1.class)
                                                .singleField(ChildV1::getLegacy).build()).value());
                                print("hier.baseLegacyIndex", tx.indexes().define(
                                        IndexDefinition.builder(BaseV1.class)
                                                .singleField(BaseV1::getLegacy).build()).value());
                                print("hier.childNameIndex", tx.indexes().define(
                                        IndexDefinition.builder(ChildV1.class)
                                                .singleField(ChildV1::getName).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(baseV2Definition(), childV2Definition());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("hier.baseVersion", read.schemas().currentVersion(BASE));
                                print("hier.childVersion", read.schemas().currentVersion(CHILD));
                                print("hier.catalog", catalogIds(read));
                                print("hier.childNameEq", whereIds(read, ChildV2.class,
                                        FieldRef.field(ChildV2::getName).eq("n1"), ChildV2::getExtra));
                                print("hier.childNameEqPlan", planOf(plans));
                            }
                        }
                    }

                    // ---------- aborted evolution and net-diff permutations ----------

                    private static void abort() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV1Definition());
                                tx.persist(new PersonV1("ada", 42, "FORMER"));
                                tx.persist(new PersonV1("bob", 7, "OLD"));
                                print("ab.legacyIndex", tx.indexes().define(IndexDefinition.builder(PersonV1.class)
                                        .singleField(PersonV1::legacy).build()).value());
                                print("ab.ageIndex", tx.indexes().define(IndexDefinition.builder(PersonV1.class)
                                        .singleField(PersonV1::age).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV2Definition());
                                print("ab.abortedDefineId", tx.indexes().define(
                                        IndexDefinition.builder(PersonV2.class)
                                                .singleField(PersonV2::name).build()).value());
                                tx.persist(new PersonV2("cy", 1));
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("ab.versionAfterAbort", read.schemas().currentVersion(PERSON));
                                print("ab.catalogAfterAbort", catalogIds(read));
                                print("ab.legacyAfterAbort", whereIds(read, PersonV1.class,
                                        FieldRef.field(PersonV1::legacy).eq("OLD"), PersonV1::name));
                                print("ab.legacyAfterAbortPlan", planOf(plans));
                                print("ab.nameAfterAbortPlan", planOf2V1(read));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("ab.permutedDefineId", tx.indexes().define(
                                        IndexDefinition.builder(PersonV1.class)
                                                .singleField(PersonV1::legacy).build()).value());
                                tx.schemas().register(personV2Definition());
                                tx.indexes().drop(IndexId.of(1));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("ab.versionAfterCommit", read.schemas().currentVersion(PERSON));
                                print("ab.catalogAfterCommit", catalogIds(read));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("ab.reusedDefineId", tx.indexes().define(
                                        IndexDefinition.builder(PersonV2.class)
                                                .singleField(PersonV2::name).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("ab.finalCatalog", catalogIds(read));
                                print("ab.nameEq", whereIds(read, PersonV2.class,
                                        FieldRef.field(PersonV2::name).eq("ada"), PersonV2::name));
                                print("ab.nameEqPlan", planOf(plans));
                            }
                        }
                    }

                    private static String planOf2V1(ReadTransaction read) {
                        read.query(PersonV1.class).where(FieldRef.field(PersonV1::name).eq("ada")).list();
                        return planOf(plans);
                    }

                    // ---------- recovery: custom tokenizer pending ----------

                    private static void pendingCustom() {
                        try (Database database = Database.builder(directory)
                                .tokenizer(new CaseTokenizer()).open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(docCDefinition());
                                tx.persist(new DocC("Alpha beta"));
                                tx.persist(new DocC("alpha GAMMA"));
                                tx.persist(new DocC("beta"));
                                print("pc.indexId", tx.indexes().define(IndexDefinition.builder(DocC.class)
                                        .fullText(DocC::body, new CaseTokenizer()).build()).value());
                                tx.commit();
                            }
                        }
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("pc.catalogWithoutTokenizer", catalogIds(read));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(docCDefinition());
                                print("pc.builtinScan", whereIds(tx, DocC.class,
                                        Predicate.fullText(FieldRef.field(DocC::body), "ALPHA"), DocC::body));
                                print("pc.builtinScanPlan", planOf(plans));
                                tx.rollback();
                            }
                        }
                        try (Database database = Database.builder(directory)
                                .tokenizer(new CaseTokenizer())
                                .schema(docCDefinition()).open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("pc.customProbe", whereIds(read, DocC.class,
                                        Predicate.fullText(FieldRef.field(DocC::body),
                                                new CaseTokenizer(), "Alpha"), DocC::body));
                                print("pc.customProbePlan", planOf(plans));
                            }
                        }
                    }

                    // ---------- recovery: migration-dependent pending ----------

                    private static void pendingMigration() {
                        Oid oldOid;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pathV1Definition());
                                oldOid = tx.persist(new PathV1(9L));
                                print("pm.indexId", tx.indexes().define(IndexDefinition.builder(PathV1.class)
                                        .singleField(PathV1::value).build()).value());
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pathV2Definition());
                                tx.persist(new PathV2(5));
                                tx.commit();
                            }
                        }
                        try (Database database = Database.builder(directory)
                                .schema(pathV2DefinitionNoPath()).open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("pm.catalogPending", catalogIds(read));
                                print("pm.pendingEq5", valuesOf(read.query(PathV2.class)
                                        .where(FieldRef.field(PathV2::value).eq(5)).list()));
                                print("pm.pendingEq5Plan", planOf(plans));
                                print("pm.pendingGetOld", codeOf(() -> read.get(oldOid, PathV2.class)));
                            }
                        }
                        try (Database database = Database.builder(directory)
                                .schema(pathV2Definition()).open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("pm.catalogBound", catalogIds(read));
                                print("pm.boundEq9", valuesOf(read.query(PathV2.class)
                                        .where(FieldRef.field(PathV2::value).eq(9)).list()));
                                print("pm.boundEq9Plan", planOf(plans));
                                print("pm.boundGetOld", read.get(oldOid, PathV2.class).value());
                            }
                        }
                    }

                    // ---------- definitions ----------

                    private static SchemaDefinition personV1Definition() {
                        return SchemaDefinition.builder(PersonV1.class)
                                .classId(PERSON)
                                .field(PersonV1::name).field(PersonV1::age).field(PersonV1::legacy)
                                .build();
                    }

                    private static SchemaDefinition personV2Definition() {
                        return SchemaDefinition.builder(PersonV2.class)
                                .classId(PERSON)
                                .field(FieldId.of(1), PersonV2::name).field(FieldId.of(2), PersonV2::age)
                                .build();
                    }

                    private static SchemaDefinition personV3Definition() {
                        return SchemaDefinition.builder(PersonV3.class)
                                .classId(PERSON)
                                .field(FieldId.of(1), PersonV3::name).field(FieldId.of(2), PersonV3::age)
                                .field(PersonV3::legacy)
                                .build();
                    }

                    private static SchemaDefinition personNamedDefinition() {
                        return SchemaDefinition.builder(PersonNamed.class)
                                .classId(PERSON)
                                .rename(FieldId.of(1), PersonNamed::fullName)
                                .field(PersonNamed::age).field(PersonNamed::legacy)
                                .build();
                    }

                    private static SchemaDefinition renamedPersonDefinition() {
                        return SchemaDefinition.builder(RenamedPerson.class)
                                .classId(PERSON)
                                .field(RenamedPerson::name).field(RenamedPerson::age)
                                .field(RenamedPerson::legacy)
                                .build();
                    }

                    private static SchemaDefinition docP1Definition() {
                        return SchemaDefinition.builder(DocP1.class)
                                .classId(DOCP)
                                .field(field(DocP1.class, "title"), DocP1::getTitle)
                                .field(field(DocP1.class, "body"), DocP1::getBody)
                                .build();
                    }

                    private static SchemaDefinition docP2Definition() {
                        return SchemaDefinition.builder(DocP2.class)
                                .classId(DOCP)
                                .field(FieldId.of(1), field(DocP2.class, "title"), DocP2::getTitle)
                                .transientField(field(DocP2.class, "body"), DocP2::getBody)
                                .build();
                    }

                    private static SchemaDefinition entryV1Definition() {
                        return SchemaDefinition.builder(EntryV1.class)
                                .classId(ENTRY)
                                .field(EntryV1::label).field(EntryV1::count)
                                .build();
                    }

                    private static SchemaDefinition entryV2Definition() {
                        return SchemaDefinition.builder(EntryV2.class)
                                .classId(ENTRY)
                                .field(FieldId.of(1), EntryV2::label).field(FieldId.of(2), EntryV2::count)
                                .build();
                    }

                    private static SchemaDefinition swatchV1Definition() {
                        return SchemaDefinition.builder(SwatchV1.class)
                                .classId(SWATCH)
                                .field(SwatchV1::shade)
                                .build();
                    }

                    private static SchemaDefinition swatchV2Definition() {
                        return SchemaDefinition.builder(SwatchV2.class)
                                .classId(SWATCH)
                                .field(SwatchV2::shade)
                                .build();
                    }

                    private static SchemaDefinition pathV1Definition() {
                        return SchemaDefinition.builder(PathV1.class)
                                .classId(PATH)
                                .field(PathV1::value)
                                .build();
                    }

                    private static SchemaDefinition pathV2Definition() {
                        return SchemaDefinition.builder(PathV2.class)
                                .classId(PATH)
                                .field(FieldId.of(1), PathV2::value)
                                .migration(MigrationPath.builder(PATH, 1, 2)
                                        .step(new NarrowUpcaster()).build())
                                .build();
                    }

                    private static SchemaDefinition pathV2DefinitionNoPath() {
                        return SchemaDefinition.builder(PathV2.class)
                                .classId(PATH)
                                .field(FieldId.of(1), PathV2::value)
                                .build();
                    }

                    private static SchemaDefinition bagV1Definition() {
                        return SchemaDefinition.builder(BagV1.class)
                                .classId(BAG)
                                .field(BagV1::tag)
                                .build();
                    }

                    private static SchemaDefinition bagV2Definition() {
                        return SchemaDefinition.builder(BagV2.class)
                                .classId(BAG)
                                .field(FieldId.of(1), BagV2::tag)
                                .migration(MigrationPath.builder(BAG, 1, 2)
                                        .step(new BagUpcaster()).build())
                                .build();
                    }

                    private static SchemaDefinition docTDefinition() {
                        return SchemaDefinition.builder(DocT.class)
                                .classId(DOCT)
                                .field(DocT::title)
                                .build();
                    }

                    private static SchemaDefinition docT2Definition() {
                        return SchemaDefinition.builder(DocT2.class)
                                .classId(DOCT)
                                .field(FieldId.of(1), DocT2::title)
                                .migration(MigrationPath.builder(DOCT, 1, 2)
                                        .step(new DocUpcaster()).build())
                                .build();
                    }

                    private static SchemaDefinition docCDefinition() {
                        return SchemaDefinition.builder(DocC.class)
                                .classId(DOCC)
                                .field(DocC::body)
                                .build();
                    }

                    private static SchemaDefinition priceV1Definition() {
                        return SchemaDefinition.builder(PriceV1.class)
                                .classId(PRICE)
                                .field(field(PriceV1.class, "amount"), PriceV1::getAmount)
                                .adapter(PriceV1::getAmount, new AmtA())
                                .build();
                    }

                    private static SchemaDefinition priceV2Definition() {
                        return SchemaDefinition.builder(PriceV2.class)
                                .classId(PRICE)
                                .field(FieldId.of(1), field(PriceV2.class, "amount"), PriceV2::getAmount)
                                .adapter(PriceV2::getAmount, new AmtB())
                                .migration(MigrationPath.builder(PRICE, 1, 2)
                                        .step(new PriceUpcaster()).build())
                                .build();
                    }

                    private static SchemaDefinition baseV1Definition() {
                        return SchemaDefinition.builder(BaseV1.class)
                                .classId(BASE)
                                .field(field(BaseV1.class, "name"), BaseV1::getName)
                                .field(field(BaseV1.class, "legacy"), BaseV1::getLegacy)
                                .build();
                    }

                    private static SchemaDefinition baseV2Definition() {
                        return SchemaDefinition.builder(BaseV2.class)
                                .classId(BASE)
                                .field(FieldId.of(1), field(BaseV2.class, "name"), BaseV2::getName)
                                .build();
                    }

                    private static SchemaDefinition childV1Definition() {
                        return SchemaDefinition.builder(ChildV1.class)
                                .classId(CHILD)
                                .field(field(ChildV1.class, "extra"), ChildV1::getExtra)
                                .build();
                    }

                    private static SchemaDefinition childV2Definition() {
                        return SchemaDefinition.builder(ChildV2.class)
                                .classId(CHILD)
                                .field(field(ChildV2.class, "extra"), ChildV2::getExtra)
                                .build();
                    }

                    // ---------- helpers ----------

                    private static Database open() {
                        return Database.open(directory);
                    }

                    private static Database openBound(SchemaDefinition definition) {
                        return Database.builder(directory).schema(definition).open();
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException failure) {
                            throw new IllegalStateException("Missing field " + name, failure);
                        }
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

                    private static String namesOf(List<SwatchV2> rows) {
                        StringBuilder joined = new StringBuilder();
                        for (SwatchV2 row : rows) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(String.valueOf(row.shade()));
                        }
                        return joined.toString();
                    }

                    private static String valuesOf(List<PathV2> rows) {
                        StringBuilder joined = new StringBuilder();
                        for (PathV2 row : rows) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(row.value());
                        }
                        return joined.toString();
                    }

                    private static String sizesOf(List<BagV2> rows) {
                        StringBuilder joined = new StringBuilder();
                        for (BagV2 row : rows) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(row.tag() == null ? "null" : String.valueOf(row.tag().size()));
                        }
                        return joined.toString();
                    }

                    private static String fieldIds(org.ozim.db.api.schema.SchemaDescriptor descriptor) {
                        StringBuilder joined = new StringBuilder();
                        for (var field : descriptor.fields()) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(field.fieldId().value());
                        }
                        return joined.toString();
                    }

                    private static String fieldNames(org.ozim.db.api.schema.SchemaDescriptor descriptor) {
                        StringBuilder joined = new StringBuilder();
                        for (var field : descriptor.fields()) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(field.name());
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
        Map<String, String> sources = new HashMap<>();
        sources.put("org/ozimdb/test/idxev/IdxEvMain.java", mainClass());
        return sources;
    }
}
