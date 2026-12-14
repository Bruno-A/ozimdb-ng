package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the schema-evolution engine fixture of ticket 16.
 *
 * <p>The fixture is a plain class-path consumer of the public API. Versioned
 * shapes of one persisted identity live side by side as distinct Java classes
 * bound to one explicit Class ID, so binaries compiled against the earlier and
 * later declarations can be exercised in one child JVM.</p>
 */
final class SchemaEvolutionFixtureSources {

    private SchemaEvolutionFixtureSources() {
    }

    static String personV1Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class PersonV1 {

                    private String name;
                    private int age;
                    private String legacy;

                    public PersonV1() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public int getAge() {
                        return age;
                    }

                    public void setAge(int age) {
                        this.age = age;
                    }

                    public String getLegacy() {
                        return legacy;
                    }

                    public void setLegacy(String legacy) {
                        this.legacy = legacy;
                    }
                }
                """;
    }

    static String personV2Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class PersonV2 {

                    private String name;
                    private long age;
                    private String nickname;

                    public PersonV2() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public long getAge() {
                        return age;
                    }

                    public void setAge(long age) {
                        this.age = age;
                    }

                    public String getNickname() {
                        return nickname;
                    }

                    public void setNickname(String nickname) {
                        this.nickname = nickname;
                    }
                }
                """;
    }

    static String personV3Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class PersonV3 {

                    private String name;
                    private long age;
                    private String nickname;
                    private String city;

                    public PersonV3() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public long getAge() {
                        return age;
                    }

                    public void setAge(long age) {
                        this.age = age;
                    }

                    public String getNickname() {
                        return nickname;
                    }

                    public void setNickname(String nickname) {
                        this.nickname = nickname;
                    }

                    public String getCity() {
                        return city;
                    }

                    public void setCity(String city) {
                        this.city = city;
                    }
                }
                """;
    }

    static String entryV1Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public record EntryV1(String label, int count) {
                }
                """;
    }

    static String entryV2Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public record EntryV2(String label, long count, String note) {
                }
                """;
    }

    static String personNamedClass() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class PersonNamed {

                    private String fullName;
                    private int age;
                    private String legacy;

                    public PersonNamed() {
                    }

                    public String getFullName() {
                        return fullName;
                    }

                    public void setFullName(String fullName) {
                        this.fullName = fullName;
                    }

                    public int getAge() {
                        return age;
                    }

                    public void setAge(int age) {
                        this.age = age;
                    }

                    public String getLegacy() {
                        return legacy;
                    }

                    public void setLegacy(String legacy) {
                        this.legacy = legacy;
                    }
                }
                """;
    }

    static String renamedPersonClass() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class RenamedPerson {

                    private String name;
                    private int age;
                    private String legacy;

                    public RenamedPerson() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public int getAge() {
                        return age;
                    }

                    public void setAge(int age) {
                        this.age = age;
                    }

                    public String getLegacy() {
                        return legacy;
                    }

                    public void setLegacy(String legacy) {
                        this.legacy = legacy;
                    }
                }
                """;
    }

    static String shadeV1Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public enum ShadeV1 { RED, GREEN }
                """;
    }

    static String shadeV2Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public enum ShadeV2 { RED, GREEN, BLUE }
                """;
    }

    static String shadeV3Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public enum ShadeV3 { CRIMSON, GREEN }
                """;
    }

    static String shadeV4Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public enum ShadeV4 { RED }
                """;
    }

    static String swatchV1Class() {
        return swatchClass("SwatchV1", "ShadeV1");
    }

    static String swatchV2Class() {
        return swatchClass("SwatchV2", "ShadeV2");
    }

    static String swatchV3Class() {
        return swatchClass("SwatchV3", "ShadeV3");
    }

    static String swatchV4Class() {
        return swatchClass("SwatchV4", "ShadeV4");
    }

    private static String swatchClass(String className, String shadeType) {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class %s {

                    private %s shade;

                    public %s() {
                    }

                    public %s getShade() {
                        return shade;
                    }

                    public void setShade(%s shade) {
                        this.shade = shade;
                    }
                }
                """.formatted(className, shadeType, className, shadeType, shadeType);
    }

    static String pathV1Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class PathV1 {

                    private long value;

                    public PathV1() {
                    }

                    public long getValue() {
                        return value;
                    }

                    public void setValue(long value) {
                        this.value = value;
                    }
                }
                """;
    }

    static String pathV2Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class PathV2 {

                    private int value;

                    public PathV2() {
                    }

                    public int getValue() {
                        return value;
                    }

                    public void setValue(int value) {
                        this.value = value;
                    }
                }
                """;
    }

    static String collV1Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                import java.util.List;

                public final class CollV1 {

                    private List<String> items;

                    public CollV1() {
                    }

                    public List<String> getItems() {
                        return items;
                    }

                    public void setItems(List<String> items) {
                        this.items = items;
                    }
                }
                """;
    }

    static String collV2Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                import java.util.Set;

                public final class CollV2 {

                    private Set<String> items;

                    public CollV2() {
                    }

                    public Set<String> getItems() {
                        return items;
                    }

                    public void setItems(Set<String> items) {
                        this.items = items;
                    }
                }
                """;
    }

    static String targetAClass() {
        return labelledClass("TargetA");
    }

    static String targetBClass() {
        return labelledClass("TargetB");
    }

    private static String labelledClass(String className) {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class %s {

                    private String label;

                    public %s() {
                    }

                    public String getLabel() {
                        return label;
                    }

                    public void setLabel(String label) {
                        this.label = label;
                    }
                }
                """.formatted(className, className);
    }

    static String refV1Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class RefV1 {

                    private TargetA link;

                    public RefV1() {
                    }

                    public TargetA getLink() {
                        return link;
                    }

                    public void setLink(TargetA link) {
                        this.link = link;
                    }
                }
                """;
    }

    static String refV2Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class RefV2 {

                    private TargetB link;

                    public RefV2() {
                    }

                    public TargetB getLink() {
                        return link;
                    }

                    public void setLink(TargetB link) {
                        this.link = link;
                    }
                }
                """;
    }

    static String amountClass() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class Amount {

                    private final String text;

                    public Amount(String text) {
                        this.text = text;
                    }

                    public String getText() {
                        return text;
                    }
                }
                """;
    }

    static String moneyV1Class() {
        return moneyClass("MoneyV1");
    }

    static String moneyV2Class() {
        return moneyClass("MoneyV2");
    }

    private static String moneyClass(String className) {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class %s {

                    private Amount amount;

                    public %s() {
                    }

                    public Amount getAmount() {
                        return amount;
                    }

                    public void setAmount(Amount amount) {
                        this.amount = amount;
                    }
                }
                """.formatted(className, className);
    }

    static String baseV1Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public abstract class BaseV1 {

                    private String name;

                    public BaseV1() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }
                }
                """;
    }

    static String childV1Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class ChildV1 extends BaseV1 {

                    private int extra;

                    public ChildV1() {
                    }

                    public int getExtra() {
                        return extra;
                    }

                    public void setExtra(int extra) {
                        this.extra = extra;
                    }
                }
                """;
    }

    static String childV2Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class ChildV2 {

                    private String name;
                    private int extra;

                    public ChildV2() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public int getExtra() {
                        return extra;
                    }

                    public void setExtra(int extra) {
                        this.extra = extra;
                    }
                }
                """;
    }

    static String swapV1Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class SwapV1 {

                    private String left;
                    private String right;

                    public SwapV1() {
                    }

                    public String getLeft() {
                        return left;
                    }

                    public void setLeft(String left) {
                        this.left = left;
                    }

                    public String getRight() {
                        return right;
                    }

                    public void setRight(String right) {
                        this.right = right;
                    }
                }
                """;
    }

    static String swapV2Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class SwapV2 {

                    private String left;
                    private String right;

                    public SwapV2() {
                    }

                    public String getLeft() {
                        return left;
                    }

                    public void setLeft(String left) {
                        this.left = left;
                    }

                    public String getRight() {
                        return right;
                    }

                    public void setRight(String right) {
                        this.right = right;
                    }
                }
                """;
    }

    static String baseV2Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public class BaseV2 {

                    private String name;
                    private int extra;

                    public BaseV2() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public int getExtra() {
                        return extra;
                    }

                    public void setExtra(int extra) {
                        this.extra = extra;
                    }
                }
                """;
    }

    static String childMoveV2Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class ChildMoveV2 extends BaseV2 {

                    public ChildMoveV2() {
                    }
                }
                """;
    }

    static String zeroV1Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class ZeroV1 {

                    private String name;

                    public ZeroV1() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }
                }
                """;
    }

    static String zeroV2Class() {
        return """
                package org.ozimdb.test.schemaevolution;

                public final class ZeroV2 {

                    private String name;
                    private String extra;

                    public ZeroV2() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public String getExtra() {
                        return extra;
                    }

                    public void setExtra(String extra) {
                        this.extra = extra;
                    }
                }
                """;
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.schemaevolution;

                import java.security.KeyPair;
                import java.security.KeyPairGenerator;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.query.FieldAccessor;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.FieldId;
                import org.ozim.db.api.schema.IRObject;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.MigrationPath;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.SchemaDescriptor;
                import org.ozim.db.api.schema.SchemaType;
                import org.ozim.db.api.schema.Upcaster;
                import org.ozim.db.api.schema.UpcasterId;

                public final class EvolutionMain {

                    private static final KeyId KEY_ID = KeyId.of("evolution-key");
                    private static final ClassId PERSON = ClassId.of(101);

                    private static java.nio.file.Path directory;
                    private static SchemaDefinition startupDefinition;
                    private static KeyPair keyPair;
                    private static final Map<String, String> options = new HashMap<>();

                    private EvolutionMain() {
                    }

                    public static void main(String[] args) {
                        directory = java.nio.file.Path.of(args[0]);
                        for (int index = 1; index < args.length; index++) {
                            int equals = args[index].indexOf('=');
                            if (equals > 0) {
                                options.put(args[index].substring(0, equals), args[index].substring(equals + 1));
                            }
                        }
                        print("mode.name", options.getOrDefault("mode", "NONE"));
                        String scenario = options.getOrDefault("scenario", "basic");
                        try {
                            switch (scenario) {
                                case "basic" -> basic();
                                case "snapshot" -> snapshot();
                                case "record" -> recordEvolution();
                                case "netfinal" -> netFinal();
                                case "fieldrename" -> fieldRename();
                                case "classrename" -> classRename();
                                case "enum" -> enumEvolution();
                                case "unsafe" -> unsafeChanges();
                                case "path" -> suppliedPath();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    private static void basic() {
                        Oid ada = evolveToV2AndRead();
                        moveAdaToLatestVersion(ada);
                        reopenAndRead(ada);
                    }

                    private static Oid evolveToV2AndRead() {
                        Oid[] oids = new Oid[2];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                print("basic.v1.classId",
                                        tx.schemas().register(personV1Definition()).classId(PersonV1.class));
                                PersonV1 ada = new PersonV1();
                                ada.setName("Ada");
                                ada.setAge(42);
                                ada.setLegacy("FORMER");
                                oids[0] = tx.persist(ada);
                                PersonV1 bob = new PersonV1();
                                bob.setName("Bob");
                                bob.setAge(7);
                                bob.setLegacy("OLD");
                                oids[1] = tx.persist(bob);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV2Definition());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("basic.currentVersion", read.schemas().currentVersion(PERSON));
                                print("basic.v1names", fieldNames(read.schemas().descriptor(PERSON, 1)));
                                SchemaDescriptor v2 = read.schemas().descriptor(PERSON, 2);
                                print("basic.v2names", fieldNames(v2));
                                print("basic.v2agetype", v2.fields().get(1).type());
                                PersonV2 loadedAda = read.get(oids[0], PersonV2.class);
                                print("basic.name", loadedAda.getName());
                                print("basic.age", loadedAda.getAge());
                                print("basic.nickname", String.valueOf(loadedAda.getNickname()));
                                PersonV2 loadedBob = read.get(oids[1], PersonV2.class);
                                print("basic.bob", loadedBob.getName() + "|" + loadedBob.getAge()
                                        + "|" + String.valueOf(loadedBob.getNickname()));
                            }
                        }
                        return oids[0];
                    }

                    private static void moveAdaToLatestVersion(Oid ada) {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV2Definition());
                                PersonV2 loaded = tx.get(ada, PersonV2.class);
                                loaded.setNickname("Countess");
                                tx.update(ada, loaded);
                                tx.commit();
                            }
                        }
                    }

                    private static void reopenAndRead(Oid ada) {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV2Definition());
                                PersonV2 loadedAda = tx.get(ada, PersonV2.class);
                                print("basic.reopened.name", loadedAda.getName());
                                print("basic.reopened.age", loadedAda.getAge());
                                print("basic.reopened.nickname", loadedAda.getNickname());
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("basic.reopened.currentVersion", read.schemas().currentVersion(PERSON));
                                print("basic.reopened.v1names", fieldNames(read.schemas().descriptor(PERSON, 1)));
                            }
                        }
                    }

                    private static void snapshot() {
                        Oid ada;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV1Definition());
                                PersonV1 person = new PersonV1();
                                person.setName("Ada");
                                person.setAge(42);
                                person.setLegacy("FORMER");
                                ada = tx.persist(person);
                                tx.commit();
                            }
                            try (Session readSession = database.session();
                                    ReadTransaction oldRead = readSession.read()) {
                                print("snapshot.old.version.before",
                                        oldRead.schemas().currentVersion(PERSON));
                                try (Session writeSession = database.session();
                                        WriteTransaction tx = writeSession.write()) {
                                    tx.schemas().register(personV2Definition());
                                    tx.commit();
                                }
                                print("snapshot.old.version",
                                        oldRead.schemas().currentVersion(PERSON));
                                PersonV1 oldLoaded = oldRead.get(ada, PersonV1.class);
                                print("snapshot.old.loaded", oldLoaded.getName() + "|" + oldLoaded.getAge()
                                        + "|" + oldLoaded.getLegacy());
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("snapshot.new.version", read.schemas().currentVersion(PERSON));
                                PersonV2 newLoaded = read.get(ada, PersonV2.class);
                                print("snapshot.new.loaded", newLoaded.getName() + "|" + newLoaded.getAge()
                                        + "|" + String.valueOf(newLoaded.getNickname()));
                            }
                        }
                    }

                    private static void recordEvolution() {
                        ClassId entryClass = ClassId.of(102);
                        Oid oid;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(entryV1Definition());
                                oid = tx.persist(new EntryV1("apples", 3));
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(entryV2Definition());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("record.currentVersion", read.schemas().currentVersion(entryClass));
                                print("record.v1names", fieldNames(read.schemas().descriptor(entryClass, 1)));
                                print("record.v2names", fieldNames(read.schemas().descriptor(entryClass, 2)));
                                EntryV2 loaded = read.get(oid, EntryV2.class);
                                print("record.loaded", loaded.label() + "|" + loaded.count()
                                        + "|" + String.valueOf(loaded.note()));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(entryV2Definition());
                                tx.update(oid, new EntryV2("apples", 3, "fresh"));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(entryV2Definition());
                                EntryV2 loaded = tx.get(oid, EntryV2.class);
                                print("record.reopened", loaded.label() + "|" + loaded.count()
                                        + "|" + loaded.note());
                                tx.rollback();
                            }
                        }
                    }

                    private static void netFinal() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV1Definition());
                                PersonV1 person = new PersonV1();
                                person.setName("Ada");
                                person.setAge(42);
                                person.setLegacy("FORMER");
                                tx.persist(person);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV2Definition());
                                tx.schemas().register(personV3Definition());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("netfinal.version", read.schemas().currentVersion(PERSON));
                                print("netfinal.v2names", fieldNames(read.schemas().descriptor(PERSON, 2)));
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV2Definition());
                                tx.schemas().register(personV3Definition());
                                try {
                                    tx.commit();
                                    print("netfinal.revert", "committed");
                                } catch (org.ozim.db.api.exception.OzimdbException failure) {
                                    print("netfinal.revert", failure.code().name());
                                }
                            }
                        }
                    }

                    private static void fieldRename() {
                        Oid ada;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV1Definition());
                                PersonV1 person = new PersonV1();
                                person.setName("Ada");
                                person.setAge(42);
                                person.setLegacy("FORMER");
                                ada = tx.persist(person);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personNamedDefinition());
                                PersonNamed bob = new PersonNamed();
                                bob.setFullName("Bob");
                                bob.setAge(7);
                                bob.setLegacy("OLD");
                                tx.persist(bob);
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("fieldrename.version", read.schemas().currentVersion(PERSON));
                                print("fieldrename.names", fieldNames(read.schemas().descriptor(PERSON, 1)));
                                PersonNamed loaded = read.get(ada, PersonNamed.class);
                                print("fieldrename.loaded", loaded.getFullName() + "|" + loaded.getAge()
                                        + "|" + loaded.getLegacy());
                            }
                        }
                        startupDefinition = personNamedDefinition();
                        try (Database database = open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                PersonNamed loaded = read.get(ada, PersonNamed.class);
                                print("fieldrename.startup", loaded.getFullName() + "|" + loaded.getAge()
                                        + "|" + loaded.getLegacy());
                            }
                        }
                    }

                    private static void classRename() {
                        Oid ada;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personV1Definition());
                                PersonV1 person = new PersonV1();
                                person.setName("Ada");
                                person.setAge(42);
                                person.setLegacy("FORMER");
                                ada = tx.persist(person);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(renamedPersonDefinition());
                                RenamedPerson bob = new RenamedPerson();
                                bob.setName("Bob");
                                bob.setAge(7);
                                bob.setLegacy("OLD");
                                tx.persist(bob);
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("classrename.version", read.schemas().currentVersion(PERSON));
                                print("classrename.descriptorName",
                                        read.schemas().descriptor(PERSON, 1).javaBinaryName());
                                RenamedPerson loaded = read.get(ada, RenamedPerson.class);
                                print("classrename.loaded", loaded.getName() + "|" + loaded.getAge()
                                        + "|" + loaded.getLegacy());
                            }
                        }
                        startupDefinition = renamedPersonDefinition();
                        try (Database database = open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("classrename.startup.classId",
                                        read.schemas().classId(RenamedPerson.class));
                                RenamedPerson loaded = read.get(ada, RenamedPerson.class);
                                print("classrename.startup", loaded.getName() + "|" + loaded.getAge()
                                        + "|" + loaded.getLegacy());
                            }
                        }
                        startupDefinition = renamedPersonDefinitionNoId();
                        try (Database database = open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("classrename.byname.classId",
                                        read.schemas().classId(RenamedPerson.class));
                                RenamedPerson loaded = read.get(ada, RenamedPerson.class);
                                print("classrename.byname", loaded.getName() + "|" + loaded.getAge()
                                        + "|" + loaded.getLegacy());
                            }
                        }
                    }

                    private static void enumEvolution() {
                        ClassId swatchClass = ClassId.of(103);
                        Oid oid;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(swatchV1Definition());
                                SwatchV1 swatch = new SwatchV1();
                                swatch.setShade(ShadeV1.GREEN);
                                oid = tx.persist(swatch);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(swatchV2Definition());
                                SwatchV2 fresh = new SwatchV2();
                                fresh.setShade(ShadeV2.BLUE);
                                tx.persist(fresh);
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("enum.version", read.schemas().currentVersion(swatchClass));
                                print("enum.v1names", enumNames(read.schemas().descriptor(swatchClass, 1)));
                                print("enum.v2names", enumNames(read.schemas().descriptor(swatchClass, 2)));
                                print("enum.loaded", read.get(oid, SwatchV2.class).getShade());
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("enum.renameError", () -> tx.schemas().register(swatchV3Definition()));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("enum.removalError", () -> tx.schemas().register(swatchV4Definition()));
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("enum.versionAfter", read.schemas().currentVersion(swatchClass));
                                print("enum.stillReadable", read.get(oid, SwatchV2.class).getShade());
                            }
                        }
                    }

                    private static void unsafeChanges() {
                        try (Database database = open()) {
                            registerOnly(database, pathV1Definition(), collV1Definition(),
                                    targetADefinition(), targetBDefinition(), refV1Definition(),
                                    moneyV1Definition(), baseV1Definition(), childV1Definition(),
                                    swapV1Definition());
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("unsafe.narrowing", () -> tx.schemas().register(pathV2Definition()));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("unsafe.collectionKind", () -> tx.schemas().register(collV2Definition()));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("unsafe.referenceTarget", () -> tx.schemas().register(refV2Definition()));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("unsafe.adapterVersion", () -> tx.schemas().register(moneyV2Definition()));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("unsafe.hierarchy", () -> tx.schemas().register(childV2Definition()));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("unsafe.identitySwap", () -> tx.schemas().register(swapV2Definition()));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("unsafe.hierarchyMove",
                                        () -> tx.schemas().register(baseV2Definition(), childMoveDefinition()));
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("unsafe.pathVersion", read.schemas().currentVersion(ClassId.of(301)));
                                print("unsafe.collVersion", read.schemas().currentVersion(ClassId.of(202)));
                                print("unsafe.refVersion", read.schemas().currentVersion(ClassId.of(203)));
                                print("unsafe.moneyVersion", read.schemas().currentVersion(ClassId.of(206)));
                                print("unsafe.childVersion", read.schemas().currentVersion(ClassId.of(207)));
                                print("unsafe.baseVersion", read.schemas().currentVersion(ClassId.of(209)));
                            }
                        }
                    }

                    private static void suppliedPath() {
                        ClassId pathClass = ClassId.of(301);
                        Oid oid;
                        Oid fresh;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pathV1Definition());
                                PathV1 stored = new PathV1();
                                stored.setValue(9L);
                                oid = tx.persist(stored);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pathV2WithPathDefinition());
                                PathV2 freshV2 = new PathV2();
                                freshV2.setValue(5);
                                fresh = tx.persist(freshV2);
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("path.version", read.schemas().currentVersion(pathClass));
                                print("path.freshValue", read.get(fresh, PathV2.class).getValue());
                                print("path.migratedValue", read.get(oid, PathV2.class).getValue());
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pathV2WithPathDefinition());
                                print("path.resuppliedValue", tx.get(oid, PathV2.class).getValue());
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pathV2Definition());
                                expect("path.reopenedError", () -> tx.get(oid, PathV2.class));
                                tx.rollback();
                            }
                        }
                        startupDefinition = pathV2WithPathDefinition();
                        try (Database database = open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("path.startupValue", read.get(oid, PathV2.class).getValue());
                            }
                        }
                        startupDefinition = null;
                        zeroStepPath();
                    }

                    private static void zeroStepPath() {
                        Oid oid;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(zeroV1Definition());
                                ZeroV1 stored = new ZeroV1();
                                stored.setName("zero");
                                oid = tx.persist(stored);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(zeroV2Definition());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("zero.version", read.schemas().currentVersion(ClassId.of(302)));
                                ZeroV2 loaded = read.get(oid, ZeroV2.class);
                                print("zero.loaded", loaded.getName() + "|"
                                        + String.valueOf(loaded.getExtra()));
                            }
                        }
                    }

                    private static void registerOnly(Database database, SchemaDefinition... definitions) {
                        try (Session session = database.session(); WriteTransaction tx = session.write()) {
                            tx.schemas().register(definitions);
                            tx.commit();
                        }
                    }

                    private static SchemaDefinition personV1Definition() {
                        return SchemaDefinition.builder(PersonV1.class)
                                .classId(PERSON)
                                .field(field(PersonV1.class, "name"), PersonV1::getName)
                                .field(field(PersonV1.class, "age"), PersonV1::getAge)
                                .field(field(PersonV1.class, "legacy"), PersonV1::getLegacy)
                                .build();
                    }

                    private static SchemaDefinition personV2Definition() {
                        FieldAccessor<PersonV2, String> name = PersonV2::getName;
                        FieldAccessor<PersonV2, Long> age = PersonV2::getAge;
                        return SchemaDefinition.builder(PersonV2.class)
                                .classId(PERSON)
                                .field(FieldId.of(1), field(PersonV2.class, "name"), name)
                                .field(FieldId.of(2), field(PersonV2.class, "age"), age)
                                .field(field(PersonV2.class, "nickname"), PersonV2::getNickname)
                                .build();
                    }

                    private static SchemaDefinition personV3Definition() {
                        return SchemaDefinition.builder(PersonV3.class)
                                .classId(PERSON)
                                .field(FieldId.of(1), field(PersonV3.class, "name"), PersonV3::getName)
                                .field(FieldId.of(2), field(PersonV3.class, "age"), PersonV3::getAge)
                                .field(field(PersonV3.class, "nickname"), PersonV3::getNickname)
                                .field(field(PersonV3.class, "city"), PersonV3::getCity)
                                .build();
                    }

                    private static SchemaDefinition entryV1Definition() {
                        return SchemaDefinition.builder(EntryV1.class)
                                .classId(ClassId.of(102))
                                .field(EntryV1::label)
                                .field(EntryV1::count)
                                .build();
                    }

                    private static SchemaDefinition entryV2Definition() {
                        return SchemaDefinition.builder(EntryV2.class)
                                .classId(ClassId.of(102))
                                .field(FieldId.of(1), EntryV2::label)
                                .field(FieldId.of(2), EntryV2::count)
                                .field(EntryV2::note)
                                .build();
                    }

                    private static SchemaDefinition personNamedDefinition() {
                        return SchemaDefinition.builder(PersonNamed.class)
                                .classId(PERSON)
                                .rename(FieldId.of(1), field(PersonNamed.class, "fullName"),
                                        PersonNamed::getFullName)
                                .field(field(PersonNamed.class, "age"), PersonNamed::getAge)
                                .field(field(PersonNamed.class, "legacy"), PersonNamed::getLegacy)
                                .build();
                        }

                    private static SchemaDefinition renamedPersonDefinition() {
                        return renamedPersonDefinition(true);
                    }

                    private static SchemaDefinition renamedPersonDefinitionNoId() {
                        return renamedPersonDefinition(false);
                    }

                    private static SchemaDefinition renamedPersonDefinition(boolean explicitId) {
                        SchemaDefinition.Builder<RenamedPerson> builder =
                                SchemaDefinition.builder(RenamedPerson.class);
                        if (explicitId) {
                            builder = builder.classId(PERSON);
                        }
                        return builder
                                .field(field(RenamedPerson.class, "name"), RenamedPerson::getName)
                                .field(field(RenamedPerson.class, "age"), RenamedPerson::getAge)
                                .field(field(RenamedPerson.class, "legacy"), RenamedPerson::getLegacy)
                                .build();
                    }

                    private static SchemaDefinition swatchV1Definition() {
                        return SchemaDefinition.builder(SwatchV1.class)
                                .classId(ClassId.of(103))
                                .field(field(SwatchV1.class, "shade"), SwatchV1::getShade)
                                .build();
                    }

                    private static SchemaDefinition swatchV2Definition() {
                        return SchemaDefinition.builder(SwatchV2.class)
                                .classId(ClassId.of(103))
                                .field(field(SwatchV2.class, "shade"), SwatchV2::getShade)
                                .build();
                    }

                    private static SchemaDefinition swatchV3Definition() {
                        return SchemaDefinition.builder(SwatchV3.class)
                                .classId(ClassId.of(103))
                                .field(field(SwatchV3.class, "shade"), SwatchV3::getShade)
                                .build();
                    }

                    private static SchemaDefinition swatchV4Definition() {
                        return SchemaDefinition.builder(SwatchV4.class)
                                .classId(ClassId.of(103))
                                .field(field(SwatchV4.class, "shade"), SwatchV4::getShade)
                                .build();
                    }

                    private static SchemaDefinition pathV1Definition() {
                        return SchemaDefinition.builder(PathV1.class)
                                .classId(ClassId.of(301))
                                .field(field(PathV1.class, "value"), PathV1::getValue)
                                .build();
                    }

                    private static SchemaDefinition pathV2Definition() {
                        return SchemaDefinition.builder(PathV2.class)
                                .classId(ClassId.of(301))
                                .field(field(PathV2.class, "value"), PathV2::getValue)
                                .build();
                    }

                    private static SchemaDefinition pathV2WithPathDefinition() {
                        MigrationPath path = MigrationPath.builder(ClassId.of(301), 1, 2)
                                .step(new NarrowUpcaster(ClassId.of(301)))
                                .build();
                        return SchemaDefinition.builder(PathV2.class)
                                .classId(ClassId.of(301))
                                .field(field(PathV2.class, "value"), PathV2::getValue)
                                .migration(path)
                                .build();
                    }

                    private static SchemaDefinition collV1Definition() {
                        return SchemaDefinition.builder(CollV1.class)
                                .classId(ClassId.of(202))
                                .field(field(CollV1.class, "items"), CollV1::getItems)
                                .build();
                    }

                    private static SchemaDefinition collV2Definition() {
                        return SchemaDefinition.builder(CollV2.class)
                                .classId(ClassId.of(202))
                                .field(field(CollV2.class, "items"), CollV2::getItems)
                                .build();
                    }

                    private static SchemaDefinition targetADefinition() {
                        return SchemaDefinition.builder(TargetA.class)
                                .classId(ClassId.of(204))
                                .field(field(TargetA.class, "label"), TargetA::getLabel)
                                .build();
                    }

                    private static SchemaDefinition targetBDefinition() {
                        return SchemaDefinition.builder(TargetB.class)
                                .classId(ClassId.of(205))
                                .field(field(TargetB.class, "label"), TargetB::getLabel)
                                .build();
                    }

                    private static SchemaDefinition refV1Definition() {
                        return SchemaDefinition.builder(RefV1.class)
                                .classId(ClassId.of(203))
                                .field(field(RefV1.class, "link"), RefV1::getLink)
                                .build();
                    }

                    private static SchemaDefinition refV2Definition() {
                        return SchemaDefinition.builder(RefV2.class)
                                .classId(ClassId.of(203))
                                .field(field(RefV2.class, "link"), RefV2::getLink)
                                .build();
                    }

                    private static SchemaDefinition moneyV1Definition() {
                        FieldAccessor<MoneyV1, Amount> amount = MoneyV1::getAmount;
                        return SchemaDefinition.builder(MoneyV1.class)
                                .classId(ClassId.of(206))
                                .field(field(MoneyV1.class, "amount"), amount)
                                .adapter(amount, new MoneyAdapter(1))
                                .build();
                    }

                    private static SchemaDefinition moneyV2Definition() {
                        FieldAccessor<MoneyV2, Amount> amount = MoneyV2::getAmount;
                        return SchemaDefinition.builder(MoneyV2.class)
                                .classId(ClassId.of(206))
                                .field(field(MoneyV2.class, "amount"), amount)
                                .adapter(amount, new MoneyAdapter(2))
                                .build();
                    }

                    private static SchemaDefinition baseV1Definition() {
                        return SchemaDefinition.builder(BaseV1.class)
                                .classId(ClassId.of(209))
                                .field(field(BaseV1.class, "name"), BaseV1::getName)
                                .build();
                    }

                    private static SchemaDefinition childV1Definition() {
                        return SchemaDefinition.builder(ChildV1.class)
                                .classId(ClassId.of(207))
                                .field(field(ChildV1.class, "extra"), ChildV1::getExtra)
                                .build();
                    }

                    private static SchemaDefinition childV2Definition() {
                        return SchemaDefinition.builder(ChildV2.class)
                                .classId(ClassId.of(207))
                                .field(field(ChildV2.class, "name"), ChildV2::getName)
                                .field(field(ChildV2.class, "extra"), ChildV2::getExtra)
                                .build();
                    }

                    private static SchemaDefinition swapV1Definition() {
                        return SchemaDefinition.builder(SwapV1.class)
                                .classId(ClassId.of(303))
                                .field(field(SwapV1.class, "left"), SwapV1::getLeft)
                                .field(field(SwapV1.class, "right"), SwapV1::getRight)
                                .build();
                    }

                    private static SchemaDefinition swapV2Definition() {
                        return SchemaDefinition.builder(SwapV2.class)
                                .classId(ClassId.of(303))
                                .field(FieldId.of(2), field(SwapV2.class, "left"), SwapV2::getLeft)
                                .field(FieldId.of(1), field(SwapV2.class, "right"), SwapV2::getRight)
                                .build();
                    }

                    private static SchemaDefinition baseV2Definition() {
                        return SchemaDefinition.builder(BaseV2.class)
                                .classId(ClassId.of(209))
                                .field(field(BaseV2.class, "name"), BaseV2::getName)
                                .field(field(BaseV2.class, "extra"), BaseV2::getExtra)
                                .build();
                    }

                    private static SchemaDefinition childMoveDefinition() {
                        return SchemaDefinition.builder(ChildMoveV2.class)
                                .classId(ClassId.of(207))
                                .build();
                    }

                    private static SchemaDefinition zeroV1Definition() {
                        return SchemaDefinition.builder(ZeroV1.class)
                                .classId(ClassId.of(302))
                                .field(field(ZeroV1.class, "name"), ZeroV1::getName)
                                .build();
                    }

                    private static SchemaDefinition zeroV2Definition() {
                        MigrationPath zeroStep = MigrationPath.builder(ClassId.of(302), 1, 2).build();
                        return SchemaDefinition.builder(ZeroV2.class)
                                .classId(ClassId.of(302))
                                .field(field(ZeroV2.class, "name"), ZeroV2::getName)
                                .field(field(ZeroV2.class, "extra"), ZeroV2::getExtra)
                                .migration(zeroStep)
                                .build();
                    }

                    private static String enumNames(SchemaDescriptor descriptor) {
                        return String.join(",", descriptor.fields().get(0).enumNames());
                    }

                    private static void expect(String key, Runnable action) {
                        try {
                            action.run();
                            print(key, "none");
                        } catch (OzimdbException exception) {
                            print(key, exception.code());
                        }
                    }

                    public static final class MoneyAdapter implements TypeAdapter<Amount> {

                        private final int version;

                        public MoneyAdapter(int version) {
                            this.version = version;
                        }

                        @Override
                        public AdapterId id() {
                            return AdapterId.of("evo-money");
                        }

                        @Override
                        public int version() {
                            return version;
                        }

                        @Override
                        public SchemaType schemaType() {
                            return SchemaType.SimpleType.STRING;
                        }

                        @Override
                        public IRValue encode(Amount value) {
                            return new IRValue.StringValue(value.getText());
                        }

                        @Override
                        public Amount decode(IRValue value) {
                            return new Amount(((IRValue.StringValue) value).value());
                        }
                    }

                    public static final class NarrowUpcaster implements Upcaster {

                        private final ClassId classId;

                        public NarrowUpcaster(ClassId classId) {
                            this.classId = classId;
                        }

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("narrow-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return classId;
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
                            IRValue raw = source.fields().get(FieldId.of(1));
                            long value = ((IRValue.IntegralValue) raw).value();
                            return new IRObject(source.classId(), 2, Map.of(
                                    FieldId.of(1),
                                    new IRValue.IntegralValue(IRValue.IntegralWidth.INT, (int) value)));
                        }
                    }

                    private static String fieldNames(SchemaDescriptor descriptor) {
                        StringBuilder names = new StringBuilder();
                        descriptor.fields().forEach(field -> {
                            if (names.length() > 0) {
                                names.append(',');
                            }
                            names.append(field.name());
                        });
                        return names.toString();
                    }

                    private static java.lang.reflect.Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException exception) {
                            throw new IllegalStateException("Missing fixture field " + name, exception);
                        }
                    }

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }

                    private static Database open() {
                        return configuredBuilder().open();
                    }

                    private static DatabaseBuilder configuredBuilder() {
                        DatabaseBuilder builder = Database.builder(directory);
                        if (startupDefinition != null) {
                            builder = builder.schema(startupDefinition);
                        }
                        IntegrityMode mode = IntegrityMode.valueOf(options.getOrDefault("mode", "NONE"));
                        if (mode == IntegrityMode.NONE) {
                            return builder;
                        }
                        IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            if (keyPair == null) {
                                try {
                                    keyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
                                } catch (Exception exception) {
                                    throw new IllegalStateException("Ed25519 is unavailable", exception);
                                }
                            }
                            SigningKey signing = new SigningKey(KEY_ID, keyPair.getPrivate(), keyPair.getPublic());
                            VerificationKey verification = new VerificationKey(KEY_ID, keyPair.getPublic());
                            integrity = integrity.signer(() -> signing).verifier(() -> List.of(verification));
                        }
                        return builder.integrity(integrity.build());
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        Map<String, String> sources = new java.util.HashMap<>();
        sources.put("org/ozimdb/test/schemaevolution/PersonV1.java", personV1Class());
        sources.put("org/ozimdb/test/schemaevolution/PersonV2.java", personV2Class());
        sources.put("org/ozimdb/test/schemaevolution/PersonV3.java", personV3Class());
        sources.put("org/ozimdb/test/schemaevolution/EntryV1.java", entryV1Class());
        sources.put("org/ozimdb/test/schemaevolution/EntryV2.java", entryV2Class());
        sources.put("org/ozimdb/test/schemaevolution/PersonNamed.java", personNamedClass());
        sources.put("org/ozimdb/test/schemaevolution/RenamedPerson.java", renamedPersonClass());
        sources.put("org/ozimdb/test/schemaevolution/ShadeV1.java", shadeV1Class());
        sources.put("org/ozimdb/test/schemaevolution/ShadeV2.java", shadeV2Class());
        sources.put("org/ozimdb/test/schemaevolution/ShadeV3.java", shadeV3Class());
        sources.put("org/ozimdb/test/schemaevolution/ShadeV4.java", shadeV4Class());
        sources.put("org/ozimdb/test/schemaevolution/SwatchV1.java", swatchV1Class());
        sources.put("org/ozimdb/test/schemaevolution/SwatchV2.java", swatchV2Class());
        sources.put("org/ozimdb/test/schemaevolution/SwatchV3.java", swatchV3Class());
        sources.put("org/ozimdb/test/schemaevolution/SwatchV4.java", swatchV4Class());
        sources.put("org/ozimdb/test/schemaevolution/PathV1.java", pathV1Class());
        sources.put("org/ozimdb/test/schemaevolution/PathV2.java", pathV2Class());
        sources.put("org/ozimdb/test/schemaevolution/CollV1.java", collV1Class());
        sources.put("org/ozimdb/test/schemaevolution/CollV2.java", collV2Class());
        sources.put("org/ozimdb/test/schemaevolution/TargetA.java", targetAClass());
        sources.put("org/ozimdb/test/schemaevolution/TargetB.java", targetBClass());
        sources.put("org/ozimdb/test/schemaevolution/RefV1.java", refV1Class());
        sources.put("org/ozimdb/test/schemaevolution/RefV2.java", refV2Class());
        sources.put("org/ozimdb/test/schemaevolution/Amount.java", amountClass());
        sources.put("org/ozimdb/test/schemaevolution/MoneyV1.java", moneyV1Class());
        sources.put("org/ozimdb/test/schemaevolution/MoneyV2.java", moneyV2Class());
        sources.put("org/ozimdb/test/schemaevolution/BaseV1.java", baseV1Class());
        sources.put("org/ozimdb/test/schemaevolution/ChildV1.java", childV1Class());
        sources.put("org/ozimdb/test/schemaevolution/ChildV2.java", childV2Class());
        sources.put("org/ozimdb/test/schemaevolution/SwapV1.java", swapV1Class());
        sources.put("org/ozimdb/test/schemaevolution/SwapV2.java", swapV2Class());
        sources.put("org/ozimdb/test/schemaevolution/BaseV2.java", baseV2Class());
        sources.put("org/ozimdb/test/schemaevolution/ChildMoveV2.java", childMoveV2Class());
        sources.put("org/ozimdb/test/schemaevolution/ZeroV1.java", zeroV1Class());
        sources.put("org/ozimdb/test/schemaevolution/ZeroV2.java", zeroV2Class());
        sources.put("org/ozimdb/test/schemaevolution/EvolutionMain.java", mainClass());
        return sources;
    }
}
