package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the scan-query engine fixture of ticket 18.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It registers
 * records and POJOs, persists rows, and prints the contract-level observations
 * (selected names, truth-table states, error codes) its acceptance suite pins.
 * Every scenario runs against a fresh database directory.</p>
 */
final class QueryScanFixtureSources {

    private QueryScanFixtureSources() {
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.query;

                import java.lang.reflect.Field;
                import java.math.BigDecimal;
                import java.nio.file.Path;
                import java.time.Instant;
                import java.util.ArrayList;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.Objects;
                import java.util.Optional;
                import java.util.UUID;
                import java.util.concurrent.atomic.AtomicInteger;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.index.Tokenizer;
                import org.ozim.db.api.index.TokenizerId;
                import org.ozim.db.api.query.FieldRef;
                import org.ozim.db.api.query.Predicate;
                import org.ozim.db.api.query.Query;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.FieldId;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.SchemaType;

                public final class QueryMain {

                    private static Path directory;
                    private static final Map<String, String> options = new HashMap<>();
                    static final AtomicInteger GETTER_CALLS = new AtomicInteger();

                    private QueryMain() {
                    }

                    public static void main(String[] args) {
                        directory = Path.of(args[0]);
                        for (int index = 1; index < args.length; index++) {
                            int equals = args[index].indexOf('=');
                            if (equals > 0) {
                                options.put(args[index].substring(0, equals), args[index].substring(equals + 1));
                            }
                        }
                        String scenario = options.getOrDefault("scenario", "basic");
                        try {
                            switch (scenario) {
                                case "basic" -> basic();
                                case "binding" -> binding();
                                case "overlay" -> overlay();
                                case "types" -> types();
                                case "sortpage" -> sortPage();
                                case "snapshot" -> snapshot();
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

                    public record Person(String name, Integer age, String bio, boolean active) {}

                    public static class Base {
                        private String name;
                        public Base() {}
                        public String getName() { GETTER_CALLS.incrementAndGet(); return name; }
                        public void setName(String name) { this.name = name; }
                        public String getLabel() { return "label:" + name; }
                    }

                    public static class Sub extends Base {
                        private int age;
                        private String secret;
                        public Sub() {}
                        public int getAge() { return age; }
                        public void setAge(int age) { this.age = age; }
                        public String getSecret() { return secret; }
                        public void setSecret(String secret) { this.secret = secret; }
                        @Override public String getLabel() { return "sub-label:" + getName(); }
                        public static String displayName(Sub sub) { return sub.getName(); }
                    }

                    public static class Unregistered {
                        private String name;
                        public Unregistered() {}
                        public String getName() { return name; }
                    }

                    public interface HasValue<T> { T getValue(); }

                    public static class ValueBox implements HasValue<String> {
                        private String value;
                        public ValueBox() {}
                        @Override public String getValue() { return value; }
                        public void setValue(String value) { this.value = value; }
                    }

                    public record Item(String name, int qty) {}

                    public enum Color { RED, BLUE, GREEN }

                    public record Typed(String id, Color color, BigDecimal amount, UUID token,
                            byte[] blob, Float ratio, Instant at, Optional<String> nickname,
                            List<String> tags) {}

                    public record Pet(String name) {}

                    public record Owner(String name, Pet pet) {}

                    public record Fragile(String name) {
                        public static volatile boolean armed;
                        public static final AtomicInteger CONSTRUCTIONS = new AtomicInteger();
                        public Fragile {
                            CONSTRUCTIONS.incrementAndGet();
                            if (armed && name.equals("boom")) {
                                throw new IllegalStateException("boom");
                            }
                        }
                    }

                    public static class SnapV1 {
                        private String name;
                        private long score;
                        public SnapV1() {}
                        public String getName() { return name; }
                        public void setName(String name) { this.name = name; }
                        public long getScore() { return score; }
                        public void setScore(long score) { this.score = score; }
                    }

                    public static class SnapV2 {
                        private String title;
                        private long score;
                        public SnapV2() {}
                        public String getTitle() { return title; }
                        public void setTitle(String title) { this.title = title; }
                        public long getScore() { return score; }
                        public void setScore(long score) { this.score = score; }
                    }

                    public static final class IdentityStringAdapter implements TypeAdapter<String> {
                        @Override public AdapterId id() { return AdapterId.of("identity-string"); }
                        @Override public int version() { return 1; }
                        @Override public IRValue encode(String value) { return new IRValue.StringValue(value); }
                        @Override public String decode(IRValue value) { return ((IRValue.StringValue) value).value(); }
                        @Override public SchemaType schemaType() { return SchemaType.SimpleType.STRING; }
                    }

                    // ---------- scenarios ----------

                    private static void basic() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                tx.persist(new Person("ada", 30, "Java databases rock", true));
                                tx.persist(new Person("grace", null, null, false));
                                tx.persist(new Person("alan", 41, "coffee and tea", true));
                                tx.persist(new Person("edsger", 25, "JAVA coffee Java", false));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Person, String> name = FieldRef.field(Person::name);
                                FieldRef<Person, Integer> age = FieldRef.field(Person::age);
                                print("basic.eqName", names(read.query(Person.class).where(name.eq("ada")).list(), Person::name));
                                print("basic.gtAge", names(read.query(Person.class).where(age.gt(30)).list(), Person::name));
                                print("basic.geAge", names(read.query(Person.class).where(age.ge(30)).list(), Person::name));
                                print("basic.ltAge", names(read.query(Person.class).where(age.lt(30)).list(), Person::name));
                                print("basic.leAge", names(read.query(Person.class).where(age.le(30)).list(), Person::name));
                                print("basic.neAge", names(read.query(Person.class).where(age.ne(30)).list(), Person::name));
                                print("basic.notEqAge", names(read.query(Person.class)
                                        .where(Predicate.not(age.eq(30))).list(), Person::name));
                                print("basic.isNullAge", names(read.query(Person.class).where(age.isNull()).list(), Person::name));
                                print("basic.isNotNullAge", names(read.query(Person.class).where(age.isNotNull()).list(), Person::name));
                                print("basic.orAgeName", names(read.query(Person.class)
                                        .where(age.gt(30).or(name.eq("ada"))).list(), Person::name));
                                print("basic.andContradiction", names(read.query(Person.class)
                                        .where(age.gt(30).and(age.isNull())).list(), Person::name));
                                print("basic.notIsNull", names(read.query(Person.class)
                                        .where(Predicate.not(age.isNull())).list(), Person::name));
                                print("basic.notIsNotNull", names(read.query(Person.class)
                                        .where(Predicate.not(age.isNotNull())).list(), Person::name));
                                print("basic.repeatedWhere", names(read.query(Person.class)
                                        .where(age.isNotNull()).where(age.gt(30)).list(), Person::name));
                                boolean activeTrue = read.query(Person.class)
                                        .where(FieldRef.field(Person::active).eq(true)).list().size() == 2;
                                print("basic.booleanEq", activeTrue);

                                // Complete 3VL truth table over the grace row (age null).
                                Predicate<Person> t = name.eq("grace");
                                Predicate<Person> f = name.eq("ada");
                                Predicate<Person> u = age.eq(30);
                                Map<String, Predicate<Person>> leaves = Map.of("T", t, "F", f, "U", u);
                                for (String left : List.of("T", "F", "U")) {
                                    print("basic.not" + left, state(read, Predicate.not(leaves.get(left))));
                                    for (String right : List.of("T", "F", "U")) {
                                        print("basic.and" + left + right,
                                                state(read, leaves.get(left).and(leaves.get(right))));
                                        print("basic.or" + left + right,
                                                state(read, leaves.get(left).or(leaves.get(right))));
                                    }
                                }

                                // Full text, scan fallback with the built-in tokenizer.
                                FieldRef<Person, String> bio = FieldRef.field(Person::bio);
                                print("basic.ftAllJava", names(read.query(Person.class)
                                        .where(Predicate.fullText(bio, "java")).list(), Person::name));
                                print("basic.ftAnyJavaTea", names(read.query(Person.class)
                                        .where(Predicate.fullTextAny(bio, "java", "tea")).list(), Person::name));
                                print("basic.ftAllJavaCoffee", names(read.query(Person.class)
                                        .where(Predicate.fullText(bio, "java", "coffee")).list(), Person::name));
                                print("basic.ftNotJava", names(read.query(Person.class)
                                        .where(Predicate.not(Predicate.fullText(bio, "java"))).list(), Person::name));
                            }
                        }
                        fullTextCustom();
                    }

                    private static String state(ReadTransaction read, Predicate<Person> predicate) {
                        Predicate<Person> graceTrue = FieldRef.field(Person::name).eq("grace");
                        boolean included = !read.query(Person.class)
                                .where(graceTrue.and(predicate)).list().isEmpty();
                        if (included) {
                            return "TRUE";
                        }
                        boolean negatedIncluded = !read.query(Person.class)
                                .where(graceTrue.and(Predicate.not(predicate))).list().isEmpty();
                        return negatedIncluded ? "FALSE" : "UNKNOWN";
                    }

                    private static void fullTextCustom() {
                        GuardTokenizer guard = new GuardTokenizer();
                        try (Database database = Database.builder(directory.resolveSibling(directory.getFileName() + "-ft"))
                                .tokenizer(guard)
                                .tokenizer(new CommaTokenizer())
                                .open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                tx.persist(new Person("ada", 30, "Java databases rock", true));
                                tx.persist(new Person("grace", null, null, false));
                                tx.persist(new Person("comma", 9, "java,coffee", true));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Person, String> bio = FieldRef.field(Person::bio);
                                print("basic.ftGuardJava", names(read.query(Person.class)
                                        .where(Predicate.fullText(bio, guard, "java")).list(), Person::name));
                                print("basic.ftGuardSawNull", guard.sawNull);
                                print("basic.ftCommaJava", names(read.query(Person.class)
                                        .where(Predicate.fullText(bio, new CommaTokenizer(), "java")).list(), Person::name));
                                print("basic.ftUnregistered", codeOf(() -> read.query(Person.class)
                                        .where(Predicate.fullText(bio, new UnregisteredTokenizer(), "java"))));
                            }
                        }
                    }

                    private static void binding() {
                        try (Database database = Database.open(directory)) {
                            Oid subOid;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(baseDefinition(), subDefinition(), valueBoxDefinition());
                                Sub sub = new Sub();
                                sub.setName("ada");
                                sub.setAge(30);
                                sub.setSecret("hidden");
                                subOid = tx.persist(sub);
                                Base base = new Base();
                                base.setName("base-only");
                                tx.persist(base);
                                ValueBox box = new ValueBox();
                                box.setValue("v1");
                                tx.persist(box);
                                tx.commit();
                            }
                            GETTER_CALLS.set(0);
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Sub, String> subName = FieldRef.field(Sub::getName);
                                List<Sub> found = read.query(Sub.class).where(subName.eq("ada")).list();
                                int callsAfterQuery = GETTER_CALLS.get();
                                print("binding.getterCallsAfterQuery", callsAfterQuery);
                                print("binding.inherited", found.size() + ":" + (found.isEmpty() ? "-" : found.get(0).getName()));
                                print("binding.derivedCode", codeOf(() -> read.query(Sub.class)
                                        .where(FieldRef.field(Sub::getLabel).eq("x"))));
                                print("binding.transientCode", codeOf(() -> read.query(Sub.class)
                                        .where(FieldRef.field(Sub::getSecret).eq("x"))));
                                print("binding.wrongOwnerCode", codeOf(() -> read.query(Base.class)
                                        .where((Predicate) FieldRef.field(Sub::getAge).eq(1))));
                                print("binding.unregisteredCode", codeOf(() -> read.query(Unregistered.class)));
                                print("binding.staticCode", codeOf(() -> FieldRef.field(Sub::displayName)));

                                FieldRef<Base, String> baseName = FieldRef.field(Base::getName);
                                print("binding.reusedOnSub", read.query(Sub.class).where(baseName.eq("ada")).list().size());
                                print("binding.reusedOnBase", read.query(Base.class).where(baseName.eq("base-only")).list().size());
                                print("binding.exactRootSubExcludesBase",
                                        read.query(Sub.class).where(baseName.eq("base-only")).list().size());
                                print("binding.exactRootBaseExcludesSub",
                                        read.query(Base.class).where(baseName.eq("ada")).list().size());

                                print("binding.genericDirect", read.query(ValueBox.class)
                                        .where(FieldRef.field(ValueBox::getValue).eq("v1")).list().size());
                                FieldRef<HasValue<String>, String> viaInterface = FieldRef.field(HasValue::getValue);
                                Predicate<? super ValueBox> genericPredicate = viaInterface.eq("v1");
                                print("binding.genericViaInterface",
                                        read.query(ValueBox.class).where(genericPredicate).list().size());
                            }
                        }
                    }

                    private static void overlay() {
                        Query<Item> beforePersist = null;
                        try (Database database = Database.open(directory)) {
                            Oid first;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(itemDefinition());
                                first = tx.persist(new Item("a", 1));
                                tx.persist(new Item("b", 2));
                                beforePersist = tx.query(Item.class)
                                        .where(FieldRef.field(Item::name).eq("c"));
                                print("overlay.stagedUncommitted", tx.query(Item.class)
                                        .where(FieldRef.field(Item::qty).gt(0)).list().size());
                                tx.persist(new Item("c", 3));
                                print("overlay.createdBeforePersist", beforePersist.list().size());
                                tx.delete(first);
                                print("overlay.afterStagedDelete", tx.query(Item.class)
                                        .where(FieldRef.field(Item::qty).gt(0)).list().size());
                                tx.rollback();
                            }
                        }
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("overlay.afterRollbackCode", codeOf(() -> read.query(Item.class)));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(itemDefinition());
                                tx.persist(new Item("x", 1));
                                tx.persist(new Item("y", 2));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("overlay.afterCommit", read.query(Item.class).list().size());
                            }
                        }
                    }

                    private static void types() {
                        UUID a = UUID.fromString("00000000-0000-0000-0000-000000000001");
                        UUID b = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
                        UUID c = UUID.fromString("80000000-0000-0000-0000-000000000000");
                        Instant t1 = Instant.parse("2024-01-01T00:00:00Z");
                        Instant t2 = Instant.parse("2024-06-01T00:00:00Z");
                        Instant t3 = Instant.parse("2025-01-01T00:00:00Z");
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(typedDefinition(), petDefinition(), ownerDefinition(),
                                        adaptedDefinition());
                                tx.persist(new Typed("r1", Color.BLUE, new BigDecimal("1.00"), a,
                                        new byte[] {1, 2}, 1.5f, t1, Optional.of("x"), List.of("a", "b")));
                                tx.persist(new Typed("r2", Color.RED, new BigDecimal("2.0"), b,
                                        new byte[] {1, 2, 0}, Float.NaN, t2, Optional.empty(), List.of("a")));
                                tx.persist(new Typed("r3", Color.GREEN, new BigDecimal("1.0"), c,
                                        new byte[] {1}, -0.0f, t3, Optional.of("x"), List.of()));
                                Pet pet = new Pet("rex");
                                tx.persist(pet);
                                tx.persist(new Owner("ada", pet));
                                tx.persist(new Adapted("hello"));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Typed, String> id = FieldRef.field(Typed::id);
                                print("types.enumEq", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::color).eq(Color.BLUE)).list()));
                                print("types.enumGt", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::color).gt(Color.BLUE)).list()));
                                print("types.decimalEqScale", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::amount).eq(new BigDecimal("1.0"))).list()));
                                print("types.uuidGt", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::token).gt(a)).list()));
                                print("types.blobEq", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::blob).eq(new byte[] {1, 2})).list()));
                                print("types.blobGt", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::blob).gt(new byte[] {1, 2})).list()));
                                print("types.floatEqNaN", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::ratio).eq(Float.NaN)).list()));
                                print("types.floatLtNaN", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::ratio).lt(Float.NaN)).list()));
                                print("types.floatGtNaN", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::ratio).gt(Float.NaN)).list()));
                                print("types.floatEqNegZero", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::ratio).eq(-0.0f)).list()));
                                print("types.floatEqPosZero", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::ratio).eq(0.0f)).list()));
                                print("types.instantGt", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::at).gt(t1)).list()));
                                print("types.optionalEq", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::nickname).eq(Optional.of("x"))).list()));
                                print("types.optionalEmpty", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::nickname).eq(Optional.empty())).list()));
                                print("types.listEq", ids(read.query(Typed.class)
                                        .where(FieldRef.field(Typed::tags).eq(List.of("a"))).list()));
                                print("types.listRangeCode", codeOf(() -> read.query(Typed.class)
                                        .where(FieldRef.field(Typed::tags).gt(List.of("a")))));
                                print("types.listSortCode", codeOf(() -> read.query(Typed.class)
                                        .orderBy(FieldRef.field(Typed::tags).asc())));
                                print("types.adaptedEq", read.query(Adapted.class)
                                        .where(FieldRef.field(Adapted::text).eq("hello")).list().size());

                                Pet loadedPet;
                                try (Session second = database.session(); ReadTransaction secondRead = second.read()) {
                                    List<Owner> owners = secondRead.query(Owner.class).list();
                                    loadedPet = owners.get(0).pet();
                                    print("types.refEqAttached", secondRead.query(Owner.class)
                                            .where(FieldRef.field(Owner::pet).eq(loadedPet)).list().size());
                                    print("types.refEqDetachedCode", codeOf(() -> secondRead.query(Owner.class)
                                            .where(FieldRef.field(Owner::pet).eq(new Pet("rex")))));
                                    print("types.refRangeCode", codeOf(() -> secondRead.query(Owner.class)
                                            .where(FieldRef.field(Owner::pet).gt(loadedPet))));
                                }
                            }
                        }
                    }

                    private static void sortPage() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition(), fragileDefinition());
                                tx.persist(new Person("n1", 30, null, true));
                                tx.persist(new Person("n2", null, null, true));
                                tx.persist(new Person("n3", 30, null, true));
                                tx.persist(new Person("n4", 10, null, true));
                                Fragile.armed = false;
                                tx.persist(new Fragile("ok"));
                                tx.persist(new Fragile("boom"));
                                tx.commit();
                            }
                            Fragile.armed = true;
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef<Person, Integer> age = FieldRef.field(Person::age);
                                FieldRef<Person, String> name = FieldRef.field(Person::name);
                                print("sortpage.ascAge", names(read.query(Person.class)
                                        .orderBy(age.asc()).list(), Person::name));
                                print("sortpage.descAge", names(read.query(Person.class)
                                        .orderBy(age.desc()).list(), Person::name));
                                print("sortpage.appendedKeys", names(read.query(Person.class)
                                        .orderBy(age.asc()).orderBy(name.desc()).list(), Person::name));
                                print("sortpage.offsetLimit", names(read.query(Person.class)
                                        .orderBy(age.asc()).offset(1).limit(2).list(), Person::name));
                                print("sortpage.offsetBeyond", read.query(Person.class)
                                        .orderBy(age.asc()).offset(99).list().size());
                                List<Person> zero = read.query(Person.class).limit(0).list();
                                print("sortpage.limitZero", zero.size() + ":" + isUnmodifiable(zero));
                                print("sortpage.negativeOffset", codeOf(() -> read.query(Person.class).offset(-1)));
                                print("sortpage.negativeLimit", codeOf(() -> read.query(Person.class).limit(-1)));

                                Fragile.CONSTRUCTIONS.set(0);
                                List<Fragile> okOnly = read.query(Fragile.class)
                                        .where(FieldRef.field(Fragile::name).eq("ok")).list();
                                print("sortpage.offPageBoomExcluded", okOnly.size() + ":" + okOnly.get(0).name());
                                print("sortpage.offPageConstructions", Fragile.CONSTRUCTIONS.get());
                                Fragile.CONSTRUCTIONS.set(0);
                                print("sortpage.limitZeroConstructions",
                                        read.query(Fragile.class).limit(0).list().size()
                                                + ":" + Fragile.CONSTRUCTIONS.get());
                                print("sortpage.boomOnPageCode", codeOf(() -> read.query(Fragile.class).list()));
                            } finally {
                                Fragile.armed = false;
                            }
                        }
                    }

                    private static void snapshot() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(snapV1Definition());
                                SnapV1 ada = new SnapV1();
                                ada.setName("ada");
                                ada.setScore(42L);
                                tx.persist(ada);
                                SnapV1 grace = new SnapV1();
                                grace.setName("grace");
                                grace.setScore(7L);
                                tx.persist(grace);
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction oldRead = session.read()) {
                                Query<SnapV1> bound = oldRead.query(SnapV1.class)
                                        .where(FieldRef.field(SnapV1::getName).eq("ada"));
                                try (Session writeSession = database.session();
                                        WriteTransaction tx = writeSession.write()) {
                                    SnapV1 alan = new SnapV1();
                                    alan.setName("alan");
                                    alan.setScore(3L);
                                    tx.persist(alan);
                                    tx.commit();
                                }
                                try (Session writeSession = database.session();
                                        WriteTransaction tx = writeSession.write()) {
                                    tx.schemas().register(snapV2Definition());
                                    tx.commit();
                                }
                                List<SnapV1> oldRows = bound.list();
                                print("snapshot.oldBoundClass", oldRows.get(0).getClass().getSimpleName());
                                print("snapshot.oldBoundName", oldRows.get(0).getName());
                                List<SnapV1> oldAll = oldRead.query(SnapV1.class)
                                        .where(FieldRef.field(SnapV1::getName).isNotNull()).list();
                                StringBuilder oldNames = new StringBuilder();
                                for (SnapV1 row : oldAll) {
                                    if (oldNames.length() > 0) {
                                        oldNames.append(',');
                                    }
                                    oldNames.append(row.getName());
                                }
                                print("snapshot.oldRows", oldNames);
                                print("snapshot.oldV2Code", codeOf(() -> oldRead.query(SnapV2.class)));
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                List<SnapV2> rows = read.query(SnapV2.class)
                                        .where(FieldRef.field(SnapV2::getTitle).eq("ada")).list();
                                print("snapshot.newClass", rows.get(0).getClass().getSimpleName());
                                print("snapshot.newTitle", rows.get(0).getTitle());
                                print("snapshot.newScore", rows.get(0).getScore());
                            }
                        }
                    }

                    // ---------- definitions & helpers ----------

                    public record Adapted(String text) {}

                    private static SchemaDefinition personDefinition() {
                        return SchemaDefinition.builder(Person.class)
                                .field(Person::name)
                                .field(Person::age)
                                .field(Person::bio)
                                .field(Person::active)
                                .build();
                    }

                    private static SchemaDefinition baseDefinition() {
                        return SchemaDefinition.builder(Base.class)
                                .field(field(Base.class, "name"), Base::getName)
                                .build();
                    }

                    private static SchemaDefinition subDefinition() {
                        return SchemaDefinition.builder(Sub.class)
                                .field(field(Sub.class, "age"), Sub::getAge)
                                .transientField(field(Sub.class, "secret"), Sub::getSecret)
                                .build();
                    }

                    private static SchemaDefinition valueBoxDefinition() {
                        return SchemaDefinition.builder(ValueBox.class)
                                .field(field(ValueBox.class, "value"), ValueBox::getValue)
                                .build();
                    }

                    private static SchemaDefinition itemDefinition() {
                        return SchemaDefinition.builder(Item.class)
                                .field(Item::name)
                                .field(Item::qty)
                                .build();
                    }

                    private static SchemaDefinition typedDefinition() {
                        return SchemaDefinition.builder(Typed.class)
                                .field(Typed::id)
                                .field(Typed::color)
                                .field(Typed::amount)
                                .field(Typed::token)
                                .field(Typed::blob)
                                .field(Typed::ratio)
                                .field(Typed::at)
                                .field(Typed::nickname)
                                .field(Typed::tags)
                                .build();
                    }

                    private static SchemaDefinition petDefinition() {
                        return SchemaDefinition.builder(Pet.class).field(Pet::name).build();
                    }

                    private static SchemaDefinition ownerDefinition() {
                        return SchemaDefinition.builder(Owner.class)
                                .field(Owner::name)
                                .field(Owner::pet)
                                .build();
                    }

                    private static SchemaDefinition adaptedDefinition() {
                        return SchemaDefinition.builder(Adapted.class)
                                .field(Adapted::text)
                                .adapter(Adapted::text, new IdentityStringAdapter())
                                .build();
                    }

                    private static SchemaDefinition fragileDefinition() {
                        return SchemaDefinition.builder(Fragile.class).field(Fragile::name).build();
                    }

                    private static SchemaDefinition snapV1Definition() {
                        return SchemaDefinition.builder(SnapV1.class)
                                .classId(ClassId.of(777))
                                .field(FieldId.of(1), field(SnapV1.class, "name"), SnapV1::getName)
                                .field(FieldId.of(2), field(SnapV1.class, "score"), SnapV1::getScore)
                                .build();
                    }

                    private static SchemaDefinition snapV2Definition() {
                        return SchemaDefinition.builder(SnapV2.class)
                                .classId(ClassId.of(777))
                                .field(FieldId.of(1), field(SnapV2.class, "title"), SnapV2::getTitle)
                                .field(FieldId.of(2), field(SnapV2.class, "score"), SnapV2::getScore)
                                .build();
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException failure) {
                            throw new IllegalStateException("Missing fixture field " + name, failure);
                        }
                    }

                    private static <T> String names(List<T> rows, java.util.function.Function<T, String> nameOf) {
                        StringBuilder joined = new StringBuilder();
                        for (T row : rows) {
                            if (joined.length() > 0) {
                                joined.append(',');
                            }
                            joined.append(nameOf.apply(row));
                        }
                        return joined.toString();
                    }

                    private static String ids(List<Typed> rows) {
                        return names(rows, Typed::id);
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

                    static List<String> unicodeTokens(String text) {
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
                        return tokens.stream().map(token -> token.toLowerCase(java.util.Locale.ROOT)).toList();
                    }

                    public static final class GuardTokenizer implements Tokenizer {
                        boolean sawNull;
                        @Override public TokenizerId id() { return TokenizerId.of("guard"); }
                        @Override public List<String> tokenize(String text) {
                            if (text == null) {
                                sawNull = true;
                                throw new IllegalArgumentException("null text");
                            }
                            return unicodeTokens(text);
                        }
                    }

                    public static final class CommaTokenizer implements Tokenizer {
                        @Override public TokenizerId id() { return TokenizerId.of("comma"); }
                        @Override public List<String> tokenize(String text) {
                            if (text == null) {
                                throw new IllegalArgumentException("null text");
                            }
                            List<String> tokens = new ArrayList<>();
                            for (String part : text.toLowerCase(java.util.Locale.ROOT).split(",")) {
                                String trimmed = part.trim();
                                if (!trimmed.isEmpty()) {
                                    tokens.add(trimmed);
                                }
                            }
                            return List.copyOf(tokens);
                        }
                    }

                    public static final class UnregisteredTokenizer implements Tokenizer {
                        @Override public TokenizerId id() { return TokenizerId.of("unregistered"); }
                        @Override public List<String> tokenize(String text) {
                            if (text == null) {
                                throw new IllegalArgumentException("null text");
                            }
                            return unicodeTokens(text);
                        }
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        Map<String, String> sources = new java.util.HashMap<>();
        sources.put("org/ozimdb/test/query/QueryMain.java", mainClass());
        return sources;
    }
}
