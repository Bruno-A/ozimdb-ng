package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the Record/POJO hydration engine fixture of ticket 13.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It registers
 * records through their explicit component backing fields, persists shared and
 * cyclic managed graphs, and prints the contract-level observations its
 * acceptance suite pins.</p>
 */
final class HydrationFixtureSources {

    private HydrationFixtureSources() {
    }

    static String pointClass() {
        return """
                package org.ozimdb.test.hydration;

                public record Point(int x, int y) {
                }
                """;
    }

    static String envelopeClass() {
        return """
                package org.ozimdb.test.hydration;

                import java.util.List;

                public record Envelope(String title, Point point, List<Point> trail) {
                }
                """;
    }

    static String holderClass() {
        return """
                package org.ozimdb.test.hydration;

                public final class Holder {

                    private String label;
                    private Box box;

                    public Holder() {
                    }

                    public String getLabel() {
                        return label;
                    }

                    public void setLabel(String label) {
                        this.label = label;
                    }

                    public Box getBox() {
                        return box;
                    }

                    public void setBox(Box box) {
                        this.box = box;
                    }
                }
                """;
    }

    static String boxClass() {
        return """
                package org.ozimdb.test.hydration;

                public record Box(String name, Holder holder) {
                }
                """;
    }

    static String loopClass() {
        return """
                package org.ozimdb.test.hydration;

                import java.util.List;

                public record Loop(String name, List<Loop> children) {
                }
                """;
    }

    static String strictClass() {
        return """
                package org.ozimdb.test.hydration;

                public record Strict(int v) {

                    public static volatile boolean reject;

                    public Strict {
                        if (reject) {
                            throw new IllegalArgumentException("rejected by fixture");
                        }
                    }
                }
                """;
    }

    static String noCtorClass() {
        return """
                package org.ozimdb.test.hydration;

                public final class NoCtor {

                    private String name;

                    public NoCtor(String name) {
                        this.name = name;
                    }

                    public String getName() {
                        return name;
                    }
                }
                """;
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.hydration;

                import java.lang.reflect.Field;
                import java.nio.file.Path;
                import java.security.KeyPair;
                import java.util.ArrayList;
                import java.util.HashMap;
                import java.util.List;
                import java.util.Map;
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
                import org.ozim.db.api.schema.SchemaDefinition;

                public final class HydrationMain {

                    private static final KeyId KEY_ID = KeyId.of("hydration-key");

                    private static Path directory;
                    private static KeyPair keyPair;
                    private static final Map<String, String> options = new HashMap<>();

                    private HydrationMain() {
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
                        String scenario = options.getOrDefault("scenario", "record");
                        try {
                            switch (scenario) {
                                case "record" -> record();
                                case "mixed" -> mixed();
                                case "cycle" -> cycle();
                                case "ctor" -> ctor();
                                case "errors" -> errors();
                                case "startup" -> startup();
                                case "startupdrift" -> startupDrift();
                                case "startupfail" -> startupFail();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    private static void record() {
                        Oid[] oid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(envelopeDefinition(), pointDefinition());
                                Point shared = new Point(1, 2);
                                Envelope envelope = new Envelope("env", shared, List.of(shared, new Point(1, 2)));
                                oid[0] = tx.persist(envelope);
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(envelopeDefinition(), pointDefinition());
                                Envelope loaded = tx.get(oid[0], Envelope.class);
                                print("record.title", loaded.title());
                                print("record.point", loaded.point().x() + "," + loaded.point().y());
                                print("record.sharedInTrail", loaded.point() == loaded.trail().get(0));
                                print("record.equalDistinct",
                                        loaded.point() != loaded.trail().get(1) && loaded.point().equals(loaded.trail().get(1)));
                                print("record.trailSize", loaded.trail().size());
                                tx.rollback();
                            }
                        }
                    }

                    private static void mixed() {
                        Oid[] oid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(boxDefinition(), holderDefinition());
                                Holder holder = new Holder();
                                holder.setLabel("h1");
                                Box box = new Box("outer", holder);
                                holder.setBox(box);
                                oid[0] = tx.persist(box);
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(boxDefinition(), holderDefinition());
                                Box loaded = tx.get(oid[0], Box.class);
                                print("mixed.name", loaded.name());
                                print("mixed.label", loaded.holder().getLabel());
                                print("mixed.closes", loaded.holder().getBox() == loaded);
                                tx.rollback();
                            }
                        }
                    }

                    private static void cycle() {
                        Oid[] pointOid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(loopDefinition(), pointDefinition());
                                List<Loop> children = new ArrayList<>();
                                Loop loop = new Loop("root", children);
                                children.add(loop);
                                try {
                                    tx.persist(loop);
                                    print("cycle.code", "none");
                                } catch (OzimdbException failure) {
                                    print("cycle.code", failure.code());
                                }
                                try {
                                    tx.persist(new Point(3, 4));
                                    print("cycle.poisoned", "none");
                                } catch (OzimdbException failure) {
                                    print("cycle.poisoned", failure.code());
                                }
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pointDefinition());
                                pointOid[0] = tx.persist(new Point(3, 4));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pointDefinition());
                                Point unaffected = tx.get(pointOid[0], Point.class);
                                print("cycle.unaffected", unaffected.x() + "," + unaffected.y());
                                tx.rollback();
                            }
                        }
                    }

                    private static void ctor() {
                        Oid[] strictOid = new Oid[1];
                        Oid[] pointOid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(strictDefinition(), pointDefinition());
                                strictOid[0] = tx.persist(new Strict(7));
                                pointOid[0] = tx.persist(new Point(5, 6));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(strictDefinition(), pointDefinition());
                                Strict.reject = true;
                                try {
                                    tx.get(strictOid[0], Strict.class);
                                    print("ctor.code", "none");
                                } catch (OzimdbException failure) {
                                    print("ctor.code", failure.code());
                                } finally {
                                    Strict.reject = false;
                                }
                                Point unaffected = tx.get(pointOid[0], Point.class);
                                print("ctor.unaffected", unaffected.x() + "," + unaffected.y());
                                print("ctor.afterDisarm", tx.get(strictOid[0], Strict.class).v());
                                tx.rollback();
                            }
                        }
                    }

                    private static void errors() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("errors.partialRecord",
                                        () -> tx.schemas().register(SchemaDefinition.builder(Point.class)
                                                .field(field(Point.class, "x"), Point::x)
                                                .build()));
                                expect("errors.accessorOnlyRecord",
                                        () -> tx.schemas().register(SchemaDefinition.builder(Point.class)
                                                .field(Point::x)
                                                .field(Point::y)
                                                .build()));
                                expect("errors.pojoNoCtor",
                                        () -> tx.schemas().register(SchemaDefinition.builder(NoCtor.class)
                                                .field(field(NoCtor.class, "name"), NoCtor::getName)
                                                .build()));
                                tx.rollback();
                            }
                        }
                    }

                    private static void startup() {
                        Oid[] oid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(envelopeDefinition(), pointDefinition());
                                Point shared = new Point(9, 8);
                                oid[0] = tx.persist(new Envelope("startup", shared, List.of(shared)));
                                tx.commit();
                            }
                        }
                        try (Database database = openWithStartupSchemas(
                                List.of(envelopeDefinition(), pointDefinition()))) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                Envelope loaded = read.get(oid[0], Envelope.class);
                                print("startup.sameInstance", read.get(oid[0], Envelope.class) == loaded);
                                print("startup.title", loaded.title());
                                print("startup.point", loaded.point().x() + "," + loaded.point().y());
                                print("startup.sharedInTrail", loaded.point() == loaded.trail().get(0));
                            }
                        }
                    }

                    private static void startupDrift() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pointDefinition());
                                tx.persist(new Point(1, 1));
                                tx.commit();
                            }
                        }
                        SchemaDefinition drifted = SchemaDefinition.builder(Point.class)
                                .field(org.ozim.db.api.schema.FieldId.of(2), field(Point.class, "x"), Point::x)
                                .field(org.ozim.db.api.schema.FieldId.of(1), field(Point.class, "y"), Point::y)
                                .build();
                        try {
                            Database database = openWithStartupSchemas(List.of(drifted));
                            database.close();
                            print("startupdrift.code", "none");
                        } catch (OzimdbException failure) {
                            print("startupdrift.code", failure.code());
                        }
                        try (Database database = open()) {
                            print("startupdrift.reopened", "true");
                        }
                    }

                    private static Database openWithStartupSchemas(List<SchemaDefinition> definitions) {
                        DatabaseBuilder builder = configuredBuilder();
                        for (SchemaDefinition definition : definitions) {
                            builder = builder.schema(definition);
                        }
                        return builder.open();
                    }

                    private static void startupFail() {
                        try {
                            Database database = openWithStartupSchemas(List.of(pointDefinition()));
                            database.close();
                            print("startupfail.freshCode", "none");
                        } catch (OzimdbException failure) {
                            print("startupfail.freshCode", failure.code());
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pointDefinition());
                                tx.persist(new Point(2, 3));
                                tx.commit();
                            }
                        }
                        try {
                            Database database = openWithStartupSchemas(
                                    List.of(pointDefinition(), pointDefinition()));
                            database.close();
                            print("startupfail.duplicateCode", "none");
                        } catch (OzimdbException failure) {
                            print("startupfail.duplicateCode", failure.code());
                        }
                        try (Database database = open()) {
                            print("startupfail.reopened", "true");
                        }
                    }

                    private static SchemaDefinition pointDefinition() {
                        return SchemaDefinition.builder(Point.class)
                                .field(field(Point.class, "x"), Point::x)
                                .field(field(Point.class, "y"), Point::y)
                                .build();
                    }

                    private static SchemaDefinition envelopeDefinition() {
                        return SchemaDefinition.builder(Envelope.class)
                                .field(field(Envelope.class, "title"), Envelope::title)
                                .field(field(Envelope.class, "point"), Envelope::point)
                                .field(field(Envelope.class, "trail"), Envelope::trail)
                                .build();
                    }

                    private static SchemaDefinition holderDefinition() {
                        return SchemaDefinition.builder(Holder.class)
                                .field(field(Holder.class, "label"), Holder::getLabel)
                                .field(field(Holder.class, "box"), Holder::getBox)
                                .build();
                    }

                    private static SchemaDefinition boxDefinition() {
                        return SchemaDefinition.builder(Box.class)
                                .field(field(Box.class, "name"), Box::name)
                                .field(field(Box.class, "holder"), Box::holder)
                                .build();
                    }

                    private static SchemaDefinition loopDefinition() {
                        return SchemaDefinition.builder(Loop.class)
                                .field(field(Loop.class, "name"), Loop::name)
                                .field(field(Loop.class, "children"), Loop::children)
                                .build();
                    }

                    private static SchemaDefinition strictDefinition() {
                        return SchemaDefinition.builder(Strict.class)
                                .field(field(Strict.class, "v"), Strict::v)
                                .build();
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException exception) {
                            throw new IllegalStateException("Missing fixture field " + name, exception);
                        }
                    }

                    private static void expect(String key, Runnable action) {
                        try {
                            action.run();
                            print(key, "none");
                        } catch (OzimdbException exception) {
                            print(key, exception.code());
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
                        IntegrityMode mode = IntegrityMode.valueOf(options.getOrDefault("mode", "NONE"));
                        if (mode == IntegrityMode.NONE) {
                            return builder;
                        }
                        IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(mode);
                        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                            if (keyPair == null) {
                                try {
                                    keyPair = org.ozimdb.test.key.FixtureSigningKey.pair();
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
        sources.put("org/ozimdb/test/hydration/Point.java", pointClass());
        sources.put("org/ozimdb/test/hydration/Envelope.java", envelopeClass());
        sources.put("org/ozimdb/test/hydration/Holder.java", holderClass());
        sources.put("org/ozimdb/test/hydration/Box.java", boxClass());
        sources.put("org/ozimdb/test/hydration/Loop.java", loopClass());
        sources.put("org/ozimdb/test/hydration/Strict.java", strictClass());
        sources.put("org/ozimdb/test/hydration/NoCtor.java", noCtorClass());
        sources.put(SigningKeySource.FILE, SigningKeySource.content());
        sources.put("org/ozimdb/test/hydration/HydrationMain.java", mainClass());
        return sources;
    }
}
