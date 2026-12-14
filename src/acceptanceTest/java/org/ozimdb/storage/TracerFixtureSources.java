package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the real-engine scalar graph tracer fixture.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It registers
 * scalar POJOs, persists, reads, updates, deletes, commits, reopens, and observes
 * the same durable state without naming any internal engine type.</p>
 */
final class TracerFixtureSources {

    private TracerFixtureSources() {
    }

    static String personClass() {
        return """
                package org.ozimdb.test.tracer;

                public final class Person {

                    private String name;
                    private int age;
                    private Long score;

                    public Person() {
                    }

                    public Person(String name, int age, Long score) {
                        this.name = name;
                        this.age = age;
                        this.score = score;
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

                    public Long getScore() {
                        return score;
                    }

                    public void setScore(Long score) {
                        this.score = score;
                    }
                }
                """;
    }

    static String addressClass() {
        return """
                package org.ozimdb.test.tracer;

                public final class Address {

                    private String city;

                    public Address() {
                    }

                    public Address(String city) {
                        this.city = city;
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

    static String confidentialClass() {
        return """
                package org.ozimdb.test.tracer;

                import org.ozim.db.api.schema.Transient;

                public final class Confidential {

                    private String visible;
                    private transient String transientByKeyword;
                    @Transient
                    private String transientByAnnotation;

                    public Confidential() {
                    }

                    public String getVisible() {
                        return visible;
                    }

                    public void setVisible(String visible) {
                        this.visible = visible;
                    }

                    public String getTransientByKeyword() {
                        return transientByKeyword;
                    }

                    public void setTransientByKeyword(String value) {
                        this.transientByKeyword = value;
                    }

                    public String getTransientByAnnotation() {
                        return transientByAnnotation;
                    }

                    public void setTransientByAnnotation(String value) {
                        this.transientByAnnotation = value;
                    }
                }
                """;
    }

    static String boomClass() {
        return """
                package org.ozimdb.test.tracer;

                public final class Boom {

                    private String value;

                    public Boom() {
                    }

                    public String getValue() {
                        throw new IllegalStateException("boom");
                    }

                    public void setValue(String value) {
                        this.value = value;
                    }
                }
                """;
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.tracer;

                import java.lang.reflect.Field;
                import java.nio.file.Files;
                import java.nio.file.Path;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
                import java.util.stream.Stream;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.SchemaRegistration;
                import java.security.KeyPair;
                import java.security.KeyPairGenerator;

                public final class TracerMain {

                    private static final KeyId KEY_ID = KeyId.of("tracer-key");

                    private static Path directory;
                    private static KeyPair keyPair;
                    private static final Map<String, String> options = new HashMap<>();

                    private TracerMain() {
                    }

                    public static void main(String[] args) {
                        directory = Path.of(args[0]);
                        for (int index = 1; index < args.length; index++) {
                            int equals = args[index].indexOf('=');
                            if (equals > 0) {
                                options.put(args[index].substring(0, equals), args[index].substring(equals + 1));
                            }
                        }
                        print("mode.name", options.getOrDefault("mode", "NONE"));
                        String scenario = options.getOrDefault("scenario", "lifecycle");
                        try {
                            switch (scenario) {
                                case "lifecycle" -> lifecycle();
                                case "rollback" -> rollback();
                                case "attached" -> attached();
                                case "errors" -> errors();
                                case "multi" -> multi();
                                case "chained" -> chained();
                                case "highwater" -> highwater();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    private static void lifecycle() {
                        Oid[] person = new Oid[1];
                        Oid[] address = new Oid[1];
                        ClassId[] personClass = new ClassId[1];
                        ClassId[] addressClass = new ClassId[1];
                        TransactionIdHolder transaction = new TransactionIdHolder();
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                SchemaRegistration registration =
                                        tx.schemas().register(personDefinition(), addressDefinition());
                                personClass[0] = registration.classId(Person.class);
                                addressClass[0] = registration.classId(Address.class);
                                person[0] = tx.persist(new Person("Ada", 41, null));
                                address[0] = tx.persist(new Address("Paris"));
                                transaction.value = tx.id().toString();
                                tx.commit();
                            }
                            print("write.person.oid", person[0]);
                            print("write.address.oid", address[0]);
                            print("write.person.classId", personClass[0]);
                            print("write.address.classId", addressClass[0]);
                            print("write.tx", transaction.value);
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("read.person", describe(read.get(person[0], Person.class)));
                                print("read.address", read.get(address[0], Address.class).getCity());
                                print("read.snapshot", read.snapshotTransactionId());
                                print("read.classes", read.schemas().classes().size());
                                print("read.person.version", read.schemas().currentVersion(personClass[0]));
                                print("read.person.descriptor",
                                        read.schemas().descriptor(personClass[0], 1).schemaVersion());
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                SchemaRegistration registration =
                                        tx.schemas().register(personDefinition(), addressDefinition());
                                print("reopen.person.classId", registration.classId(Person.class));
                                print("reopen.address.classId", registration.classId(Address.class));
                                print("reopen.person", describe(tx.get(person[0], Person.class)));
                                print("reopen.address", tx.get(address[0], Address.class).getCity());
                                tx.update(person[0], new Person("Ada Lovelace", 42, 100L));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition(), addressDefinition());
                                print("updated.person", describe(tx.get(person[0], Person.class)));
                                tx.delete(address[0]);
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                SchemaRegistration registration =
                                        tx.schemas().register(personDefinition(), addressDefinition());
                                print("final.classId", registration.classId(Person.class));
                                print("final.person", describe(tx.get(person[0], Person.class)));
                                try {
                                    tx.get(address[0], Address.class);
                                    print("final.address", "present");
                                } catch (OzimdbException exception) {
                                    print("final.address", exception.code());
                                }
                                try {
                                    tx.get(person[0], Address.class);
                                    print("final.mismatch", "none");
                                } catch (OzimdbException exception) {
                                    print("final.mismatch", exception.code());
                                }
                                tx.rollback();
                            }
                        }
                    }

                    private static void rollback() {
                        Oid[] oid = new Oid[1];
                        ClassId[] firstClassId = new ClassId[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                firstClassId[0] = tx.schemas().register(personDefinition()).classId(Person.class);
                                oid[0] = tx.persist(new Person("Ghost", 7, null));
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("rollback.catalog.size", read.schemas().classes().size());
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                ClassId secondClassId =
                                        tx.schemas().register(personDefinition()).classId(Person.class);
                                print("rollback.classId.reused", firstClassId[0].equals(secondClassId));
                                try {
                                    tx.get(oid[0], Person.class);
                                    print("rollback.visible", "yes");
                                } catch (OzimdbException exception) {
                                    print("rollback.visible", exception.code());
                                }
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("rollback.reopen.catalog.size", read.schemas().classes().size());
                            }
                            try (Session session = database.session()) {
                                WriteTransaction tx = session.write();
                                tx.schemas().register(personDefinition());
                                Oid closed = tx.persist(new Person("ClosedGhost", 8, null));
                                print("close.oid", closed);
                                tx.close();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("close.catalog.size", read.schemas().classes().size());
                            }
                        }
                    }

                    private static void attached() {
                        Oid[] first = new Oid[1];
                        Oid[] second = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                Person person = new Person("Ada", 41, null);
                                first[0] = tx.persist(person);
                                person.setName("Mutated");
                                second[0] = tx.persist(person);
                                print("attached.same", first[0].equals(second[0]));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                print("attached.person", describe(tx.get(first[0], Person.class)));
                                tx.rollback();
                            }
                        }
                    }

                    private static void errors() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("errors.unregistered", () -> tx.persist(new Unregistered()));
                                tx.rollback();
                            }
                            try (Session session = database.session()) {
                                WriteTransaction tx = session.write();
                                expect("errors.empty", tx::commit);
                                expect("errors.commitAfterTerminal", tx::commit);
                                tx.close();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                expect("errors.missing", () -> tx.get(Oid.of(4242), Person.class));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition(), addressDefinition());
                                Oid oid = tx.persist(new Person("A", 1, null));
                                expect("errors.typeMismatch", () -> tx.update(oid, new Address("X")));
                                tx.rollback();
                            }
                            try (Session session = database.session()) {
                                WriteTransaction tx = session.write();
                                tx.schemas().register(personDefinition());
                                Oid oid = tx.persist(new Person("B", 2, null));
                                tx.commit();
                                expect("errors.getAfterCommit", () -> tx.get(oid, Person.class));
                            }
                            try (Session session = database.session()) {
                                WriteTransaction tx = session.write();
                                expect("errors.sessionActive", session::close);
                                tx.rollback();
                            }
                            try (Session session = database.session()) {
                                WriteTransaction tx = session.write();
                                expect("errors.databaseActive", database::close);
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("errors.drift", () -> tx.schemas().register(personDefinitionWithSwappedIds()));
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("errors.transientKeyword",
                                        () -> tx.schemas().register(confidentialByKeywordDefinition()));
                                expect("errors.transientAnnotation",
                                        () -> tx.schemas().register(confidentialByAnnotationDefinition()));
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(boomDefinition());
                                expect("errors.capture", () -> tx.persist(new Boom()));
                                expect("errors.rollbackOnlyPersist", () -> tx.persist(new Boom()));
                                expect("errors.rollbackOnlyCommit", tx::commit);
                                tx.close();
                            }
                        }
                    }

                    private static void multi() {
                        Oid[] persons = new Oid[2];
                        Oid[] place = new Oid[1];
                        ClassId[] classIds = new ClassId[2];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                SchemaRegistration registration =
                                        tx.schemas().register(personDefinition(), addressDefinition());
                                classIds[0] = registration.classId(Person.class);
                                classIds[1] = registration.classId(Address.class);
                                persons[0] = tx.persist(new Person("Alpha", 1, null));
                                persons[1] = tx.persist(new Person("Beta", 2, 3L));
                                place[0] = tx.persist(new Address("Lyon"));
                                print("multi.person.classId", classIds[0]);
                                print("multi.address.classId", classIds[1]);
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("multi.classes", read.schemas().classes().size());
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                SchemaRegistration registration =
                                        tx.schemas().register(personDefinition(), addressDefinition());
                                print("multi.reopen.person.classId", registration.classId(Person.class));
                                print("multi.reopen.address.classId", registration.classId(Address.class));
                                print("multi.alpha", describe(tx.get(persons[0], Person.class)));
                                print("multi.beta", describe(tx.get(persons[1], Person.class)));
                                print("multi.place", tx.get(place[0], Address.class).getCity());
                                tx.rollback();
                            }
                        }
                    }

                    private static void chained() {
                        Oid[] oid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                oid[0] = tx.persist(new Person("Chain", 10, null));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                print("chained.first", describe(tx.get(oid[0], Person.class)));
                                tx.update(oid[0], new Person("Chain2", 11, 5L));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                print("chained.second", describe(tx.get(oid[0], Person.class)));
                                tx.rollback();
                            }
                        }
                        printMutations();
                    }

                    private static void highwater() {
                        Oid[] first = new Oid[1];
                        Oid[] second = new Oid[1];
                        Oid[] third = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                first[0] = tx.persist(new Person("First", 1, null));
                                second[0] = tx.persist(new Person("Second", 2, null));
                                tx.commit();
                            }
                            print("highwater.first", first[0]);
                            print("highwater.second", second[0]);
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                SchemaRegistration registration =
                                        tx.schemas().register(personDefinition(), addressDefinition());
                                print("highwater.address.classId", registration.classId(Address.class));
                                third[0] = tx.persist(new Person("Third", 3, null));
                                tx.commit();
                            }
                            print("highwater.third", third[0]);
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(personDefinition());
                                print("highwater.third.name", tx.get(third[0], Person.class).getName());
                                print("highwater.second.name", tx.get(second[0], Person.class).getName());
                                tx.rollback();
                            }
                        }
                    }

                    private static void printMutations() {
                        Path mutations = directory.resolve("mutations");
                        List<Path> files;
                        try (Stream<Path> entries = Files.list(mutations)) {
                            files = entries.filter(path -> path.getFileName().toString().startsWith("segment-"))
                                    .sorted()
                                    .toList();
                        } catch (Exception exception) {
                            throw new IllegalStateException("Cannot list the mutation segments", exception);
                        }
                        print("mutations.count", files.size());
                        for (int index = 0; index < files.size(); index++) {
                            try {
                                print("mutations." + index + ".hex", hex(Files.readAllBytes(files.get(index))));
                            } catch (Exception exception) {
                                throw new IllegalStateException("Cannot read a mutation segment", exception);
                            }
                        }
                    }

                    private static SchemaDefinition confidentialByKeywordDefinition() {
                        return SchemaDefinition.builder(Confidential.class)
                                .field(field(Confidential.class, "visible"), Confidential::getVisible)
                                .field(field(Confidential.class, "transientByKeyword"),
                                        Confidential::getTransientByKeyword)
                                .build();
                    }

                    private static SchemaDefinition confidentialByAnnotationDefinition() {
                        return SchemaDefinition.builder(Confidential.class)
                                .field(field(Confidential.class, "visible"), Confidential::getVisible)
                                .field(field(Confidential.class, "transientByAnnotation"),
                                        Confidential::getTransientByAnnotation)
                                .build();
                    }

                    private static SchemaDefinition boomDefinition() {
                        return SchemaDefinition.builder(Boom.class)
                                .field(field(Boom.class, "value"), Boom::getValue)
                                .build();
                    }

                    private static SchemaDefinition personDefinition() {
                        return SchemaDefinition.builder(Person.class)
                                .field(field(Person.class, "name"), Person::getName)
                                .field(field(Person.class, "age"), Person::getAge)
                                .field(field(Person.class, "score"), Person::getScore)
                                .build();
                    }

                    private static SchemaDefinition personDefinitionWithSwappedIds() {
                        return SchemaDefinition.builder(Person.class)
                                .field(org.ozim.db.api.schema.FieldId.of(2), field(Person.class, "name"), Person::getName)
                                .field(org.ozim.db.api.schema.FieldId.of(3), field(Person.class, "age"), Person::getAge)
                                .field(org.ozim.db.api.schema.FieldId.of(1), field(Person.class, "score"), Person::getScore)
                                .build();
                    }

                    private static SchemaDefinition addressDefinition() {
                        return SchemaDefinition.builder(Address.class)
                                .field(field(Address.class, "city"), Address::getCity)
                                .build();
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException exception) {
                            throw new IllegalStateException("Missing fixture field " + name, exception);
                        }
                    }

                    private static String describe(Person person) {
                        return person.getName() + "|" + person.getAge() + "|" + person.getScore();
                    }

                    private static void expect(String key, Runnable action) {
                        try {
                            action.run();
                            print(key, "none");
                        } catch (OzimdbException exception) {
                            print(key, exception.code());
                        }
                    }

                    private static Database open() {
                        return configuredBuilder().open();
                    }

                    private static DatabaseBuilder configuredBuilder() {
                        DatabaseBuilder builder = Database.builder(directory);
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

                    private static String hex(byte[] bytes) {
                        StringBuilder text = new StringBuilder(bytes.length * 2);
                        for (byte value : bytes) {
                            text.append(String.format("%02x", value & 0xFF));
                        }
                        return text.toString();
                    }

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }

                    private static final class TransactionIdHolder {
                        private String value;
                    }

                    public static final class Unregistered {

                        private String value;

                        public Unregistered() {
                        }

                        public String getValue() {
                            return value;
                        }
                    }
                }
                """;
    }

    static Map<String, String> sources() {
        return Map.of(
                "org/ozimdb/test/tracer/Person.java", personClass(),
                "org/ozimdb/test/tracer/Address.java", addressClass(),
                "org/ozimdb/test/tracer/Confidential.java", confidentialClass(),
                "org/ozimdb/test/tracer/Boom.java", boomClass(),
                "org/ozimdb/test/tracer/TracerMain.java", mainClass());
    }
}
