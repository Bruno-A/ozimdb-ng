package org.ozimdb.storage;

import java.util.Map;

/**
 * The inline sources of the omission/final-field/constructor/adapter fidelity
 * engine fixture of ticket 15.
 *
 * <p>The fixture is a plain class-path consumer of the public API. It drives
 * registration-time omission resolution and hydration-time fidelity checks
 * through the real engine across commit/close/reopen and prints the
 * contract-level observations its acceptance suite pins.</p>
 */
final class OmissionFidelityFixtureSources {

    private OmissionFidelityFixtureSources() {
    }

    static String pointRecordClass() {
        return """
                package org.ozimdb.test.omission;

                public record PointRec(String name, int x) {
                }
                """;
    }

    static String trioRecordClass() {
        return """
                package org.ozimdb.test.omission;

                public record TrioRec(String a, String b, String c) {
                }
                """;
    }

    static String trioAnnotatedClass() {
        return """
                package org.ozimdb.test.omission;

                import org.ozim.db.api.schema.Transient;

                public record TrioAnnotated(@Transient String a, String b, String c) {
                }
                """;
    }

    static String secretsClass() {
        return """
                package org.ozimdb.test.omission;

                import org.ozim.db.api.schema.Transient;

                public final class Secrets {

                    public static String STATIC_VALUE;
                    public static volatile int hiddenCalls;

                    private String name;
                    private transient String keyword;
                    @Transient
                    private String annotated;
                    private String hidden;
                    private Secrets selfRef;
                    private transient final String token = "t0";
                    private int score;

                    public Secrets() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public String getKeyword() {
                        return keyword;
                    }

                    public void setKeyword(String keyword) {
                        this.keyword = keyword;
                    }

                    public String getAnnotated() {
                        return annotated;
                    }

                    public void setAnnotated(String annotated) {
                        this.annotated = annotated;
                    }

                    @Transient
                    public String getHidden() {
                        hiddenCalls++;
                        return hidden;
                    }

                    public void setHidden(String hidden) {
                        this.hidden = hidden;
                    }

                    public Secrets getSelfRef() {
                        throw new IllegalStateException("omitted getter invoked");
                    }

                    public void setSelfRef(Secrets selfRef) {
                        this.selfRef = selfRef;
                    }

                    public String getToken() {
                        return token;
                    }

                    public int getScore() {
                        return score;
                    }

                    public void setScore(int score) {
                        this.score = score;
                    }

                    public static String getStaticValue() {
                        return STATIC_VALUE;
                    }
                }
                """;
    }

    static String finalsClass() {
        return """
                package org.ozimdb.test.omission;

                public final class Finals {

                    private final String first;
                    private final int second;
                    private String mutable;

                    public Finals() {
                        first = "";
                        second = 0;
                    }

                    public String getFirst() {
                        return first;
                    }

                    public int getSecond() {
                        return second;
                    }

                    public String getMutable() {
                        return mutable;
                    }

                    public void setMutable(String mutable) {
                        this.mutable = mutable;
                    }
                }
                """;
    }

    static String finalAllowedClass() {
        return """
                package org.ozimdb.test.omission;

                import org.ozim.db.api.schema.Transient;

                public final class FinalAllowed {

                    private String name;
                    private transient final String token = "t";
                    @Transient
                    private final String annotated = "a";
                    private final String programmatic = "p";

                    public FinalAllowed() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public String getProgrammatic() {
                        return programmatic;
                    }
                }
                """;
    }

    static String docClass() {
        return """
                package org.ozimdb.test.omission;

                public final class Doc {

                    private String name;

                    public Doc() {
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

    static String childPojoClass() {
        return """
                package org.ozimdb.test.omission;

                public class ChildPojo {

                    private String name;

                    public ChildPojo() {
                    }

                    public ChildPojo(String name) {
                        this.name = name;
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

    static String normalizingRecordClass() {
        return """
                package org.ozimdb.test.omission;

                public record NormalizingRec(String name) {

                    public static volatile boolean normalize;
                    public static volatile int constructions;

                    public NormalizingRec {
                        constructions++;
                        if (normalize && name != null) {
                            name = name.toUpperCase(java.util.Locale.ROOT);
                        }
                    }
                }
                """;
    }

    static String childMutatorRecordClass() {
        return """
                package org.ozimdb.test.omission;

                public record ChildMutatorRec(ChildPojo child) {

                    public static volatile boolean mutate;
                    public static volatile int constructions;

                    public ChildMutatorRec {
                        constructions++;
                        if (mutate && child != null) {
                            child.setName("mutated");
                        }
                    }
                }
                """;
    }

    static String tokenClass() {
        return """
                package org.ozimdb.test.omission;

                public final class Token {

                    private String text;

                    public Token() {
                    }

                    public Token(String text) {
                        this.text = text;
                    }

                    public String getText() {
                        return text;
                    }

                    public void setText(String text) {
                        this.text = text;
                    }
                }
                """;
    }

    static String tokenAdapterClass() {
        return """
                package org.ozimdb.test.omission;

                import java.nio.charset.StandardCharsets;
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.schema.IRValue;

                public final class TokenAdapter implements TypeAdapter<Token> {

                    public static volatile int encodeCalls;
                    public static volatile int decodeCalls;

                    private final int mode;

                    public TokenAdapter(int mode) {
                        this.mode = mode;
                    }

                    public static TokenAdapter good() {
                        return new TokenAdapter(0);
                    }

                    public static TokenAdapter brokenDecode() {
                        return new TokenAdapter(1);
                    }

                    public static TokenAdapter hiddenOid() {
                        return new TokenAdapter(2);
                    }

                    public static TokenAdapter wrongType() {
                        return new TokenAdapter(3);
                    }

                    public static TokenAdapter version2() {
                        return new TokenAdapter(4);
                    }

                    @Override
                    public AdapterId id() {
                        return AdapterId.of(mode == 2 ? "omission-hidden" : mode == 3 ? "omission-wrong" : "omission-token");
                    }

                    @Override
                    public int version() {
                        return mode == 4 ? 2 : 1;
                    }

                    @Override
                    public org.ozim.db.api.schema.SchemaType schemaType() {
                        return mode == 3
                                ? org.ozim.db.api.schema.SchemaType.SimpleType.STRING
                                : org.ozim.db.api.schema.SchemaType.SimpleType.OPAQUE;
                    }

                    @Override
                    public IRValue encode(Token value) {
                        encodeCalls++;
                        if (mode == 2) {
                            return new IRValue.OidReference(Oid.of(1));
                        }
                        if (mode == 3) {
                            return new IRValue.IntegralValue(IRValue.IntegralWidth.INT, 3);
                        }
                        byte[] bytes = value.getText().getBytes(StandardCharsets.UTF_8);
                        return new IRValue.OpaqueValue(id(), version(), bytes);
                    }

                    @Override
                    public Token decode(IRValue value) {
                        decodeCalls++;
                        String text = new String(((IRValue.OpaqueValue) value).value(), StandardCharsets.UTF_8);
                        if (mode == 1) {
                            text = text + "!";
                        }
                        return new Token(text);
                    }
                }
                """;
    }

    static String vaultClass() {
        return """
                package org.ozimdb.test.omission;

                public final class Vault {

                    private Token token;
                    private String name;

                    public Vault() {
                    }

                    public Token getToken() {
                        return token;
                    }

                    public void setToken(Token token) {
                        this.token = token;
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

    static String adaptedRecordClass() {
        return """
                package org.ozimdb.test.omission;

                public record AdaptedRec(Token token, String name) {

                    public static volatile boolean normalize;
                    public static volatile int constructions;

                    public AdaptedRec {
                        constructions++;
                        if (normalize && token != null) {
                            token = new Token(token.getText().toUpperCase(java.util.Locale.ROOT));
                        }
                    }
                }
                """;
    }

    static String baseHoldClass() {
        return """
                package org.ozimdb.test.omission;

                import org.ozim.db.api.schema.Transient;

                public class BaseHold {

                    private String name;
                    @Transient
                    private String secret;

                    public BaseHold() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public String getSecret() {
                        return secret;
                    }

                    public void setSecret(String secret) {
                        this.secret = secret;
                    }
                }
                """;
    }

    static String subHoldClass() {
        return """
                package org.ozimdb.test.omission;

                public final class SubHold extends BaseHold {

                    private String extra;

                    public SubHold() {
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

    static String basePlainClass() {
        return """
                package org.ozimdb.test.omission;

                public class BasePlain {

                    private String name;

                    public BasePlain() {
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

    static String subTransientClass() {
        return """
                package org.ozimdb.test.omission;

                import org.ozim.db.api.schema.Transient;

                public final class SubTransient extends BasePlain {

                    public SubTransient() {
                    }

                    @Transient
                    @Override
                    public String getName() {
                        return super.getName();
                    }
                }
                """;
    }

    static String baseAnnoClass() {
        return """
                package org.ozimdb.test.omission;

                import org.ozim.db.api.schema.Transient;

                public class BaseAnno {

                    private String name;

                    public BaseAnno() {
                    }

                    @Transient
                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }
                }
                """;
    }

    static String subPlainClass() {
        return """
                package org.ozimdb.test.omission;

                public final class SubPlain extends BaseAnno {

                    public SubPlain() {
                    }

                    @Override
                    public String getName() {
                        return super.getName();
                    }
                }
                """;
    }

    static String baseNamedClass() {
        return """
                package org.ozimdb.test.omission;

                public class BaseNamed {

                    private String name;

                    public BaseNamed() {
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

    static String subHiddenClass() {
        return """
                package org.ozimdb.test.omission;

                public final class SubHidden extends BaseNamed {

                    private String name;

                    public SubHidden() {
                    }

                    public String getOwnName() {
                        return name;
                    }

                    public void setOwnName(String name) {
                        this.name = name;
                    }
                }
                """;
    }

    static String specialChildClass() {
        return """
                package org.ozimdb.test.omission;

                public final class SpecialChild extends ChildPojo {

                    public SpecialChild() {
                    }

                    public SpecialChild(String name) {
                        super(name);
                    }
                }
                """;
    }

    static String baseHolderClass() {
        return """
                package org.ozimdb.test.omission;

                public class BaseHolder {

                    private ChildPojo value;

                    public BaseHolder() {
                    }

                    public ChildPojo getValue() {
                        return value;
                    }

                    public void setValue(ChildPojo value) {
                        this.value = value;
                    }
                }
                """;
    }

    static String subHolderClass() {
        return """
                package org.ozimdb.test.omission;

                public final class SubHolder extends BaseHolder {

                    public SubHolder() {
                    }

                    @Override
                    public SpecialChild getValue() {
                        return (SpecialChild) super.getValue();
                    }
                }
                """;
    }

    static String subHolderTransientClass() {
        return """
                package org.ozimdb.test.omission;

                import org.ozim.db.api.schema.Transient;

                public final class SubHolderTransient extends BaseHolder {

                    public SubHolderTransient() {
                    }

                    @Transient
                    @Override
                    public SpecialChild getValue() {
                        return (SpecialChild) super.getValue();
                    }
                }
                """;
    }

    static String outerClass() {
        return """
                package org.ozimdb.test.omission;

                public final class Outer {

                    public final class Inner {

                        private String name;

                        public Inner() {
                        }

                        public String getName() {
                            return name;
                        }
                    }
                }
                """;
    }

    static String stringAdapterClass() {
        return """
                package org.ozimdb.test.omission;

                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.adapter.TypeAdapter;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.SchemaType;

                public final class StringAdapter implements TypeAdapter<String> {

                    public StringAdapter() {
                    }

                    @Override
                    public AdapterId id() {
                        return AdapterId.of("omission-string");
                    }

                    @Override
                    public int version() {
                        return 1;
                    }

                    @Override
                    public SchemaType schemaType() {
                        return SchemaType.SimpleType.STRING;
                    }

                    @Override
                    public IRValue encode(String value) {
                        return new IRValue.StringValue(value);
                    }

                    @Override
                    public String decode(IRValue value) {
                        return ((IRValue.StringValue) value).value();
                    }
                }
                """;
    }

    static String mainClass() {
        return """
                package org.ozimdb.test.omission;

                import java.lang.reflect.Field;
                import java.net.URL;
                import java.net.URLClassLoader;
                import java.nio.file.Files;
                import java.nio.file.Path;
                import java.security.KeyPair;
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
                import org.ozim.db.api.exception.SchemaException;
                import org.ozim.db.api.integrity.IntegrityConfig;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.KeyId;
                import org.ozim.db.api.integrity.SigningKey;
                import org.ozim.db.api.integrity.VerificationKey;
                import org.ozim.db.api.schema.SchemaDefinition;

                public final class OmissionMain {

                    private static final KeyId KEY_ID = KeyId.of("omission-key");

                    private static Path directory;
                    private static KeyPair keyPair;
                    private static final Map<String, String> options = new HashMap<>();

                    private OmissionMain() {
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
                        String scenario = options.getOrDefault("scenario", "accessoronly");
                        try {
                            switch (scenario) {
                                case "accessoronly" -> accessorOnly();
                                case "omission" -> omission();
                                case "recordomission" -> recordOmission();
                                case "finals" -> finals();
                                case "rebind" -> rebind();
                                case "normalization" -> normalization();
                                case "adapters" -> adapters();
                                case "inheritance" -> inheritance();
                                default -> throw new IllegalArgumentException("Unknown scenario " + scenario);
                            }
                            print("scenario.ok", "true");
                        } catch (RuntimeException failure) {
                            print("scenario.ok", "false");
                            print("scenario.failure", failure);
                            throw failure;
                        }
                    }

                    private static void accessorOnly() {
                        Oid[] oid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(accessorOnlyPoint());
                                oid[0] = tx.persist(new PointRec("ada", 7));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(accessorOnlyPoint());
                                PointRec loaded = tx.get(oid[0], PointRec.class);
                                print("accessoronly.name", loaded.name());
                                print("accessoronly.x", loaded.x());
                                tx.rollback();
                            }
                        }
                    }

                    private static void omission() {
                        Oid[] oid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("errors.persistKeyword", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Secrets.class)
                                                .field(field(Secrets.class, "keyword"), Secrets::getKeyword)
                                                .build()));
                                expect("errors.persistAnnotated", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Secrets.class)
                                                .field(field(Secrets.class, "annotated"), Secrets::getAnnotated)
                                                .build()));
                                expect("errors.persistHidden", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Secrets.class)
                                                .field(field(Secrets.class, "hidden"), Secrets::getHidden)
                                                .build()));
                                expect("errors.persistStatic", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Secrets.class)
                                                .field(field(Secrets.class, "STATIC_VALUE"), Secrets::getName)
                                                .build()));
                                expect("errors.persistedAndTransient", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Secrets.class)
                                                .field(field(Secrets.class, "name"), Secrets::getName)
                                                .transientField(field(Secrets.class, "name"), Secrets::getName)
                                                .build()));
                                expect("errors.adapterOnTransient", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Secrets.class)
                                                .transientField(field(Secrets.class, "keyword"), Secrets::getKeyword)
                                                .adapter(Secrets::getKeyword, new StringAdapter())
                                                .build()));
                                expect("errors.accessorOnlyPojo", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Secrets.class)
                                                .field(Secrets::getName)
                                                .build()));
                                expect("errors.accessorOnlyTransientPojo", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Secrets.class)
                                                .transientField(Secrets::getKeyword)
                                                .build()));
                                expect("errors.incompatiblePairing", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Secrets.class)
                                                .field(field(Secrets.class, "name"), Secrets::getScore)
                                                .build()));
                                expect("errors.consistentMarkers", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Secrets.class)
                                                .field(field(Secrets.class, "name"), Secrets::getName)
                                                .transientField(field(Secrets.class, "keyword"), Secrets::getKeyword)
                                                .transientField(field(Secrets.class, "annotated"), Secrets::getAnnotated)
                                                .build()));
                                tx.rollback();
                            }
                        }
                        Secrets.hiddenCalls = 0;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(secretsDefinition());
                                Secrets secrets = new Secrets();
                                secrets.setName("ada");
                                secrets.setKeyword("k1");
                                secrets.setAnnotated("a1");
                                secrets.setHidden("h1");
                                secrets.setSelfRef(secrets);
                                oid[0] = tx.persist(secrets);
                                tx.commit();
                            }
                        }
                        print("omission.hiddenCallsAfterPersist", Secrets.hiddenCalls);
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(secretsDefinition());
                                Secrets loaded = tx.get(oid[0], Secrets.class);
                                print("omission.name", loaded.getName());
                                print("omission.keyword", loaded.getKeyword());
                                print("omission.annotated", loaded.getAnnotated());
                                print("omission.hidden", loaded.getHidden());
                                print("omission.token", loaded.getToken());
                                tx.rollback();
                            }
                        }
                        print("omission.hiddenCallsAfterLoad", Secrets.hiddenCalls);
                    }

                    private static void recordOmission() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expectMessage("errors.partial", () -> tx.schemas().register(
                                        SchemaDefinition.builder(TrioRec.class)
                                                .field(field(TrioRec.class, "a"), TrioRec::a)
                                                .field(field(TrioRec.class, "b"), TrioRec::b)
                                                .build()));
                                expectMessage("errors.onlyA", () -> tx.schemas().register(
                                        SchemaDefinition.builder(TrioRec.class)
                                                .field(field(TrioRec.class, "a"), TrioRec::a)
                                                .build()));
                                expectMessage("errors.annotatedComponent", () -> tx.schemas().register(
                                        SchemaDefinition.builder(TrioAnnotated.class)
                                                .field(field(TrioAnnotated.class, "a"), TrioAnnotated::a)
                                                .field(field(TrioAnnotated.class, "b"), TrioAnnotated::b)
                                                .field(field(TrioAnnotated.class, "c"), TrioAnnotated::c)
                                                .build()));
                                expectMessage("errors.transientComponent", () -> tx.schemas().register(
                                        SchemaDefinition.builder(TrioRec.class)
                                                .field(field(TrioRec.class, "a"), TrioRec::a)
                                                .field(field(TrioRec.class, "b"), TrioRec::b)
                                                .transientField(field(TrioRec.class, "c"), TrioRec::c)
                                                .build()));
                                expectMessage("errors.accessorOnlyTransient", () -> tx.schemas().register(
                                        SchemaDefinition.builder(TrioRec.class)
                                                .field(TrioRec::a)
                                                .field(TrioRec::b)
                                                .transientField(TrioRec::c)
                                                .build()));
                                expect("errors.crossWired", () -> tx.schemas().register(
                                        SchemaDefinition.builder(TrioRec.class)
                                                .field(field(TrioRec.class, "a"), TrioRec::b)
                                                .field(field(TrioRec.class, "b"), TrioRec::b)
                                                .field(field(TrioRec.class, "c"), TrioRec::c)
                                                .build()));
                                expect("errors.accessorOnlyLambda", () -> tx.schemas().register(
                                        SchemaDefinition.builder(TrioRec.class)
                                                .field(trio -> trio.a())
                                                .field(field(TrioRec.class, "b"), TrioRec::b)
                                                .field(field(TrioRec.class, "c"), TrioRec::c)
                                                .build()));
                                expect("errors.mixedForms", () -> tx.schemas().register(
                                        SchemaDefinition.builder(TrioRec.class)
                                                .field(field(TrioRec.class, "a"), TrioRec::a)
                                                .field(TrioRec::b)
                                                .field(field(TrioRec.class, "c"), TrioRec::c)
                                                .build()));
                                tx.rollback();
                            }
                        }
                    }

                    private static void finals() {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expectFinals("errors.twoFinals", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Finals.class)
                                                .field(field(Finals.class, "first"), Finals::getFirst)
                                                .field(field(Finals.class, "second"), Finals::getSecond)
                                                .field(field(Finals.class, "mutable"), Finals::getMutable)
                                                .build()));
                                expect("errors.finalWithAdapter", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Finals.class)
                                                .field(field(Finals.class, "first"), Finals::getFirst)
                                                .adapter(Finals::getFirst, new StringAdapter())
                                                .build()));
                                expect("errors.allowedFinals", () -> tx.schemas().register(
                                        SchemaDefinition.builder(FinalAllowed.class)
                                                .field(field(FinalAllowed.class, "name"), FinalAllowed::getName)
                                                .transientField(field(FinalAllowed.class, "programmatic"),
                                                        FinalAllowed::getProgrammatic)
                                                .build()));
                                tx.rollback();
                            }
                        }
                    }

                    private static void rebind() {
                        Oid[] oid = new Oid[1];
                        org.ozim.db.api.schema.ClassId[] classId = new org.ozim.db.api.schema.ClassId[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                org.ozim.db.api.schema.SchemaRegistration registration =
                                        tx.schemas().register(docDefinition());
                                classId[0] = registration.bindings().get(Doc.class);
                                Doc doc = new Doc();
                                doc.setName("original");
                                oid[0] = tx.persist(doc);
                                tx.commit();
                            }
                        }
                        Class<?> finalDoc = compileFinalDocVariant();
                        Field finalName = field(finalDoc, "name");
                        org.ozim.db.api.query.FieldAccessor<Object, Object> finalAccessor = instance -> {
                            try {
                                return finalDoc.getMethod("getName").invoke(instance);
                            } catch (ReflectiveOperationException exception) {
                                throw new IllegalStateException("variant accessor failed", exception);
                            }
                        };
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("rebind.finalCode", () -> tx.schemas().register(
                                        SchemaDefinition.builder((Class) finalDoc)
                                                .classId(classId[0])
                                                .field(finalName, finalAccessor)
                                                .build()));
                                tx.schemas().register(docDefinition());
                                Doc loaded = tx.get(oid[0], Doc.class);
                                print("rebind.name", loaded.getName());
                                tx.rollback();
                            }
                        }
                    }

                    private static Class<?> compileFinalDocVariant() {
                        try {
                            Path workspace = directory.getParent();
                            Path srcDir = workspace.resolve("variant-src/org/ozimdb/test/omission");
                            Files.createDirectories(srcDir);
                            Path src = srcDir.resolve("Doc.java");
                            Files.writeString(src,
                                    "package org.ozimdb.test.omission;\\n"
                                            + "public final class Doc {\\n"
                                            + "    private final String name = \\\"unset\\\";\\n"
                                            + "    public Doc() {\\n"
                                            + "    }\\n"
                                            + "    public String getName() {\\n"
                                            + "        return name;\\n"
                                            + "    }\\n"
                                            + "}\\n");
                            Path out = workspace.resolve("variant-classes");
                            Files.createDirectories(out);
                            javax.tools.JavaCompiler compiler =
                                    javax.tools.ToolProvider.getSystemJavaCompiler();
                            if (compiler == null) {
                                throw new IllegalStateException("No system Java compiler in the fixture JVM");
                            }
                            int rc = compiler.run(null, null, null,
                                    "--release", "17", "-d", out.toString(), src.toString());
                            if (rc != 0) {
                                throw new IllegalStateException("Final Doc variant compilation failed: " + rc);
                            }
                            URLClassLoader loader =
                                    new URLClassLoader(new URL[] {out.toUri().toURL()}, null);
                            return Class.forName("org.ozimdb.test.omission.Doc", false, loader);
                        } catch (java.io.IOException | ClassNotFoundException exception) {
                            throw new IllegalStateException("Final Doc variant unavailable", exception);
                        }
                    }

                    private static SchemaDefinition docDefinition() {
                        return SchemaDefinition.builder(Doc.class)
                                .field(field(Doc.class, "name"), Doc::getName)
                                .build();
                    }

                    private static void normalization() {
                        Oid[] recOid = new Oid[1];
                        Oid[] pointOid = new Oid[1];
                        Oid[] mutatorOid = new Oid[1];
                        NormalizingRec.normalize = false;
                        NormalizingRec.constructions = 0;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                int beforeRegister = NormalizingRec.constructions;
                                tx.schemas().register(normalizingDefinition(), pointDefinition());
                                print("normalize.registerConstructions",
                                        NormalizingRec.constructions - beforeRegister);
                                recOid[0] = tx.persist(new NormalizingRec("ada"));
                                pointOid[0] = tx.persist(new PointRec("p", 1));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(normalizingDefinition(), pointDefinition());
                                NormalizingRec.normalize = true;
                                int beforeFail = NormalizingRec.constructions;
                                expect("normalize.code", () -> tx.get(recOid[0], NormalizingRec.class));
                                print("normalize.failedConstructions",
                                        NormalizingRec.constructions - beforeFail);
                                expect("normalize.codeAgain", () -> tx.get(recOid[0], NormalizingRec.class));
                                print("normalize.totalConstructions",
                                        NormalizingRec.constructions - beforeFail);
                                PointRec unaffected = tx.get(pointOid[0], PointRec.class);
                                print("normalize.unaffected", unaffected.name() + "," + unaffected.x());
                                tx.rollback();
                            }
                        }
                        NormalizingRec.normalize = false;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(normalizingDefinition(), pointDefinition());
                                int before = NormalizingRec.constructions;
                                NormalizingRec loaded = tx.get(recOid[0], NormalizingRec.class);
                                print("normalize.plainValue", loaded.name());
                                print("normalize.plainConstructions", NormalizingRec.constructions - before);
                                NormalizingRec again = tx.get(recOid[0], NormalizingRec.class);
                                print("normalize.cachedSame", again == loaded);
                                print("normalize.cachedConstructions",
                                        NormalizingRec.constructions - before);
                                tx.rollback();
                            }
                        }
                        ChildMutatorRec.mutate = false;
                        ChildMutatorRec.constructions = 0;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                int beforeRegister = ChildMutatorRec.constructions;
                                tx.schemas().register(childMutatorDefinition(), childPojoDefinition());
                                print("normalize.mutatorRegisterConstructions",
                                        ChildMutatorRec.constructions - beforeRegister);
                                mutatorOid[0] = tx.persist(new ChildMutatorRec(new ChildPojo("kid")));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(childMutatorDefinition(), childPojoDefinition());
                                ChildMutatorRec.mutate = true;
                                expect("normalize.childCode", () -> tx.get(mutatorOid[0], ChildMutatorRec.class));
                                ChildMutatorRec.mutate = false;
                                print("normalize.childAfterDisarm",
                                        tx.get(mutatorOid[0], ChildMutatorRec.class).child().getName());
                                tx.rollback();
                            }
                        }
                    }

                    private static SchemaDefinition normalizingDefinition() {
                        return SchemaDefinition.builder(NormalizingRec.class)
                                .field(NormalizingRec::name)
                                .build();
                    }

                    private static SchemaDefinition pointDefinition() {
                        return SchemaDefinition.builder(PointRec.class)
                                .field(PointRec::name)
                                .field(PointRec::x)
                                .build();
                    }

                    private static SchemaDefinition childMutatorDefinition() {
                        return SchemaDefinition.builder(ChildMutatorRec.class)
                                .field(field(ChildMutatorRec.class, "child"), ChildMutatorRec::child)
                                .build();
                    }

                    private static SchemaDefinition childPojoDefinition() {
                        return SchemaDefinition.builder(ChildPojo.class)
                                .field(field(ChildPojo.class, "name"), ChildPojo::getName)
                                .build();
                    }

                    private static void adapters() {
                        Oid[] vaultOid = new Oid[1];
                        Oid[] adaptedOid = new Oid[1];
                        captureAttempt("adapters.hiddenOid", TokenAdapter.hiddenOid());
                        captureAttempt("adapters.wrongType", TokenAdapter.wrongType());
                        TokenAdapter.encodeCalls = 0;
                        TokenAdapter.decodeCalls = 0;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(vaultDefinition(TokenAdapter.good()));
                                print("adapters.registerAdapterCalls",
                                        TokenAdapter.encodeCalls + TokenAdapter.decodeCalls);
                                Vault vault = new Vault();
                                vault.setToken(new Token("ada"));
                                vault.setName("v1");
                                vaultOid[0] = tx.persist(vault);
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("adapters.versionMismatch", () -> tx.schemas().register(
                                        vaultDefinition(TokenAdapter.version2())));
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(vaultDefinition(TokenAdapter.brokenDecode()));
                                expect("adapters.brokenDecode", () -> tx.get(vaultOid[0], Vault.class));
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(vaultDefinition(TokenAdapter.good()));
                                print("adapters.goodToken", tx.get(vaultOid[0], Vault.class).getToken().getText());
                                tx.rollback();
                            }
                        }
                        AdaptedRec.normalize = false;
                        AdaptedRec.constructions = 0;
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(adaptedDefinition(TokenAdapter.good()));
                                adaptedOid[0] = tx.persist(new AdaptedRec(new Token("ada"), "a1"));
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                expect("adapters.normalizedAdapterMatching", () -> tx.schemas().register(
                                        SchemaDefinition.builder(AdaptedRec.class)
                                                .field(AdaptedRec::token)
                                                .field(AdaptedRec::name)
                                                .adapter(AdaptedRec::token, TokenAdapter.good())
                                                .build()));
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(adaptedDefinition(TokenAdapter.brokenDecode()));
                                AdaptedRec.normalize = true;
                                int beforeBroken = AdaptedRec.constructions;
                                expect("adapters.baselineFirst", () -> tx.get(adaptedOid[0], AdaptedRec.class));
                                print("adapters.baselineConstructions",
                                        AdaptedRec.constructions - beforeBroken);
                                AdaptedRec.normalize = false;
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(adaptedDefinition(TokenAdapter.good()));
                                AdaptedRec.normalize = true;
                                expect("adapters.normalizationAfterBaseline",
                                        () -> tx.get(adaptedOid[0], AdaptedRec.class));
                                AdaptedRec.normalize = false;
                                tx.rollback();
                            }
                        }
                    }

                    private static void captureAttempt(String key, TokenAdapter adapter) {
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(vaultDefinition(adapter));
                                Vault vault = new Vault();
                                vault.setToken(new Token("ada"));
                                vault.setName("bad");
                                expect(key, () -> tx.persist(vault));
                                tx.rollback();
                            }
                        }
                    }

                    private static SchemaDefinition vaultDefinition(TokenAdapter adapter) {
                        return SchemaDefinition.builder(Vault.class)
                                .field(field(Vault.class, "token"), Vault::getToken)
                                .field(field(Vault.class, "name"), Vault::getName)
                                .adapter(Vault::getToken, adapter)
                                .build();
                    }

                    private static SchemaDefinition adaptedDefinition(TokenAdapter adapter) {
                        return SchemaDefinition.builder(AdaptedRec.class)
                                .field(field(AdaptedRec.class, "token"), AdaptedRec::token)
                                .field(field(AdaptedRec.class, "name"), AdaptedRec::name)
                                .adapter(AdaptedRec::token, adapter)
                                .build();
                    }

                    private static void inheritance() {
                        Oid[] oid = new Oid[1];
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(baseHoldDefinition(), subHoldDefinition());
                                SubHold sub = new SubHold();
                                sub.setName("ada");
                                sub.setSecret("hidden");
                                sub.setExtra("x1");
                                oid[0] = tx.persist(sub);
                                tx.commit();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(baseHoldDefinition(), subHoldDefinition());
                                SubHold loaded = tx.get(oid[0], SubHold.class);
                                print("inheritance.name", loaded.getName());
                                print("inheritance.secret", loaded.getSecret());
                                print("inheritance.extra", loaded.getExtra());
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(basePlainDefinition());
                                expect("inheritance.transientOverride", () -> tx.schemas().register(
                                        SchemaDefinition.builder(SubTransient.class)
                                                .field(field(BasePlain.class, "name"), SubTransient::getName)
                                                .build()));
                                expect("inheritance.baseAnnotatedAccessor", () -> tx.schemas().register(
                                        SchemaDefinition.builder(BaseAnno.class)
                                                .field(field(BaseAnno.class, "name"), BaseAnno::getName)
                                                .build()));
                                expect("inheritance.overrideClearsAnnotation", () -> tx.schemas().register(
                                        baseAnnoEmptyDefinition(), subPlainDefinition()));
                                tx.schemas().register(baseNamedDefinition());
                                expect("inheritance.hiddenField", () -> tx.schemas().register(
                                        SchemaDefinition.builder(SubHidden.class)
                                                .field(field(SubHidden.class, "name"), SubHidden::getOwnName)
                                                .build()));
                                tx.schemas().register(childPojoDefinition());
                                tx.schemas().register(SchemaDefinition.builder(BaseHolder.class)
                                        .field(field(BaseHolder.class, "value"), BaseHolder::getValue)
                                        .build());
                                expect("inheritance.covariantBridge", () -> tx.schemas().register(
                                        SchemaDefinition.builder(SubHolder.class)
                                                .field(field(BaseHolder.class, "value"), SubHolder::getValue)
                                                .build()));
                                expect("inheritance.covariantTransient", () -> tx.schemas().register(
                                        SchemaDefinition.builder(SubHolderTransient.class)
                                                .field(field(BaseHolder.class, "value"), SubHolderTransient::getValue)
                                                .build()));
                                expect("inheritance.syntheticField", () -> tx.schemas().register(
                                        SchemaDefinition.builder(Outer.Inner.class)
                                                .field(field(Outer.Inner.class, "this$0"), Outer.Inner::getName)
                                                .build()));
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(baseAnnoEmptyDefinition());
                                expect("inheritance.baseRefUsesOverride", () -> tx.schemas().register(
                                        SchemaDefinition.builder(SubPlain.class)
                                                .field(field(BaseAnno.class, "name"), BaseAnno::getName)
                                                .build()));
                                tx.rollback();
                            }
                        }
                        try (Database database = open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(basePlainDefinition());
                                expect("inheritance.baseRefHitsTransientOverride", () -> tx.schemas().register(
                                        SchemaDefinition.builder(SubTransient.class)
                                                .field(field(BasePlain.class, "name"), BasePlain::getName)
                                                .build()));
                                tx.rollback();
                            }
                        }
                    }

                    private static SchemaDefinition baseHoldDefinition() {
                        return SchemaDefinition.builder(BaseHold.class)
                                .field(field(BaseHold.class, "name"), BaseHold::getName)
                                .build();
                    }

                    private static SchemaDefinition subHoldDefinition() {
                        return SchemaDefinition.builder(SubHold.class)
                                .field(field(SubHold.class, "extra"), SubHold::getExtra)
                                .build();
                    }

                    private static SchemaDefinition basePlainDefinition() {
                        return SchemaDefinition.builder(BasePlain.class)
                                .field(field(BasePlain.class, "name"), BasePlain::getName)
                                .build();
                    }

                    private static SchemaDefinition baseAnnoEmptyDefinition() {
                        return SchemaDefinition.builder(BaseAnno.class).build();
                    }

                    private static SchemaDefinition subPlainDefinition() {
                        return SchemaDefinition.builder(SubPlain.class)
                                .field(field(BaseAnno.class, "name"), SubPlain::getName)
                                .build();
                    }

                    private static SchemaDefinition baseNamedDefinition() {
                        return SchemaDefinition.builder(BaseNamed.class)
                                .field(field(BaseNamed.class, "name"), BaseNamed::getName)
                                .build();
                    }

                    private static SchemaDefinition secretsDefinition() {
                        return SchemaDefinition.builder(Secrets.class)
                                .field(field(Secrets.class, "name"), Secrets::getName)
                                .build();
                    }

                    private static SchemaDefinition accessorOnlyPoint() {
                        return SchemaDefinition.builder(PointRec.class)
                                .field(PointRec::name)
                                .field(PointRec::x)
                                .build();
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException exception) {
                            throw new IllegalStateException("Missing fixture field " + name, exception);
                        }
                    }

                    private static void expectMessage(String key, Runnable action) {
                        try {
                            action.run();
                            print(key, "none|");
                        } catch (OzimdbException exception) {
                            print(key, exception.code() + "|" + exception.getMessage());
                        }
                    }

                    private static void expectFinals(String key, Runnable action) {
                        try {
                            action.run();
                            print(key, "none");
                            print(key + "Context", "none");
                        } catch (SchemaException exception) {
                            print(key, exception.code());
                            print(key + "Message", exception.getMessage());
                            Object finals = exception.context() == null
                                    ? null : exception.context().finalFields();
                            print(key + "Context", finals);
                        } catch (OzimdbException exception) {
                            print(key, exception.code());
                            print(key + "Message", exception.getMessage());
                            print(key + "Context", "none");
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
        sources.put("org/ozimdb/test/omission/PointRec.java", pointRecordClass());
        sources.put("org/ozimdb/test/omission/TrioRec.java", trioRecordClass());
        sources.put("org/ozimdb/test/omission/TrioAnnotated.java", trioAnnotatedClass());
        sources.put("org/ozimdb/test/omission/Secrets.java", secretsClass());
        sources.put("org/ozimdb/test/omission/Finals.java", finalsClass());
        sources.put("org/ozimdb/test/omission/FinalAllowed.java", finalAllowedClass());
        sources.put("org/ozimdb/test/omission/Doc.java", docClass());
        sources.put("org/ozimdb/test/omission/ChildPojo.java", childPojoClass());
        sources.put("org/ozimdb/test/omission/NormalizingRec.java", normalizingRecordClass());
        sources.put("org/ozimdb/test/omission/ChildMutatorRec.java", childMutatorRecordClass());
        sources.put("org/ozimdb/test/omission/Token.java", tokenClass());
        sources.put("org/ozimdb/test/omission/TokenAdapter.java", tokenAdapterClass());
        sources.put("org/ozimdb/test/omission/Vault.java", vaultClass());
        sources.put("org/ozimdb/test/omission/AdaptedRec.java", adaptedRecordClass());
        sources.put("org/ozimdb/test/omission/BaseHold.java", baseHoldClass());
        sources.put("org/ozimdb/test/omission/SubHold.java", subHoldClass());
        sources.put("org/ozimdb/test/omission/BasePlain.java", basePlainClass());
        sources.put("org/ozimdb/test/omission/SubTransient.java", subTransientClass());
        sources.put("org/ozimdb/test/omission/BaseAnno.java", baseAnnoClass());
        sources.put("org/ozimdb/test/omission/SubPlain.java", subPlainClass());
        sources.put("org/ozimdb/test/omission/BaseNamed.java", baseNamedClass());
        sources.put("org/ozimdb/test/omission/SubHidden.java", subHiddenClass());
        sources.put("org/ozimdb/test/omission/SpecialChild.java", specialChildClass());
        sources.put("org/ozimdb/test/omission/BaseHolder.java", baseHolderClass());
        sources.put("org/ozimdb/test/omission/SubHolder.java", subHolderClass());
        sources.put("org/ozimdb/test/omission/SubHolderTransient.java", subHolderTransientClass());
        sources.put("org/ozimdb/test/omission/Outer.java", outerClass());
        sources.put("org/ozimdb/test/omission/StringAdapter.java", stringAdapterClass());
        sources.put(SigningKeySource.FILE, SigningKeySource.content());
        sources.put("org/ozimdb/test/omission/OmissionMain.java", mainClass());
        return sources;
    }
}
