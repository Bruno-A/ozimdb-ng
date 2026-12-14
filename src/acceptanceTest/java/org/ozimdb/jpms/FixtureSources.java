package org.ozimdb.jpms;

/**
 * The inline sources of the modular fixtures used by the JPMS acceptance tests.
 *
 * <p>The fixtures are real named modules compiled onto a real module path, so
 * the bootstrap is exercised exactly as a consumer would experience it.</p>
 */
final class FixtureSources {

    private FixtureSources() {
    }

    static String applicationModuleInfo(boolean aggregate) {
        return applicationModuleInfo(aggregate, false);
    }

    static String applicationModuleInfo(boolean aggregate, boolean model) {
        String requires = model ? "requires ozimdb.test.model;" : "";
        return """
                module ozimdb.test.application {
                    requires %s;
                    %s
                    exports org.ozimdb.test.application;
                }
                """.formatted(aggregate ? "ozimdb" : "ozimdb.api", requires);
    }

    static String applicationModuleInfoWithCallsiteOpens(String callsiteTarget) {
        String opens = callsiteTarget == null
                ? ""
                : "opens org.ozimdb.test.application to " + callsiteTarget + ";";
        return """
                module ozimdb.test.application {
                    requires ozimdb;
                    requires ozimdb.test.model;
                    %s
                    exports org.ozimdb.test.application;
                }
                """.formatted(opens);
    }

    static String queryHelperClass() {
        return """
                package org.ozimdb.test.model;

                import java.lang.reflect.Field;
                import org.ozim.db.api.query.FieldRef;
                import org.ozim.db.api.schema.SchemaDefinition;

                public final class QueryHelper {

                    private QueryHelper() {
                    }

                    public static SchemaDefinition definition() {
                        return SchemaDefinition.builder(Secret.class)
                                .field(field("name"), Secret::getName)
                                .field(field("score"), Secret::getScore)
                                .build();
                    }

                    public static FieldRef<Secret, String> nameField() {
                        return FieldRef.field(Secret::getName);
                    }

                    public static Secret newSecret(String name, int score) {
                        Secret secret = new Secret();
                        secret.setName(name);
                        secret.setScore(score);
                        return secret;
                    }

                    public static String nameOf(Secret secret) {
                        return secret.getName();
                    }

                    private static Field field(String name) {
                        try {
                            return Secret.class.getDeclaredField(name);
                        } catch (NoSuchFieldException failure) {
                            throw new IllegalStateException(failure);
                        }
                    }
                }
                """;
    }

    static String applicationClass() {
        return """
                package org.ozimdb.test.application;

                import java.nio.file.Files;
                import java.nio.file.Path;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.config.ModuleOpeningPolicy;
                import org.ozim.db.api.exception.DurabilityException;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.exception.SchemaException;

                public final class Application {

                    public static void main(String[] args) throws Exception {
                        Path directory = Path.of(args[0]);
                        String mode = args.length > 1 ? args[1] : "open";
                        try {
                            switch (mode) {
                                case "open" -> Database.open(directory);
                                case "model" -> openWithModelPackage(directory);
                                case "unnamed" -> openWithUnnamedPackage(directory);
                                default -> throw new IllegalArgumentException("Unknown mode " + mode);
                            }
                            System.out.println("outcome=opened");
                        } catch (UnsupportedOperationException exception) {
                            System.out.println("outcome=unsupported");
                            System.out.println("message=" + exception.getMessage());
                        } catch (DurabilityException exception) {
                            System.out.println("outcome=durability");
                            System.out.println("code=" + exception.code());
                            System.out.println("operation=" + exception.operation());
                            System.out.println("message=" + exception.getMessage());
                            if (exception.context() != null) {
                                System.out.println("context.osName=" + exception.context().osName());
                                System.out.println("context.reason=" + exception.context().unsupportedReason());
                                System.out.println("context.path=" + exception.context().path());
                                System.out.println("context.profile=" + exception.context().durabilityProfile());
                            }
                        } catch (SchemaException exception) {
                            System.out.println("outcome=schema");
                            System.out.println("code=" + exception.code());
                            System.out.println("operation=" + exception.operation());
                            System.out.println("message=" + exception.getMessage());
                            if (exception.context() != null) {
                                System.out.println("context.boundModule=" + exception.context().boundModule());
                            }
                        } catch (OzimdbException exception) {
                            System.out.println("outcome=configuration");
                            System.out.println("code=" + exception.code());
                            System.out.println("operation=" + exception.operation());
                            System.out.println("message=" + exception.getMessage());
                        }
                        reportFilesystem(directory);
                        System.out.println("scenario.ok=true");
                    }

                    private static void openWithModelPackage(Path directory) throws ClassNotFoundException {
                        Class<?> model = Class.forName("org.ozimdb.test.model.Model");
                        ModuleOpeningPolicy policy = ModuleOpeningPolicy.builder()
                                .open(model.getModule(), model.getPackageName())
                                .build();
                        Database.builder(directory).moduleOpening(policy).open();
                    }

                    private static void openWithUnnamedPackage(Path directory) throws Exception {
                        Class<?> unnamed = Class.forName("org.ozimdb.test.unnamed.Unnamed");
                        ModuleOpeningPolicy policy = ModuleOpeningPolicy.builder()
                                .open(unnamed.getModule(), unnamed.getPackageName())
                                .build();
                        Database.builder(directory).moduleOpening(policy).open();
                    }

                    private static void reportFilesystem(Path directory) throws Exception {
                        System.out.println("directory.exists=" + Files.exists(directory));
                        Path parent = directory.getParent();
                        long entries = parent == null ? -1 : Files.list(parent).count();
                        System.out.println("parent.entries=" + entries);
                        System.out.println("model.openToSchema=" + openToSchema());
                    }

                    private static String openToSchema() {
                        try {
                            Class<?> model = Class.forName("org.ozimdb.test.model.Model");
                            Module schema = ModuleLayer.boot().findModule("ozimdb.internal.schema").orElse(null);
                            if (schema == null) {
                                return "unknown";
                            }
                            return Boolean.toString(
                                    model.getModule().isOpen(model.getPackageName(), schema));
                        } catch (ClassNotFoundException exception) {
                            return "absent";
                        }
                    }
                }
                """;
    }

    static String modelModuleInfo(String opensTarget) {
        String opens = opensTarget == null ? "" : " opens org.ozimdb.test.model to " + opensTarget + ";";
        return """
                module ozimdb.test.model {
                    exports org.ozimdb.test.model;%s
                }
                """.formatted(opens);
    }

    static String modelClass() {
        return """
                package org.ozimdb.test.model;

                public final class Model {

                    private final String name;

                    public Model(String name) {
                        this.name = name;
                    }

                    public String name() {
                        return name;
                    }
                }
                """;
    }

    static String hiddenModelModuleInfo() {
        return """
                module ozimdb.test.model {
                }
                """;
    }

    static String otherModuleInfo() {
        return """
                module ozimdb.test.other {
                }
                """;
    }

    static String bridgeEngineModuleInfo() {
        return """
                module ozimdb.internal.engine {
                    requires ozimdb.api;

                    provides org.ozim.db.api.internal.EngineProvider
                        with org.ozimdb.test.engine.BridgeProvider;
                }
                """;
    }

    static String bridgeEngineProvider() {
        return """
                package org.ozimdb.test.engine;

                import java.time.Instant;
                import java.util.List;
                import java.util.Map;
                import java.util.Optional;
                import java.util.Set;
                import java.util.UUID;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.TransactionId;
                import org.ozim.db.api.adapter.AdapterId;
                import org.ozim.db.api.history.HistoryTarget;
                import org.ozim.db.api.history.ResolvedHistoryTarget;
                import org.ozim.db.api.history.RestoreResult;
                import org.ozim.db.api.index.IndexDescriptor;
                import org.ozim.db.api.index.IndexId;
                import org.ozim.db.api.index.IndexKind;
                import org.ozim.db.api.integrity.Authenticity;
                import org.ozim.db.api.integrity.IntegrityMode;
                import org.ozim.db.api.integrity.VerificationReport;
                import org.ozim.db.api.integrity.VerificationStatus;
                import org.ozim.db.api.internal.ApiInternals;
                import org.ozim.db.api.internal.EngineProvider;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.FieldDescriptor;
                import org.ozim.db.api.schema.FieldId;
                import org.ozim.db.api.schema.IRObject;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.SchemaDescriptor;
                import org.ozim.db.api.schema.SchemaType;

                public final class BridgeProvider implements EngineProvider {

                    public BridgeProvider() {
                    }

                    @Override
                    public Database create(DatabaseBuilder builder) {
                        report(builder);
                        throw new UnsupportedOperationException("bridge-verified");
                    }

                    private static void report(DatabaseBuilder builder) {
                        System.out.println("bridge.directory=" + ApiInternals.directory(builder));
                        System.out.println("bridge.profile=" + ApiInternals.durabilityProfile(builder));
                        System.out.println("bridge.leaseTimeout=" + ApiInternals.leaseTimeout(builder));
                        System.out.println("bridge.writerTimeout=" + ApiInternals.writerTimeout(builder));
                        System.out.println("bridge.adapters=" + ApiInternals.adapters(builder).size());
                        System.out.println("bridge.tokenizers=" + ApiInternals.tokenizers(builder).size());
                        System.out.println("bridge.openings="
                                + ApiInternals.openings(ApiInternals.moduleOpening(builder)).size());
                        System.out.println("bridge.integrityMode="
                                + ApiInternals.integrityMode(ApiInternals.integrity(builder)));

                        ClassId classId = ClassId.of(7);
                        FieldId fieldId = FieldId.of(11);
                        SchemaDescriptor descriptor = new SchemaDescriptor(
                                classId, 1, null, "org.ozimdb.test.model.Model",
                                List.of(new FieldDescriptor(fieldId, "name", SchemaType.SimpleType.STRING,
                                        null, 0, List.of())));
                        var schemas = ApiInternals.schemaCatalog(
                                Map.of(classId, Map.of(1, descriptor)),
                                Map.of(),
                                Set.of(classId));
                        System.out.println("bridge.schemaClasses=" + schemas.classes().size());
                        System.out.println("bridge.schemaVersion=" + schemas.currentVersion(classId));

                        var indexes = ApiInternals.indexCatalog(List.of(
                                new IndexDescriptor(IndexId.of(3), classId, IndexKind.SINGLE_FIELD,
                                        List.of(fieldId), null)));
                        System.out.println("bridge.indexCount=" + indexes.all().size());

                        var report = ApiInternals.verificationReport(
                                VerificationStatus.VALID,
                                Authenticity.NOT_PROVIDED,
                                IntegrityMode.NONE,
                                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                                4L,
                                TransactionId.of(9),
                                null,
                                new VerificationReport.Counts(3, 5, 2, 1),
                                List.of(),
                                List.of(),
                                Optional.empty());
                        System.out.println("bridge.reportStatus=" + report.status());
                        System.out.println("bridge.reportSchemaVersion=" + report.schemaVersion());

                        Oid oid = Oid.of(42);
                        var state = ApiInternals.historicalState(
                                new ResolvedHistoryTarget(
                                        HistoryTarget.atTransaction(TransactionId.of(9)),
                                        TransactionId.of(9),
                                        Instant.EPOCH,
                                        1L,
                                        new byte[] {1},
                                        null,
                                        null,
                                        Oid.of(43)),
                                report,
                                schemas,
                                indexes,
                                Map.of(oid, new IRObject(classId, 1,
                                        Map.of(fieldId, new IRValue.StringValue("name")))),
                                Oid.of(43));
                        System.out.println("bridge.historicalObjects=" + state.objects().size());

                        var materialized = ApiInternals.materializedHistory(state, Map.of(oid, "name"));
                        System.out.println("bridge.materializedObjects=" + materialized.objects().size());

                        var restore = ApiInternals.restoreResult(
                                UUID.fromString("00000000-0000-0000-0000-000000000001"),
                                HistoryTarget.atTransaction(TransactionId.of(9)),
                                new ResolvedHistoryTarget(
                                        HistoryTarget.atTransaction(TransactionId.of(9)),
                                        TransactionId.of(9),
                                        Instant.EPOCH,
                                        1L,
                                        new byte[] {1},
                                        null,
                                        null,
                                        Oid.of(43)),
                                IntegrityMode.NONE,
                                IntegrityMode.NONE,
                                java.nio.file.Path.of("/tmp/restore"),
                                new RestoreResult.Counts(1, 2, 3),
                                Oid.of(43),
                                report);
                        System.out.println("bridge.restoreSchemas=" + restore.counts().schemas());
                        System.out.println("bridge.restoreIndexes=" + restore.counts().indexes());
                        System.out.println("bridge.restoreObjects=" + restore.counts().objects());
                        System.out.println("bridge.restoreOidHighWater=" + restore.oidHighWater());
                    }
                }
                """;
    }

    static String secretClass() {
        return """
                package org.ozimdb.test.model;

                public final class Secret {

                    private String name;
                    private int score;

                    public Secret() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public int getScore() {
                        return score;
                    }

                    public void setScore(int score) {
                        this.score = score;
                    }
                }
                """;
    }

    static String migratingV1Class() {
        return """
                package org.ozimdb.test.model;

                public final class MigratingV1 {

                    private String name;
                    private long score;

                    public MigratingV1() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public long getScore() {
                        return score;
                    }

                    public void setScore(long score) {
                        this.score = score;
                    }
                }
                """;
    }

    static String migratingV2Class() {
        return """
                package org.ozimdb.test.model;

                public final class MigratingV2 {

                    private String name;
                    private int score;

                    public MigratingV2() {
                    }

                    public String getName() {
                        return name;
                    }

                    public void setName(String name) {
                        this.name = name;
                    }

                    public int getScore() {
                        return score;
                    }

                    public void setScore(int score) {
                        this.score = score;
                    }
                }
                """;
    }

    static String pairRecordClass() {
        return """
                package org.ozimdb.test.model;

                public record Pair(String label, int v) {
                }
                """;
    }

    static String hydrationApplicationClass() {
        return """
                package org.ozimdb.test.application;

                import java.lang.reflect.Constructor;
                import java.lang.reflect.Field;
                import java.lang.reflect.Method;
                import java.net.URL;
                import java.net.URLClassLoader;
                import java.nio.file.Path;
                import java.util.Map;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.DatabaseBuilder;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.ReadTransaction;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.config.ModuleOpeningPolicy;
                import org.ozim.db.api.exception.OzimdbException;
                import org.ozim.db.api.query.FieldAccessor;
                import org.ozim.db.api.query.FieldRef;
                import org.ozim.db.api.query.Query;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.FieldId;
                import org.ozim.db.api.schema.IRObject;
                import org.ozim.db.api.schema.IRValue;
                import org.ozim.db.api.schema.MigrationPath;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.schema.Upcaster;
                import org.ozim.db.api.schema.UpcasterId;
                import org.ozimdb.test.model.MigratingV1;
                import org.ozimdb.test.model.MigratingV2;
                import org.ozimdb.test.model.Pair;
                import org.ozimdb.test.model.Secret;

                public final class HydrationApplication {

                    private static Path directory;

                    public static void main(String[] args) throws Exception {
                        directory = Path.of(args[0]);
                        String mode = args.length > 1 ? args[1] : "pojo";
                        try {
                            switch (mode) {
                                case "pojo" -> pojo();
                                case "migrate" -> migrate();
                                case "record" -> record();
                                case "blocked" -> blocked();
                                case "loaders" -> loaders(Path.of(args[2]));
                                case "layers" -> layers(Path.of(args[2]));
                                case "privatepkg" -> privatePkg();
                                case "query" -> query();
                                case "queryclosed" -> queryClosed();
                                case "queryloaders" -> queryLoaders(Path.of(args[2]));
                                default -> throw new IllegalArgumentException("Unknown mode " + mode);
                            }
                            System.out.println("scenario.ok=true");
                        } catch (RuntimeException failure) {
                            System.out.println("scenario.ok=false");
                            System.out.println("scenario.failure=" + failure);
                            throw failure;
                        }
                    }

                    private static void pojo() throws Exception {
                        Oid[] oid = new Oid[1];
                        try (Database database = openWithPolicy(false)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(secretDefinition());
                                Secret secret = new Secret();
                                secret.setName("ada");
                                secret.setScore(42);
                                oid[0] = tx.persist(secret);
                                tx.commit();
                            }
                        }
                        try (Database database = openWithPolicy(true)) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                Secret loaded = read.get(oid[0], Secret.class);
                                print("pojo.name", loaded.getName());
                                print("pojo.score", loaded.getScore());
                            }
                        }
                    }

                    private static void migrate() throws Exception {
                        Oid[] oid = new Oid[1];
                        try (Database database = openWithPolicy(false)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(migratingV1Definition());
                                MigratingV1 stored = new MigratingV1();
                                stored.setName("ada");
                                stored.setScore(42L);
                                oid[0] = tx.persist(stored);
                                tx.commit();
                            }
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(migratingV2Definition());
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                MigratingV2 loaded = read.get(oid[0], MigratingV2.class);
                                print("migrate.name", loaded.getName());
                                print("migrate.score", loaded.getScore());
                            }
                        }
                    }

                    private static void record() {
                        Oid[] oid = new Oid[1];
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pairDefinition());
                                oid[0] = tx.persist(new Pair("p", 3));
                                tx.commit();
                            }
                        }
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(pairDefinition());
                                Pair loaded = tx.get(oid[0], Pair.class);
                                print("record.label", loaded.label());
                                print("record.v", loaded.v());
                                tx.rollback();
                            }
                        }
                    }

                    private static void blocked() {
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                try {
                                    tx.schemas().register(secretDefinition());
                                    print("blocked.code", "none");
                                } catch (OzimdbException failure) {
                                    print("blocked.code", failure.code());
                                    print("blocked.message", failure.getMessage());
                                }
                                tx.rollback();
                            }
                        }
                    }

                    private static void query() throws Exception {
                        try (Database database = openWithPolicy(false)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(secretDefinition());
                                Secret ada = new Secret();
                                ada.setName("ada");
                                ada.setScore(42);
                                tx.persist(ada);
                                Secret grace = new Secret();
                                grace.setName("grace");
                                grace.setScore(7);
                                tx.persist(grace);
                                tx.commit();
                            }
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                java.util.List<Secret> byName = read.query(Secret.class)
                                        .where(FieldRef.field(Secret::getName).eq("ada"))
                                        .list();
                                print("query.nameCount", byName.size());
                                print("query.name", byName.isEmpty() ? "-" : byName.get(0).getName());
                                java.util.List<Secret> byScore = read.query(Secret.class)
                                        .where(FieldRef.field(Secret::getScore).gt(10))
                                        .list();
                                print("query.scoreCount", byScore.size());
                                print("query.scoreName", byScore.isEmpty() ? "-" : byScore.get(0).getName());
                            }
                        }
                    }

                    private static void queryClosed() throws Exception {
                        try (Database database = openWithPolicy(false)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(secretDefinition());
                                Secret ada = new Secret();
                                ada.setName("ada");
                                ada.setScore(42);
                                tx.persist(ada);
                                try {
                                    FieldRef.field(Secret::getName);
                                    print("queryclosed.code", "none");
                                } catch (OzimdbException failure) {
                                    print("queryclosed.code", failure.code());
                                    print("queryclosed.message", failure.getMessage());
                                }
                                tx.rollback();
                            }
                        }
                    }

                    private static final class ChildFirstLoader extends URLClassLoader {
                        ChildFirstLoader(java.net.URL[] urls) {
                            super(urls, ClassLoader.getSystemClassLoader());
                        }

                        @Override
                        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                            if (name.startsWith("org.ozimdb.test.model.")) {
                                synchronized (getClassLoadingLock(name)) {
                                    Class<?> loaded = findLoadedClass(name);
                                    if (loaded == null) {
                                        loaded = findClass(name);
                                    }
                                    if (resolve) {
                                        resolveClass(loaded);
                                    }
                                    return loaded;
                                }
                            }
                            return super.loadClass(name, resolve);
                        }
                    }

                    private static void queryLoaders(Path modelClasses) throws Exception {
                        java.net.URL url = modelClasses.toUri().toURL();
                        ClassLoader firstLoader = new ChildFirstLoader(new java.net.URL[] {url});
                        ClassLoader secondLoader = new ChildFirstLoader(new java.net.URL[] {url});
                        Class<?> first = Class.forName("org.ozimdb.test.model.Secret", true, firstLoader);
                        Class<?> second = Class.forName("org.ozimdb.test.model.Secret", true, secondLoader);
                        print("queryloaders.distinct", Boolean.toString(first != second));
                        loaderQuery(firstLoader, "a");
                        loaderQuery(secondLoader, "b");
                    }

                    @SuppressWarnings({"unchecked", "rawtypes"})
                    private static void loaderQuery(ClassLoader loader, String suffix) throws Exception {
                        Class<?> secretClass = Class.forName("org.ozimdb.test.model.Secret", true, loader);
                        Class<?> helper = Class.forName("org.ozimdb.test.model.QueryHelper", true, loader);
                        SchemaDefinition definition =
                                (SchemaDefinition) helper.getMethod("definition").invoke(null);
                        Path db = Path.of(directory + "-" + suffix);
                        try (Database database = Database.builder(db).open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                tx.schemas().register(definition);
                                Object secret = helper.getMethod("newSecret", String.class, int.class)
                                        .invoke(null, "ada-" + suffix, 42);
                                tx.persist(secret);
                                tx.commit();
                            }
                        }
                        try (Database database = Database.builder(db).schema(definition).open()) {
                            try (Session session = database.session(); ReadTransaction read = session.read()) {
                                FieldRef field = (FieldRef) helper.getMethod("nameField").invoke(null);
                                Query query = read.query(secretClass);
                                java.util.List results = query.where(field.eq("ada-" + suffix)).list();
                                print("queryloaders." + suffix + ".count", results.size());
                                Object name = helper.getMethod("nameOf", secretClass)
                                        .invoke(null, results.get(0));
                                print("queryloaders." + suffix + ".name", name);
                            }
                        }
                    }

                    private static void loaders(Path modelClasses) throws Exception {
                        URL url = modelClasses.toUri().toURL();
                        // Bootstrap parent: a platform parent delegates module-visible
                        // names to the system loader, which would collapse the copies.
                        ClassLoader firstLoader = new URLClassLoader(new URL[] {url}, null);
                        ClassLoader secondLoader = new URLClassLoader(new URL[] {url}, null);
                        Class<?> first = Class.forName("org.ozimdb.test.model.Secret", true, firstLoader);
                        Class<?> second = Class.forName("org.ozimdb.test.model.Secret", true, secondLoader);
                        print("loaders.distinct", Boolean.toString(first != second));
                        conflict(first, second, "loaders", null);
                    }

                    private static void layers(Path modelModule) throws Exception {
                        java.lang.module.ModuleFinder finder = java.lang.module.ModuleFinder.of(modelModule);
                        Class<?> first = layerClass(finder);
                        Class<?> second = layerClass(finder);
                        print("layers.distinct", Boolean.toString(first != second));
                        ModuleOpeningPolicy policy = ModuleOpeningPolicy.builder()
                                .open(first.getModule(), first.getPackageName())
                                .build();
                        conflict(first, second, "layers", policy);
                    }

                    private static Class<?> layerClass(java.lang.module.ModuleFinder finder) throws Exception {
                        java.lang.module.Configuration configuration = java.lang.module.Configuration.resolveAndBind(
                                finder, java.util.List.of(ModuleLayer.boot().configuration()), finder,
                                java.util.Set.of("ozimdb.test.model"));
                        ModuleLayer layer = ModuleLayer.defineModulesWithOneLoader(
                                configuration, java.util.List.of(ModuleLayer.boot()),
                                new URLClassLoader(new URL[0], ClassLoader.getPlatformClassLoader())).layer();
                        Module module = layer.findModule("ozimdb.test.model").orElseThrow();
                        return Class.forName("org.ozimdb.test.model.Secret", true, module.getClassLoader());
                    }

                    private static void privatePkg() throws Exception {
                        Module module = ModuleLayer.boot().findModule("ozimdb.test.model").orElseThrow();
                        Class<?> secret = Class.forName(
                                "org.ozimdb.test.model.Secret", true, module.getClassLoader());
                        try (Database database = Database.open(directory)) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                try {
                                    tx.schemas().register(definitionFor(secret, null));
                                    print("privatepkg.code", "none");
                                } catch (OzimdbException failure) {
                                    print("privatepkg.code", failure.code());
                                    print("privatepkg.message", failure.getMessage());
                                }
                                tx.rollback();
                            }
                        }
                    }

                    private static void conflict(Class<?> first, Class<?> second, String prefix,
                            ModuleOpeningPolicy policy) throws Exception {
                        SchemaDefinition firstDefinition = definitionFor(first, null);
                        ClassId[] classId = new ClassId[1];
                        DatabaseBuilder firstBuilder = Database.builder(directory);
                        if (policy != null) {
                            firstBuilder = firstBuilder.moduleOpening(policy);
                        }
                        try (Database database = firstBuilder.open()) {
                            try (Session session = database.session(); WriteTransaction tx = session.write()) {
                                classId[0] = tx.schemas().register(firstDefinition).classId(first);
                                Object instance = newInstance(first, "ada", 42);
                                tx.persist(instance);
                                tx.commit();
                            }
                        }
                        SchemaDefinition secondDefinition = definitionFor(second, classId[0]);
                        try {
                            Database database = Database.builder(directory)
                                    .schema(firstDefinition)
                                    .schema(secondDefinition)
                                    .open();
                            database.close();
                            print(prefix + ".code", "none");
                        } catch (OzimdbException failure) {
                            print(prefix + ".code", failure.code());
                        }
                        try (Database database = Database.open(directory)) {
                            print(prefix + ".reopened", "true");
                        }
                    }

                    private static Database openWithPolicy(boolean startup) throws ClassNotFoundException {
                        Class<?> model = Class.forName("org.ozimdb.test.model.Secret");
                        ModuleOpeningPolicy policy = ModuleOpeningPolicy.builder()
                                .open(model.getModule(), model.getPackageName())
                                .build();
                        DatabaseBuilder builder = Database.builder(directory).moduleOpening(policy);
                        if (startup) {
                            builder = builder.schema(secretDefinition());
                        }
                        return builder.open();
                    }

                    private static SchemaDefinition secretDefinition() {
                        return SchemaDefinition.builder(Secret.class)
                                .field(field(Secret.class, "name"), Secret::getName)
                                .field(field(Secret.class, "score"), Secret::getScore)
                                .build();
                    }

                    private static SchemaDefinition migratingV1Definition() {
                        return SchemaDefinition.builder(MigratingV1.class)
                                .classId(ClassId.of(888))
                                .field(field(MigratingV1.class, "name"), MigratingV1::getName)
                                .field(field(MigratingV1.class, "score"), MigratingV1::getScore)
                                .build();
                    }

                    private static SchemaDefinition migratingV2Definition() {
                        MigrationPath path = MigrationPath.builder(ClassId.of(888), 1, 2)
                                .step(new NarrowMigration())
                                .build();
                        return SchemaDefinition.builder(MigratingV2.class)
                                .classId(ClassId.of(888))
                                .field(FieldId.of(1), field(MigratingV2.class, "name"), MigratingV2::getName)
                                .field(FieldId.of(2), field(MigratingV2.class, "score"), MigratingV2::getScore)
                                .migration(path)
                                .build();
                    }

                    public static final class NarrowMigration implements Upcaster {

                        @Override
                        public UpcasterId id() {
                            return UpcasterId.of("named-narrow-1-2");
                        }

                        @Override
                        public ClassId classId() {
                            return ClassId.of(888);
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
                            long score =
                                    ((IRValue.IntegralValue) source.fields().get(FieldId.of(2))).value();
                            fields.put(FieldId.of(2), new IRValue.IntegralValue(
                                    IRValue.IntegralWidth.INT, (int) score));
                            return new IRObject(source.classId(), 2, fields);
                        }
                    }

                    private static SchemaDefinition pairDefinition() {
                        return SchemaDefinition.builder(Pair.class)
                                .field(field(Pair.class, "label"), Pair::label)
                                .field(field(Pair.class, "v"), Pair::v)
                                .build();
                    }

                    @SuppressWarnings("unchecked")
                    private static SchemaDefinition definitionFor(Class<?> type, ClassId forced) {
                        SchemaDefinition.Builder<?> builder = SchemaDefinition.builder((Class) type);
                        if (forced != null) {
                            builder = builder.classId(forced);
                        }
                        builder = declared(builder, type, "name", "getName");
                        builder = declared(builder, type, "score", "getScore");
                        return builder.build();
                    }

                    private static SchemaDefinition.Builder<?> declared(
                            SchemaDefinition.Builder<?> builder, Class<?> type, String fieldName, String getter) {
                        try {
                            Field field = type.getDeclaredField(fieldName);
                            Method method = type.getMethod(getter);
                            FieldAccessor<Object, Object> accessor = instance -> {
                                try {
                                    return method.invoke(instance);
                                } catch (ReflectiveOperationException failure) {
                                    throw new IllegalStateException(failure);
                                }
                            };
                            return builder.field(field, (FieldAccessor) accessor);
                        } catch (ReflectiveOperationException failure) {
                            throw new IllegalStateException(failure);
                        }
                    }

                    private static Object newInstance(Class<?> type, String name, int score) throws Exception {
                        Constructor<?> constructor = type.getDeclaredConstructor();
                        constructor.setAccessible(true);
                        Object instance = constructor.newInstance();
                        type.getMethod("setName", String.class).invoke(instance, name);
                        type.getMethod("setScore", int.class).invoke(instance, score);
                        return instance;
                    }

                    private static Field field(Class<?> owner, String name) {
                        try {
                            return owner.getDeclaredField(name);
                        } catch (NoSuchFieldException failure) {
                            throw new IllegalStateException(failure);
                        }
                    }

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }

    static String unnamedClass() {
        return """
                package org.ozimdb.test.unnamed;

                public final class Unnamed {
                }
                """;
    }
}
