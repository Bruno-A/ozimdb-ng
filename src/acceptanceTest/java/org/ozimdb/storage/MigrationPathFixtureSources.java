package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the migration-path engine fixture of ticket 17.
 *
 * <p>The fixture is a plain class-path consumer of the public API. Versioned
 * shapes of one persisted identity live side by side as distinct Java classes
 * bound to one explicit Class ID, and counting upcasters record how often each
 * step executed in the child JVM.</p>
 */
final class MigrationPathFixtureSources {

    private MigrationPathFixtureSources() {
    }

    private static String longClass(String name) {
        return singleValueClass(name, "long");
    }

    private static String intClass(String name) {
        return singleValueClass(name, "int");
    }

    private static String stringClass(String name) {
        return singleValueClass(name, "String");
    }

    private static String singleValueClass(String name, String type) {
        return """
                package org.ozimdb.test.migrationpath;

                public final class %s {

                    private %s value;

                    public %s() {
                    }

                    public %s getValue() {
                        return value;
                    }

                    public void setValue(%s value) {
                        this.value = value;
                    }
                }
                """.formatted(name, type, name, type, type);
    }

    private static String labelClass(String name) {
        return """
                package org.ozimdb.test.migrationpath;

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
                """.formatted(name, name);
    }

    private static String gapV1Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public final class GapV1 {

                    private String name;
                    private int count;

                    public GapV1() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public int getCount() {
                        return count;
                    }

                    public void setCount(int count) {
                        this.count = count;
                    }
                }
                """;
    }

    private static String gapV2Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public final class GapV2 {

                    private String name;
                    private int count;
                    private String note;

                    public GapV2() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public int getCount() {
                        return count;
                    }

                    public void setCount(int count) {
                        this.count = count;
                    }

                    public String getNote() {
                        return note;
                    }

                    public void setNote(String note) {
                        this.note = note;
                    }
                }
                """;
    }

    private static String gapV3Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public final class GapV3 {

                    private String name;
                    private String count;
                    private String note;

                    public GapV3() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public String getCount() {
                        return count;
                    }

                    public void setCount(String count) {
                        this.count = count;
                    }

                    public String getNote() {
                        return note;
                    }

                    public void setNote(String note) {
                        this.note = note;
                    }
                }
                """;
    }

    private static String afterV3Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public final class AfterV3 {

                    private int value;
                    private String extra;

                    public AfterV3() {
                    }

                    public int getValue() {
                        return value;
                    }

                    public void setValue(int value) {
                        this.value = value;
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

    private static String autoV1Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public final class AutoV1 {

                    private String name;

                    public AutoV1() {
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

    private static String autoV2Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public final class AutoV2 {

                    private String name;
                    private String extra;

                    public AutoV2() {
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

    private static String rootCycClass() {
        return """
                package org.ozimdb.test.migrationpath;

                public final class RootCyc {

                    public static int constructions;

                    private String label;
                    private ChildV1 child;

                    public RootCyc() {
                        constructions++;
                    }

                    public String getLabel() {
                        return label;
                    }

                    public void setLabel(String label) {
                        this.label = label;
                    }

                    public ChildV1 getChild() {
                        return child;
                    }

                    public void setChild(ChildV1 child) {
                        this.child = child;
                    }
                }
                """;
    }

    private static String childV1Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public final class ChildV1 {

                    private String label;
                    private ChildV1 next;
                    private long value;

                    public ChildV1() {
                    }

                    public String getLabel() {
                        return label;
                    }

                    public void setLabel(String label) {
                        this.label = label;
                    }

                    public ChildV1 getNext() {
                        return next;
                    }

                    public void setNext(ChildV1 next) {
                        this.next = next;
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

    private static String childV2Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public record ChildV2(String label, ChildV2 next, int value) {

                    public static int constructions;

                    public ChildV2 {
                        constructions++;
                    }
                }
                """;
    }

    private static String refHolderClass(String name, String linkType, String valueType, String setterType) {
        return """
                package org.ozimdb.test.migrationpath;

                public final class %s {

                    private %s link;
                    private TargetMigB other;
                    private %s value;

                    public %s() {
                    }

                    public %s getLink() {
                        return link;
                    }

                    public void setLink(%s link) {
                        this.link = link;
                    }

                    public TargetMigB getOther() {
                        return other;
                    }

                    public void setOther(TargetMigB other) {
                        this.other = other;
                    }

                    public %s getValue() {
                        return value;
                    }

                    public void setValue(%s value) {
                        this.value = value;
                    }
                }
                """.formatted(name, linkType, valueType, name, linkType, linkType, valueType, setterType);
    }

    private static String sharedRootV2Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public final class SharedRootV2 {

                    private SharedChildV2 first;
                    private SharedChildV2 second;

                    public SharedRootV2() {
                    }

                    public SharedChildV2 getFirst() {
                        return first;
                    }

                    public void setFirst(SharedChildV2 first) {
                        this.first = first;
                    }

                    public SharedChildV2 getSecond() {
                        return second;
                    }

                    public void setSecond(SharedChildV2 second) {
                        this.second = second;
                    }
                }
                """;
    }

    private static String sharedRootClass() {
        return """
                package org.ozimdb.test.migrationpath;

                public final class SharedRoot {

                    private SharedChildV1 first;
                    private SharedChildV1 second;

                    public SharedRoot() {
                    }

                    public SharedChildV1 getFirst() {
                        return first;
                    }

                    public void setFirst(SharedChildV1 first) {
                        this.first = first;
                    }

                    public SharedChildV1 getSecond() {
                        return second;
                    }

                    public void setSecond(SharedChildV1 second) {
                        this.second = second;
                    }
                }
                """;
    }

    private static String repV1Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public record RepV1(String label, long count) {
                }
                """;
    }

    private static String repV2Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public record RepV2(String label, int count, String note) {

                    public RepV2 {
                        if (note == null || note.isBlank()) {
                            throw new IllegalArgumentException("note is required");
                        }
                    }
                }
                """;
    }

    private static String normV1Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public record NormV1(String label, long count) {
                }
                """;
    }

    private static String normV2Class() {
        return """
                package org.ozimdb.test.migrationpath;

                public record NormV2(String label, int count, String note) {

                    public NormV2 {
                        label = label.toUpperCase(java.util.Locale.ROOT);
                    }
                }
                """;
    }

    private static String amtValClass() {
        return """
                package org.ozimdb.test.migrationpath;

                public final class AmtVal {

                    private final String text;

                    public AmtVal(String text) {
                        this.text = text;
                    }

                    public String getText() {
                        return text;
                    }
                }
                """;
    }

    private static String moneyClass(String name) {
        return """
                package org.ozimdb.test.migrationpath;

                public final class %s {

                    private AmtVal amount;

                    public %s() {
                    }

                    public AmtVal getAmount() {
                        return amount;
                    }

                    public void setAmount(AmtVal amount) {
                        this.amount = amount;
                    }
                }
                """.formatted(name, name);
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.migrationpath;

                import java.nio.charset.StandardCharsets;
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
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.exception.SchemaException;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.query.FieldAccessor;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.FieldId;
                import org.ozim.db.api.schema.IRObject;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.MigrationPath;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.Upcaster;
                import org.ozim.db.api.schema.UpcasterId;

                public final class MigrationMain {

                    private static final KeyId KEY_ID = KeyId.of("migration-key");

                    private static java.nio.file.Path directory;
                    private static SchemaDefinition startupDefinition;
                    private static KeyPair keyPair;
                    private static final Map<String, String> options = new HashMap<>();

                    private MigrationMain() {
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
                        String scenario = options.getOrDefault("scenario", "chains");
                        try {
                            switch (scenario) {
                                case "chains" -> chains();
                                case "badsteps" -> badSteps();
                                case "missing" -> missing();
                                case "graph" -> graph();
                                case "fidelity" -> fidelity();
                                case "abort" -> abort();
                                case "reject" -> reject();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    private static void chains() {
                        // Direct 1->3 preferred over the composed 1->2->3 chain.
                        Oid dirOid;
                        try (Database database = open()) {
                            dirOid = storeLong(database, DirV1.class, ClassId.of(401), DirV1::getValue, 9L);
                            registerSingle(database, single(DirV2.class, ClassId.of(401), DirV2::getValue,
                                    path(ClassId.of(401), 1, 2, new Conv(ClassId.of(401), 1, 2, "dir-1-2", 0))));
                            registerSingle(database, single(DirV3.class, ClassId.of(401), DirV3::getValue,
                                    path(ClassId.of(401), 1, 3, new Conv(ClassId.of(401), 1, 3, "dir-1-3", 2)),
                                    path(ClassId.of(401), 2, 3, new Conv(ClassId.of(401), 2, 3, "dir-2-3", 1))));
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("chains.direct.value", read.get(dirOid, DirV3.class).getValue());
                            }
                            print("chains.direct.directCount", Conv.count("dir-1-3"));
                            print("chains.direct.narrowCount", Conv.count("dir-1-2"));
                            print("chains.direct.composeCount", Conv.count("dir-2-3"));
                        }
                        // Composed across separately published paths.
                        Oid compOid;
                        try (Database database = open()) {
                            compOid = storeLong(database, CompV1.class, ClassId.of(402), CompV1::getValue, 9L);
                            registerSingle(database, single(CompV2.class, ClassId.of(402), CompV2::getValue,
                                    path(ClassId.of(402), 1, 2, new Conv(ClassId.of(402), 1, 2, "comp-1-2", 0))));
                            registerSingle(database, single(CompV3.class, ClassId.of(402), CompV3::getValue,
                                    path(ClassId.of(402), 2, 3, new Conv(ClassId.of(402), 2, 3, "comp-2-3", 1))));
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("chains.comp.value", read.get(compOid, CompV3.class).getValue());
                            }
                            print("chains.comp.narrowCount", Conv.count("comp-1-2"));
                            print("chains.comp.composeCount", Conv.count("comp-2-3"));
                        }
                        // One path with two steps, preferred over the composed alternative.
                        Oid soloOid;
                        try (Database database = open()) {
                            soloOid = storeLong(database, SoloV1.class, ClassId.of(403), SoloV1::getValue, 9L);
                            registerSingle(database, single(SoloV2.class, ClassId.of(403), SoloV2::getValue,
                                    path(ClassId.of(403), 1, 2, new Conv(ClassId.of(403), 1, 2, "solo-old-1-2", 0))));
                            registerSingle(database, single(SoloV3.class, ClassId.of(403), SoloV3::getValue,
                                    path(ClassId.of(403), 1, 3,
                                            new Conv(ClassId.of(403), 1, 2, "solo-1-2", 0),
                                            new Conv(ClassId.of(403), 2, 3, "solo-2-3", 1)),
                                    path(ClassId.of(403), 2, 3, new Conv(ClassId.of(403), 2, 3, "solo-alt-2-3", 1))));
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("chains.solo.value", read.get(soloOid, SoloV3.class).getValue());
                            }
                            print("chains.solo.step1Count", Conv.count("solo-1-2"));
                            print("chains.solo.step2Count", Conv.count("solo-2-3"));
                            print("chains.solo.oldCount", Conv.count("solo-old-1-2"));
                            print("chains.solo.altCount", Conv.count("solo-alt-2-3"));
                        }
                        // Automatic segment before an explicit path.
                        Oid gapOid;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(gapV1Definition());
                                GapV1 gap = new GapV1();
                                gap.setName("Ada");
                                gap.setCount(42);
                                gapOid = tx.persist(gap);
                                tx.commit();
                            }
                            registerOnly(database, gapV2Definition());
                            registerOnly(database, gapV3Definition());
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                GapV3 loaded = read.get(gapOid, GapV3.class);
                                print("chains.gap.loaded", loaded.getName() + "|" + loaded.getCount()
                                        + "|" + String.valueOf(loaded.getNote()));
                            }
                        }
                        // Explicit path before an automatic segment.
                        Oid afterOid;
                        try (Database database = open()) {
                            afterOid = storeLong(database, AfterV1.class, ClassId.of(405), AfterV1::getValue, 9L);
                            registerSingle(database, single(AfterV2.class, ClassId.of(405), AfterV2::getValue,
                                    path(ClassId.of(405), 1, 2, new Conv(ClassId.of(405), 1, 2, "after-1-2", 0))));
                            registerOnly(database, afterV3Definition());
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                AfterV3 loaded = read.get(afterOid, AfterV3.class);
                                print("chains.after.loaded", loaded.getValue()
                                        + "|" + String.valueOf(loaded.getExtra()));
                            }
                        }
                        // Two distinct mid chains to version 4: ambiguous.
                        Oid ambOid;
                        try (Database database = open()) {
                            ambOid = storeLong(database, AmbV1.class, ClassId.of(406), AmbV1::getValue, 9L);
                            registerSingle(database, single(AmbV2.class, ClassId.of(406), AmbV2::getValue,
                                    path(ClassId.of(406), 1, 2, new Conv(ClassId.of(406), 1, 2, "amb-1-2", 0))));
                            registerSingle(database, single(AmbV3.class, ClassId.of(406), AmbV3::getValue,
                                    path(ClassId.of(406), 1, 3, new Conv(ClassId.of(406), 1, 3, "amb-1-3", 2)),
                                    path(ClassId.of(406), 2, 3, new Conv(ClassId.of(406), 2, 3, "amb-2-3", 1))));
                            registerSingle(database, single(AmbV4.class, ClassId.of(406), AmbV4::getValue,
                                    path(ClassId.of(406), 2, 4, new Conv(ClassId.of(406), 2, 4, "amb-2-4", 3)),
                                    path(ClassId.of(406), 3, 4, new Conv(ClassId.of(406), 3, 4, "amb-3-4", 4))));
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                expectContext("chains.amb", ambOid, () -> read.get(ambOid, AmbV4.class));
                            }
                            int total = Conv.count("amb-1-2") + Conv.count("amb-1-3")
                                    + Conv.count("amb-2-3") + Conv.count("amb-2-4") + Conv.count("amb-3-4");
                            print("chains.amb.totalCount", total);
                        }
                    }

                    private static void badSteps() {
                        String[] names = {
                            "unchanged", "wrongClass", "missing", "extra",
                            "wrongType", "throws", "nullReturn", "wrongVersion"
                        };
                        try (Database database = open()) {
                            for (int index = 0; index < names.length; index++) {
                                ClassId classId = ClassId.of(410 + index);
                                Oid oid;
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(single(BadV1.class, classId, BadV1::getValue));
                                    BadV1 stored = new BadV1();
                                    stored.setValue(9L);
                                    oid = tx.persist(stored);
                                    tx.commit();
                                }
                                Oid fresh;
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(single(BadV2.class, classId, BadV2::getValue,
                                            path(classId, 1, 2, new BadUpcaster(classId, "bad-" + index, index))));
                                    BadV2 freshObject = new BadV2();
                                    freshObject.setValue(5);
                                    fresh = tx.persist(freshObject);
                                    tx.commit();
                                }
                                try (Session session = database.session(); ReadTransaction read = session.read()) {
                                    print("bad." + names[index] + ".fresh", read.get(fresh, BadV2.class).getValue());
                                    expectContext("bad." + names[index], oid, () -> read.get(oid, BadV2.class));
                                }
                            }
                            // A bad first step output fails before the second step runs.
                            Oid midOid = storeLong(database, MidV1.class, ClassId.of(419), MidV1::getValue, 9L);
                            registerSingle(database, single(MidV2.class, ClassId.of(419), MidV2::getValue,
                                    path(ClassId.of(419), 1, 2, new Conv(ClassId.of(419), 1, 2, "mid-1-2", 0))));
                            registerSingle(database, single(MidV3.class, ClassId.of(419), MidV3::getValue,
                                    path(ClassId.of(419), 1, 3,
                                            new BadUpcaster(ClassId.of(419), "mid-bad-1-2", 4),
                                            new Conv(ClassId.of(419), 2, 3, "mid-2-3", 1)),
                                    path(ClassId.of(419), 2, 3, new Conv(ClassId.of(419), 2, 3, "mid-alt-2-3", 1))));
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                expectContext("bad.mid", midOid, () -> read.get(midOid, MidV3.class));
                            }
                            print("bad.mid.step2Count", Conv.count("mid-2-3"));
                        }
                    }

                    private static void missing() {
                        ClassId miss = ClassId.of(501);
                        Oid oid;
                        Oid fresh;
                        Oid otherOid;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(single(MissV1.class, miss, MissV1::getValue));
                                tx.schemas().register(otherDefinition());
                                MissV1 stored = new MissV1();
                                stored.setValue(9L);
                                oid = tx.persist(stored);
                                Other other = new Other();
                                other.setLabel("other");
                                otherOid = tx.persist(other);
                                tx.commit();
                            }
                            try (Session readSession = database.session();
                                    ReadTransaction oldRead = readSession.read()) {
                                try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                    tx.schemas().register(single(MissV2.class, miss, MissV2::getValue,
                                            path(miss, 1, 2, new Conv(miss, 1, 2, "miss-1-2", 0))));
                                    MissV2 freshObject = new MissV2();
                                    freshObject.setValue(5);
                                    fresh = tx.persist(freshObject);
                                    tx.commit();
                                }
                                print("missing.oldSnapshot", oldRead.get(oid, MissV1.class).getValue());
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("missing.sameHandle", read.get(oid, MissV2.class).getValue());
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(single(MissV2.class, miss, MissV2::getValue));
                                tx.schemas().register(otherDefinition());
                                expectContext("missing.reopened", oid, () -> tx.get(oid, MissV2.class));
                                print("missing.fresh", tx.get(fresh, MissV2.class).getValue());
                                print("missing.other", tx.get(otherOid, Other.class).getLabel());
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("missing.catalogVersion", read.schemas().currentVersion(miss));
                                expect("missing.noBinding", () -> read.get(oid, MissV2.class));
                            }
                        }
                        startupDefinition = single(MissV2.class, miss, MissV2::getValue,
                                path(miss, 1, 2, new Conv(miss, 1, 2, "miss-wrong", 0)));
                        try {
                            Database database = open();
                            print("missing.startupWrong", "none");
                            database.close();
                        } catch (OzimdbException failure) {
                            print("missing.startupWrong", failure.code().name());
                        }
                        startupDefinition = single(MissV2.class, miss, MissV2::getValue,
                                path(miss, 1, 2, new Conv(miss, 1, 2, "miss-1-2", 0)));
                        try (Database database = open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("missing.startup", read.get(oid, MissV2.class).getValue());
                            }
                        }
                        startupDefinition = null;
                    }

                    private static void graph() {
                        Oid rootOid;
                        Oid freshChild;
                        Oid targetA;
                        Oid targetB;
                        Oid refGoodOid;
                        Oid refBadOid;
                        Oid sharedRootOid;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(rootCycDefinition(), childV1Definition(),
                                        targetADefinition(), targetBDefinition(),
                                        sharedRootDefinition(), sharedChildV1Definition());
                                ChildV1 child = new ChildV1();
                                child.setLabel("kid");
                                child.setValue(7L);
                                child.setNext(child);
                                RootCyc root = new RootCyc();
                                root.setLabel("root");
                                root.setChild(child);
                                rootOid = tx.persist(root);
                                TargetMigA a = new TargetMigA();
                                a.setLabel("aye");
                                targetA = tx.persist(a);
                                TargetMigB b = new TargetMigB();
                                b.setLabel("bee");
                                targetB = tx.persist(b);
                                SharedChildV1 shared = new SharedChildV1();
                                shared.setValue(9L);
                                SharedRoot sharedRoot = new SharedRoot();
                                sharedRoot.setFirst(shared);
                                sharedRoot.setSecond(shared);
                                sharedRootOid = tx.persist(sharedRoot);
                                tx.commit();
                            }
                            registerOnly(database, childV2Definition());
                            ChildV2.constructions = 0;
                            RootCyc.constructions = 0;
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                expect("graph.cycle", () -> read.get(rootOid, RootCyc.class));
                            }
                            print("graph.cycle.rootConstructions", RootCyc.constructions);
                            print("graph.cycle.childConstructions", ChildV2.constructions);
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                freshChild = tx.persist(new ChildV2("fresh", null, 1));
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                ChildV2 freshLoaded = read.get(freshChild, ChildV2.class);
                                print("graph.cycle.fresh", freshLoaded.label() + "|" + freshLoaded.value());
                            }
                            // Reference retargeting, good and bad variants.
                            refGoodOid = storeRefHolder(database, true, targetA, targetB);
                            registerOnly(database, refGoodV2Definition());
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("graph.refGood.linkLabel",
                                        read.get(refGoodOid, RefGoodV2.class).getLink().getLabel());
                            }
                            refBadOid = storeRefHolder(database, false, targetA, targetB);
                            registerOnly(database, refBadV2Definition());
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                expect("graph.refBad", () -> read.get(refBadOid, RefBadV2.class));
                                print("graph.target", read.get(targetB, TargetMigB.class).getLabel());
                            }
                            // Shared identity and once-per-object execution. The root
                            // rebinds to its recompiled V2 shape in the same batch.
                            registerOnly(database, sharedChildV2Definition(), sharedRootV2Definition());
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                SharedRootV2 loaded = read.get(sharedRootOid, SharedRootV2.class);
                                print("graph.shared.value", loaded.getFirst().getValue());
                                print("graph.shared.same", loaded.getFirst() == loaded.getSecond());
                                print("graph.shared.countAfterFirst", Conv.count("shared-1-2"));
                                SharedRootV2 again = read.get(sharedRootOid, SharedRootV2.class);
                                print("graph.shared.countAfterSecond", Conv.count("shared-1-2"));
                                if (again != loaded) {
                                    print("graph.shared.sameInstanceAgain", "false");
                                }
                            }
                        }
                    }

                    private static Oid storeRefHolder(Database database, boolean good, Oid a, Oid b) {
                        try (Session session = database.session(); WriteTransaction tx = session.write()) {
                            if (good) {
                                tx.schemas().register(refGoodV1Definition());
                                RefGoodV1 holder = new RefGoodV1();
                                holder.setLink(tx.get(a, TargetMigA.class));
                                holder.setOther(tx.get(b, TargetMigB.class));
                                holder.setValue(9L);
                                Oid oid = tx.persist(holder);
                                tx.commit();
                                return oid;
                            }
                            tx.schemas().register(refBadV1Definition());
                            RefBadV1 holder = new RefBadV1();
                            holder.setLink(tx.get(a, TargetMigA.class));
                            holder.setOther(tx.get(b, TargetMigB.class));
                            holder.setValue(9L);
                            Oid oid = tx.persist(holder);
                            tx.commit();
                            return oid;
                        }
                    }

                    private static void fidelity() {
                        try (Database database = open()) {
                            // Constructor repair: the upcaster supplies the required note.
                            Oid repOid;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(repV1Definition());
                                repOid = tx.persist(new RepV1("apples", 3L));
                                tx.commit();
                            }
                            registerOnly(database, repV2Definition());
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                RepV2 loaded = read.get(repOid, RepV2.class);
                                print("fidelity.repair.loaded",
                                        loaded.label() + "|" + loaded.count() + "|" + loaded.note());
                            }
                            // Constructor normalization after migration: no retry.
                            Oid normOid;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(normV1Definition());
                                normOid = tx.persist(new NormV1("abc", 9L));
                                tx.commit();
                            }
                            registerOnly(database, normV2Definition());
                            NormUpcaster.calls = 0;
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                expect("fidelity.norm", () -> read.get(normOid, NormV2.class));
                            }
                            print("fidelity.norm.upcasterCount", NormUpcaster.calls);
                            // Opaque adapter pair migration, good and bad variants.
                            Oid moneyOid;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(moneyV1Definition());
                                MoneyMigV1 money = new MoneyMigV1();
                                money.setAmount(new AmtVal("10"));
                                moneyOid = tx.persist(money);
                                tx.commit();
                            }
                            registerOnly(database, moneyV2Definition());
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("fidelity.money.loaded",
                                        read.get(moneyOid, MoneyMigV2.class).getAmount().getText());
                            }
                            Oid moneyBadOid;
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(moneyBadV1Definition());
                                MoneyBadV1 money = new MoneyBadV1();
                                money.setAmount(new AmtVal("10"));
                                moneyBadOid = tx.persist(money);
                                tx.commit();
                            }
                            registerOnly(database, moneyBadV2Definition());
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                expectContext("fidelity.moneyBad", moneyBadOid,
                                        () -> read.get(moneyBadOid, MoneyBadV2.class));
                            }
                        }
                    }

                    private static void abort() {
                        ClassId abortClass = ClassId.of(801);
                        Oid oid;
                        try (Database database = open()) {
                            oid = storeLong(database, AbortV1.class, abortClass, AbortV1::getValue, 9L);
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(single(AbortV2.class, abortClass, AbortV2::getValue,
                                        path(abortClass, 1, 2, new Conv(abortClass, 1, 2, "abort-1-2", 0))));
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("abort.versionAfterRollback", read.schemas().currentVersion(abortClass));
                                expect("abort.descriptorAfterRollback",
                                        () -> read.schemas().descriptor(abortClass, 2));
                                print("abort.loadedV1", read.get(oid, AbortV1.class).getValue());
                            }
                            registerSingle(database, single(AbortV2.class, abortClass, AbortV2::getValue,
                                    path(abortClass, 1, 2, new Conv(abortClass, 1, 2, "abort-1-2", 0))));
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("abort.versionAfter", read.schemas().currentVersion(abortClass));
                                print("abort.migrated", read.get(oid, AbortV2.class).getValue());
                            }
                        }
                    }

                    private static void reject() {
                        ClassId dup = ClassId.of(901);
                        try (Database database = open()) {
                            storeLong(database, DupV1.class, dup, DupV1::getValue, 9L);
                            registerSingle(database, single(DupV2.class, dup, DupV2::getValue,
                                    path(dup, 1, 2, new Conv(dup, 1, 2, "dup-step", 0))));
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("reg.dupId", () -> tx.schemas().register(
                                        single(DupV3.class, dup, DupV3::getValue,
                                                path(dup, 1, 3,
                                                        new Conv(dup, 1, 2, "dup-step", 0),
                                                        new Conv(dup, 2, 3, "dup-step", 1)))));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("reg.dupEndpoint", () -> tx.schemas().register(
                                        single(DupV3.class, dup, DupV3::getValue,
                                                path(dup, 2, 3, new Conv(dup, 2, 3, "dup-a", 1)),
                                                path(dup, 2, 3, new Conv(dup, 2, 3, "dup-b", 1)))));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("reg.republish", () -> tx.schemas().register(
                                        single(DupV3.class, dup, DupV3::getValue,
                                                path(dup, 1, 2, new Conv(dup, 1, 2, "dup-step", 0)),
                                                path(dup, 2, 3, new Conv(dup, 2, 3, "dup-2-3", 1)))));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(autoV1Definition());
                                AutoV1 auto = new AutoV1();
                                auto.setName("auto");
                                tx.persist(auto);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("reg.steppedAuto", () -> tx.schemas().register(
                                        autoV2WithSteppedPathDefinition()));
                                tx.rollback();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("reg.newClass", () -> tx.schemas().register(
                                        single(NewBad.class, ClassId.of(903), NewBad::getValue,
                                                path(ClassId.of(903), 1, 2,
                                                        new Conv(ClassId.of(903), 1, 2, "newbad-1-2", 0)))));
                                tx.rollback();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                print("reg.versionAfterDupId", read.schemas().currentVersion(dup));
                                print("reg.versionAfterRepublish", read.schemas().currentVersion(dup));
                                print("reg.autoVersion", read.schemas().currentVersion(ClassId.of(902)));
                                expect("reg.newClassVersion",
                                        () -> read.schemas().currentVersion(ClassId.of(903)));
                            }
                        }
                    }

                    private static <T> Oid storeLong(
                            Database database, Class<T> type, ClassId classId,
                            FieldAccessor<T, ?> accessor, long value) {
                        Oid oid;
                        try (Session session = database.session(); WriteTransaction tx = session.write()) {
                            tx.schemas().register(single(type, classId, accessor));
                            T instance = newInstance(type);
                            setLongValue(instance, value);
                            oid = tx.persist(instance);
                            tx.commit();
                        }
                        return oid;
                    }

                    private static <T> T newInstance(Class<T> type) {
                        try {
                            return type.getDeclaredConstructor().newInstance();
                        } catch (ReflectiveOperationException failure) {
                            throw new IllegalStateException(failure);
                        }
                    }

                    private static void setLongValue(Object instance, long value) {
                        try {
                            java.lang.reflect.Field field =
                                    instance.getClass().getDeclaredField("value");
                            field.setAccessible(true);
                            field.setLong(instance, value);
                        } catch (ReflectiveOperationException failure) {
                            throw new IllegalStateException(failure);
                        }
                    }

                    private static void registerOnly(Database database, SchemaDefinition... definitions) {
                        try (Session session = database.session(); WriteTransaction tx = session.write()) {
                            tx.schemas().register(definitions);
                            tx.commit();
                        }
                    }

                    private static void registerSingle(Database database, SchemaDefinition definition) {
                        registerOnly(database, definition);
                    }

                    private static MigrationPath path(
                            ClassId classId, int from, int to, Upcaster... steps) {
                        MigrationPath.Builder builder = MigrationPath.builder(classId, from, to);
                        for (Upcaster step : steps) {
                            builder = builder.step(step);
                        }
                        return builder.build();
                    }

                    private static <T> SchemaDefinition single(
                            Class<T> type, ClassId classId, FieldAccessor<T, ?> accessor,
                            MigrationPath... paths) {
                        SchemaDefinition.Builder<T> builder = SchemaDefinition.builder(type)
                                .classId(classId)
                                .field(field(type, "value"), accessor);
                        for (MigrationPath path : paths) {
                            builder = builder.migration(path);
                        }
                        return builder.build();
                    }

                    private static SchemaDefinition otherDefinition() {
                        return SchemaDefinition.builder(Other.class)
                                .classId(ClassId.of(502))
                                .field(field(Other.class, "label"), Other::getLabel)
                                .build();
                    }

                    private static SchemaDefinition gapV1Definition() {
                        return SchemaDefinition.builder(GapV1.class)
                                .classId(ClassId.of(404))
                                .field(field(GapV1.class, "name"), GapV1::getName)
                                .field(field(GapV1.class, "count"), GapV1::getCount)
                                .build();
                    }

                    private static SchemaDefinition gapV2Definition() {
                        return SchemaDefinition.builder(GapV2.class)
                                .classId(ClassId.of(404))
                                .field(field(GapV2.class, "name"), GapV2::getName)
                                .field(field(GapV2.class, "count"), GapV2::getCount)
                                .field(field(GapV2.class, "note"), GapV2::getNote)
                                .build();
                    }

                    private static SchemaDefinition gapV3Definition() {
                        return SchemaDefinition.builder(GapV3.class)
                                .classId(ClassId.of(404))
                                .field(field(GapV3.class, "name"), GapV3::getName)
                                .field(FieldId.of(2), field(GapV3.class, "count"), GapV3::getCount)
                                .field(FieldId.of(3), field(GapV3.class, "note"), GapV3::getNote)
                                .migration(path(ClassId.of(404), 2, 3, new GapUpcaster()))
                                .build();
                    }

                    private static SchemaDefinition afterV3Definition() {
                        return SchemaDefinition.builder(AfterV3.class)
                                .classId(ClassId.of(405))
                                .field(field(AfterV3.class, "value"), AfterV3::getValue)
                                .field(field(AfterV3.class, "extra"), AfterV3::getExtra)
                                .build();
                    }

                    private static SchemaDefinition rootCycDefinition() {
                        return SchemaDefinition.builder(RootCyc.class)
                                .classId(ClassId.of(601))
                                .field(field(RootCyc.class, "label"), RootCyc::getLabel)
                                .field(field(RootCyc.class, "child"), RootCyc::getChild)
                                .build();
                    }

                    private static SchemaDefinition childV1Definition() {
                        return SchemaDefinition.builder(ChildV1.class)
                                .classId(ClassId.of(602))
                                .field(field(ChildV1.class, "label"), ChildV1::getLabel)
                                .field(field(ChildV1.class, "next"), ChildV1::getNext)
                                .field(field(ChildV1.class, "value"), ChildV1::getValue)
                                .build();
                    }

                    private static SchemaDefinition childV2Definition() {
                        return SchemaDefinition.builder(ChildV2.class)
                                .classId(ClassId.of(602))
                                .field(ChildV2::label)
                                .field(ChildV2::next)
                                .field(ChildV2::value)
                                .migration(path(ClassId.of(602), 1, 2, new CycleUpcaster()))
                                .build();
                    }

                    private static SchemaDefinition targetADefinition() {
                        return SchemaDefinition.builder(TargetMigA.class)
                                .classId(ClassId.of(603))
                                .field(field(TargetMigA.class, "label"), TargetMigA::getLabel)
                                .build();
                    }

                    private static SchemaDefinition targetBDefinition() {
                        return SchemaDefinition.builder(TargetMigB.class)
                                .classId(ClassId.of(604))
                                .field(field(TargetMigB.class, "label"), TargetMigB::getLabel)
                                .build();
                    }

                    private static SchemaDefinition refGoodV1Definition() {
                        return SchemaDefinition.builder(RefGoodV1.class)
                                .classId(ClassId.of(605))
                                .field(field(RefGoodV1.class, "link"), RefGoodV1::getLink)
                                .field(field(RefGoodV1.class, "other"), RefGoodV1::getOther)
                                .field(field(RefGoodV1.class, "value"), RefGoodV1::getValue)
                                .build();
                    }

                    private static SchemaDefinition refGoodV2Definition() {
                        return SchemaDefinition.builder(RefGoodV2.class)
                                .classId(ClassId.of(605))
                                .field(field(RefGoodV2.class, "link"), RefGoodV2::getLink)
                                .field(field(RefGoodV2.class, "other"), RefGoodV2::getOther)
                                .field(field(RefGoodV2.class, "value"), RefGoodV2::getValue)
                                .migration(path(ClassId.of(605), 1, 2, new GoodRefUpcaster()))
                                .build();
                    }

                    private static SchemaDefinition refBadV1Definition() {
                        return SchemaDefinition.builder(RefBadV1.class)
                                .classId(ClassId.of(606))
                                .field(field(RefBadV1.class, "link"), RefBadV1::getLink)
                                .field(field(RefBadV1.class, "other"), RefBadV1::getOther)
                                .field(field(RefBadV1.class, "value"), RefBadV1::getValue)
                                .build();
                    }

                    private static SchemaDefinition refBadV2Definition() {
                        return SchemaDefinition.builder(RefBadV2.class)
                                .classId(ClassId.of(606))
                                .field(field(RefBadV2.class, "link"), RefBadV2::getLink)
                                .field(field(RefBadV2.class, "other"), RefBadV2::getOther)
                                .field(field(RefBadV2.class, "value"), RefBadV2::getValue)
                                .migration(path(ClassId.of(606), 1, 2, new BadRefUpcaster()))
                                .build();
                    }

                    private static SchemaDefinition sharedRootDefinition() {
                        return SchemaDefinition.builder(SharedRoot.class)
                                .classId(ClassId.of(607))
                                .field(field(SharedRoot.class, "first"), SharedRoot::getFirst)
                                .field(field(SharedRoot.class, "second"), SharedRoot::getSecond)
                                .build();
                    }

                    private static SchemaDefinition sharedRootV2Definition() {
                        return SchemaDefinition.builder(SharedRootV2.class)
                                .classId(ClassId.of(607))
                                .field(field(SharedRootV2.class, "first"), SharedRootV2::getFirst)
                                .field(field(SharedRootV2.class, "second"), SharedRootV2::getSecond)
                                .build();
                    }

                    private static SchemaDefinition sharedChildV1Definition() {
                        return single(SharedChildV1.class, ClassId.of(608), SharedChildV1::getValue);
                    }

                    private static SchemaDefinition sharedChildV2Definition() {
                        return single(SharedChildV2.class, ClassId.of(608), SharedChildV2::getValue,
                                path(ClassId.of(608), 1, 2, new Conv(ClassId.of(608), 1, 2, "shared-1-2", 0)));
                    }

                    private static SchemaDefinition repV1Definition() {
                        return SchemaDefinition.builder(RepV1.class)
                                .classId(ClassId.of(701))
                                .field(RepV1::label)
                                .field(RepV1::count)
                                .build();
                    }

                    private static SchemaDefinition repV2Definition() {
                        return SchemaDefinition.builder(RepV2.class)
                                .classId(ClassId.of(701))
                                .field(RepV2::label)
                                .field(RepV2::count)
                                .field(RepV2::note)
                                .migration(path(ClassId.of(701), 1, 2, new RepairUpcaster()))
                                .build();
                    }

                    private static SchemaDefinition normV1Definition() {
                        return SchemaDefinition.builder(NormV1.class)
                                .classId(ClassId.of(702))
                                .field(NormV1::label)
                                .field(NormV1::count)
                                .build();
                    }

                    private static SchemaDefinition normV2Definition() {
                        return SchemaDefinition.builder(NormV2.class)
                                .classId(ClassId.of(702))
                                .field(NormV2::label)
                                .field(NormV2::count)
                                .field(NormV2::note)
                                .migration(path(ClassId.of(702), 1, 2, new NormUpcaster()))
                                .build();
                    }

                    private static SchemaDefinition moneyV1Definition() {
                        FieldAccessor<MoneyMigV1, AmtVal> amount = MoneyMigV1::getAmount;
                        return SchemaDefinition.builder(MoneyMigV1.class)
                                .classId(ClassId.of(703))
                                .field(field(MoneyMigV1.class, "amount"), amount)
                                .adapter(amount, new OpaqueMigAdapter(1))
                                .build();
                    }

                    private static SchemaDefinition moneyV2Definition() {
                        FieldAccessor<MoneyMigV2, AmtVal> amount = MoneyMigV2::getAmount;
                        return SchemaDefinition.builder(MoneyMigV2.class)
                                .classId(ClassId.of(703))
                                .field(field(MoneyMigV2.class, "amount"), amount)
                                .adapter(amount, new OpaqueMigAdapter(2))
                                .migration(path(ClassId.of(703), 1, 2, new MoneyUpcaster()))
                                .build();
                    }

                    private static SchemaDefinition moneyBadV1Definition() {
                        FieldAccessor<MoneyBadV1, AmtVal> amount = MoneyBadV1::getAmount;
                        return SchemaDefinition.builder(MoneyBadV1.class)
                                .classId(ClassId.of(704))
                                .field(field(MoneyBadV1.class, "amount"), amount)
                                .adapter(amount, new OpaqueMigAdapter(1))
                                .build();
                    }

                    private static SchemaDefinition moneyBadV2Definition() {
                        FieldAccessor<MoneyBadV2, AmtVal> amount = MoneyBadV2::getAmount;
                        return SchemaDefinition.builder(MoneyBadV2.class)
                                .classId(ClassId.of(704))
                                .field(field(MoneyBadV2.class, "amount"), amount)
                                .adapter(amount, new OpaqueMigAdapter(2))
                                .migration(path(ClassId.of(704), 1, 2, new MoneyBadUpcaster()))
                                .build();
                    }

                    private static SchemaDefinition autoV1Definition() {
                        return SchemaDefinition.builder(AutoV1.class)
                                .classId(ClassId.of(902))
                                .field(field(AutoV1.class, "name"), AutoV1::getName)
                                .build();
                    }

                    private static SchemaDefinition autoV2WithSteppedPathDefinition() {
                        return SchemaDefinition.builder(AutoV2.class)
                                .classId(ClassId.of(902))
                                .field(field(AutoV2.class, "name"), AutoV2::getName)
                                .field(field(AutoV2.class, "extra"), AutoV2::getExtra)
                                .migration(path(ClassId.of(902), 1, 2,
                                        new Conv(ClassId.of(902), 1, 2, "auto-step", 0)))
                                .build();
                    }

                    private static void expectContext(String key, Oid oid, Runnable action) {
                        try {
                            action.run();
                            print(key + ".code", "none");
                        } catch (SchemaException failure) {
                            SchemaException.Context context = failure.context();
                            print(key + ".code", failure.code().name());
                            print(key + ".source", context == null ? "null" : context.sourceVersion());
                            print(key + ".target", context == null ? "null" : context.targetVersion());
                            print(key + ".upcaster", context == null || context.upcasterId() == null
                                    ? "null" : context.upcasterId().value());
                            print(key + ".oidOk", context != null && oid.equals(context.oid()));
                        }
                    }

                    private static void expect(String key, Runnable action) {
                        try {
                            action.run();
                            print(key, "none");
                        } catch (OzimdbException failure) {
                            print(key, failure.code().name());
                        }
                    }

                    public static final class Conv implements Upcaster {

                        public static final Map<String, Integer> COUNTS = new HashMap<>();

                        private final ClassId classId;
                        private final int from;
                        private final int to;
                        private final String id;
                        private final int mode;

                        public Conv(ClassId classId, int from, int to, String id, int mode) {
                            this.classId = classId;
                            this.from = from;
                            this.to = to;
                            this.id = id;
                            this.mode = mode;
                        }

                        public static int count(String id) {
                            return COUNTS.getOrDefault(id, 0);
                        }

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of(id);
                        }

                        @Override
                        public ClassId classId() {
                            return classId;
                        }

                        @Override
                        public int fromVersion() {
                            return from;
                        }

                        @Override
                        public int toVersion() {
                            return to;
                        }

                        @Override
                        public IRObject upgrade(IRObject source) {
                            COUNTS.merge(id, 1, Integer::sum);
                            IRValue raw = source.fields().get(FieldId.of(1));
                            return switch (mode) {
                                case 0 -> new IRObject(classId, to, Map.of(FieldId.of(1),
                                        new IRValue.IntegralValue(IRValue.IntegralWidth.INT,
                                                (int) ((IRValue.IntegralValue) raw).value())));
                                case 1, 2 -> new IRObject(classId, to, Map.of(FieldId.of(1),
                                        new IRValue.StringValue(
                                                String.valueOf(((IRValue.IntegralValue) raw).value()))));
                                case 3 -> new IRObject(classId, to, Map.of(FieldId.of(1),
                                        new IRValue.IntegralValue(IRValue.IntegralWidth.LONG,
                                                ((IRValue.IntegralValue) raw).value())));
                                case 4 -> new IRObject(classId, to, Map.of(FieldId.of(1),
                                        new IRValue.IntegralValue(IRValue.IntegralWidth.LONG,
                                                Long.parseLong(((IRValue.StringValue) raw).value()))));
                                default -> throw new IllegalStateException("Unknown Conv mode " + mode);
                            };
                        }
                    }

                    public static final class BadUpcaster implements Upcaster {

                        private final ClassId classId;
                        private final String id;
                        private final int mode;

                        public BadUpcaster(ClassId classId, String id, int mode) {
                            this.classId = classId;
                            this.id = id;
                            this.mode = mode;
                        }

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of(id);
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
                            IRValue intNine = new IRValue.IntegralValue(IRValue.IntegralWidth.INT, 9);
                            return switch (mode) {
                                case 0 -> source;
                                case 1 -> new IRObject(ClassId.of(999), 2, Map.of(FieldId.of(1), intNine));
                                case 2 -> new IRObject(classId, 2, Map.of());
                                case 3 -> new IRObject(classId, 2, Map.of(
                                        FieldId.of(1), intNine,
                                        FieldId.of(99), new IRValue.StringValue("extra")));
                                case 4 -> new IRObject(classId, 2, Map.of(FieldId.of(1),
                                        new IRValue.StringValue("9")));
                                case 5 -> throw new IllegalStateException("boom");
                                case 6 -> null;
                                case 7 -> new IRObject(classId, 3, Map.of(FieldId.of(1), intNine));
                                default -> throw new IllegalStateException("Unknown BadUpcaster mode " + mode);
                            };
                        }
                    }

                    public static final class GapUpcaster implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("gap-2-3");
                        }

                        @Override
                        public ClassId classId() {
                            return ClassId.of(404);
                        }

                        @Override
                        public int fromVersion() {
                            return 2;
                        }

                        @Override
                        public int toVersion() {
                            return 3;
                        }

                        @Override
                        public IRObject upgrade(IRObject source) {
                            Map<FieldId, IRValue> fields = new java.util.LinkedHashMap<>();
                            fields.put(FieldId.of(1), source.fields().get(FieldId.of(1)));
                            long count = ((IRValue.IntegralValue) source.fields().get(FieldId.of(2))).value();
                            fields.put(FieldId.of(2), new IRValue.StringValue(String.valueOf(count)));
                            fields.put(FieldId.of(3), source.fields().get(FieldId.of(3)));
                            return new IRObject(source.classId(), 3, fields);
                        }
                    }

                    public static final class CycleUpcaster implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("cycle-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return ClassId.of(602);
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
                            Map<FieldId, IRValue> fields = new java.util.LinkedHashMap<>();
                            fields.put(FieldId.of(1), source.fields().get(FieldId.of(1)));
                            fields.put(FieldId.of(2), source.fields().get(FieldId.of(2)));
                            long value = ((IRValue.IntegralValue) source.fields().get(FieldId.of(3))).value();
                            fields.put(FieldId.of(3), new IRValue.IntegralValue(
                                    IRValue.IntegralWidth.INT, (int) value));
                            return new IRObject(source.classId(), 2, fields);
                        }
                    }

                    public static final class GoodRefUpcaster implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("refgood-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return ClassId.of(605);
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
                            Map<FieldId, IRValue> fields = new java.util.LinkedHashMap<>();
                            fields.put(FieldId.of(1), source.fields().get(FieldId.of(2)));
                            fields.put(FieldId.of(2), source.fields().get(FieldId.of(2)));
                            long value = ((IRValue.IntegralValue) source.fields().get(FieldId.of(3))).value();
                            fields.put(FieldId.of(3), new IRValue.IntegralValue(
                                    IRValue.IntegralWidth.INT, (int) value));
                            return new IRObject(source.classId(), 2, fields);
                        }
                    }

                    public static final class BadRefUpcaster implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("refbad-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return ClassId.of(606);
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
                            Map<FieldId, IRValue> fields = new java.util.LinkedHashMap<>();
                            fields.put(FieldId.of(1), source.fields().get(FieldId.of(1)));
                            fields.put(FieldId.of(2), source.fields().get(FieldId.of(2)));
                            long value = ((IRValue.IntegralValue) source.fields().get(FieldId.of(3))).value();
                            fields.put(FieldId.of(3), new IRValue.IntegralValue(
                                    IRValue.IntegralWidth.INT, (int) value));
                            return new IRObject(source.classId(), 2, fields);
                        }
                    }

                    public static final class RepairUpcaster implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("rep-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return ClassId.of(701);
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
                            Map<FieldId, IRValue> fields = new java.util.LinkedHashMap<>();
                            fields.put(FieldId.of(1), source.fields().get(FieldId.of(1)));
                            long count = ((IRValue.IntegralValue) source.fields().get(FieldId.of(2))).value();
                            fields.put(FieldId.of(2), new IRValue.IntegralValue(
                                    IRValue.IntegralWidth.INT, (int) count));
                            fields.put(FieldId.of(3), new IRValue.StringValue("migrated"));
                            return new IRObject(source.classId(), 2, fields);
                        }
                    }

                    public static final class NormUpcaster implements Upcaster {

                        public static int calls;

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("norm-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return ClassId.of(702);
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
                            calls++;
                            Map<FieldId, IRValue> fields = new java.util.LinkedHashMap<>();
                            fields.put(FieldId.of(1), source.fields().get(FieldId.of(1)));
                            long count = ((IRValue.IntegralValue) source.fields().get(FieldId.of(2))).value();
                            fields.put(FieldId.of(2), new IRValue.IntegralValue(
                                    IRValue.IntegralWidth.INT, (int) count));
                            fields.put(FieldId.of(3), new IRValue.StringValue("x"));
                            return new IRObject(source.classId(), 2, fields);
                        }
                    }

                    public static final class OpaqueMigAdapter implements TypeAdapter<AmtVal> {

                        private final int version;

                        public OpaqueMigAdapter(int version) {
                            this.version = version;
                        }

                        @Override
                        public AdapterId id() {
                            return AdapterId.of("mig-opaque");
                        }

                        @Override
                        public int version() {
                            return version;
                        }

                        @Override
                        public IRValue encode(AmtVal value) {
                            String payload = version == 2 ? "EUR:" + value.getText() : value.getText();
                            return new IRValue.OpaqueValue(id(), version,
                                    payload.getBytes(StandardCharsets.UTF_8));
                        }

                        @Override
                        public AmtVal decode(IRValue value) {
                            String text = new String(
                                    ((IRValue.OpaqueValue) value).value(), StandardCharsets.UTF_8);
                            return new AmtVal(text.startsWith("EUR:") ? text.substring(4) : text);
                        }
                    }

                    public static final class MoneyUpcaster implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("money-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return ClassId.of(703);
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
                            IRValue.OpaqueValue opaque =
                                    (IRValue.OpaqueValue) source.fields().get(FieldId.of(1));
                            String text = new String(opaque.value(), StandardCharsets.UTF_8);
                            return new IRObject(source.classId(), 2, Map.of(FieldId.of(1),
                                    new IRValue.OpaqueValue(AdapterId.of("mig-opaque"), 2,
                                            ("EUR:" + text).getBytes(StandardCharsets.UTF_8))));
                        }
                    }

                    public static final class MoneyBadUpcaster implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("money-bad-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return ClassId.of(704);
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
                            return new IRObject(source.classId(), 2, source.fields());
                        }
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
        Map<String, String> sources = new java.util.LinkedHashMap<>();
        String base = "org/ozimdb/test/migrationpath/";
        sources.put(base + "DirV1.java", longClass("DirV1"));
        sources.put(base + "DirV2.java", intClass("DirV2"));
        sources.put(base + "DirV3.java", stringClass("DirV3"));
        sources.put(base + "CompV1.java", longClass("CompV1"));
        sources.put(base + "CompV2.java", intClass("CompV2"));
        sources.put(base + "CompV3.java", stringClass("CompV3"));
        sources.put(base + "SoloV1.java", longClass("SoloV1"));
        sources.put(base + "SoloV2.java", intClass("SoloV2"));
        sources.put(base + "SoloV3.java", stringClass("SoloV3"));
        sources.put(base + "AmbV1.java", longClass("AmbV1"));
        sources.put(base + "AmbV2.java", intClass("AmbV2"));
        sources.put(base + "AmbV3.java", stringClass("AmbV3"));
        sources.put(base + "AmbV4.java", longClass("AmbV4"));
        sources.put(base + "BadV1.java", longClass("BadV1"));
        sources.put(base + "BadV2.java", intClass("BadV2"));
        sources.put(base + "MidV1.java", longClass("MidV1"));
        sources.put(base + "MidV2.java", intClass("MidV2"));
        sources.put(base + "MidV3.java", stringClass("MidV3"));
        sources.put(base + "MissV1.java", longClass("MissV1"));
        sources.put(base + "MissV2.java", intClass("MissV2"));
        sources.put(base + "Other.java", labelClass("Other"));
        sources.put(base + "NewBad.java", intClass("NewBad"));
        sources.put(base + "GapV1.java", gapV1Class());
        sources.put(base + "GapV2.java", gapV2Class());
        sources.put(base + "GapV3.java", gapV3Class());
        sources.put(base + "AfterV1.java", longClass("AfterV1"));
        sources.put(base + "AfterV2.java", intClass("AfterV2"));
        sources.put(base + "AfterV3.java", afterV3Class());
        sources.put(base + "RootCyc.java", rootCycClass());
        sources.put(base + "ChildV1.java", childV1Class());
        sources.put(base + "ChildV2.java", childV2Class());
        sources.put(base + "TargetMigA.java", labelClass("TargetMigA"));
        sources.put(base + "TargetMigB.java", labelClass("TargetMigB"));
        sources.put(base + "RefGoodV1.java",
                refHolderClass("RefGoodV1", "TargetMigA", "long", "long"));
        sources.put(base + "RefGoodV2.java",
                refHolderClass("RefGoodV2", "TargetMigB", "int", "int"));
        sources.put(base + "RefBadV1.java",
                refHolderClass("RefBadV1", "TargetMigA", "long", "long"));
        sources.put(base + "RefBadV2.java",
                refHolderClass("RefBadV2", "TargetMigB", "int", "int"));
        sources.put(base + "SharedRoot.java", sharedRootClass());
        sources.put(base + "SharedRootV2.java", sharedRootV2Class());
        sources.put(base + "SharedChildV1.java", longClass("SharedChildV1"));
        sources.put(base + "SharedChildV2.java", intClass("SharedChildV2"));
        sources.put(base + "RepV1.java", repV1Class());
        sources.put(base + "RepV2.java", repV2Class());
        sources.put(base + "NormV1.java", normV1Class());
        sources.put(base + "NormV2.java", normV2Class());
        sources.put(base + "AmtVal.java", amtValClass());
        sources.put(base + "MoneyMigV1.java", moneyClass("MoneyMigV1"));
        sources.put(base + "MoneyMigV2.java", moneyClass("MoneyMigV2"));
        sources.put(base + "MoneyBadV1.java", moneyClass("MoneyBadV1"));
        sources.put(base + "MoneyBadV2.java", moneyClass("MoneyBadV2"));
        sources.put(base + "AbortV1.java", longClass("AbortV1"));
        sources.put(base + "AbortV2.java", intClass("AbortV2"));
        sources.put(base + "DupV1.java", longClass("DupV1"));
        sources.put(base + "DupV2.java", intClass("DupV2"));
        sources.put(base + "DupV3.java", stringClass("DupV3"));
        sources.put(base + "AutoV1.java", autoV1Class());
        sources.put(base + "AutoV2.java", autoV2Class());
        sources.put(base + "MigrationMain.java", mainClass());
        return sources;
    }
}
