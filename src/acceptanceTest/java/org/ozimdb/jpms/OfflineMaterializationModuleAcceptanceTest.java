package org.ozimdb.jpms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.buildsupport.NamedModules;

/**
 * Proves offline materialization module opening in real named modules
 * (ticket 24): a POJO in a package opened to {@code ozimdb.api} materializes
 * only when the hydration options declare the module-opening policy, and a
 * closed package fails {@code MODULE_NOT_OPEN} with or without it. The
 * database is built once through the opened model and reused unchanged; only
 * the runtime model module descriptor differs between runs.
 */
class OfflineMaterializationModuleAcceptanceTest {

    private static final String APPLICATION_MODULE = "ozimdb.test.application";
    private static final String APPLICATION_CLASS = "org.ozimdb.test.application.OfflineMaterializeApplication";
    private static final String MODEL_MODULE = "ozimdb.test.model";

    @TempDir
    Path workspace;

    @Test
    void openedModelMaterializesOnlyWithDeclaredPolicy() throws Exception {
        Path model = compileModel("ozimdb.api");
        Path application = compileApplication(model);
        Path database = workspace.resolve("database");
        ModulePathProcess.Result built = run(database, application, model, "build", "none");
        assertEquals(0, built.exitCode(), built.output());
        assertEquals("true", built.property("build.ok"), built.output());

        ModulePathProcess.Result noPolicy = run(database, application, model, "materialize", "nopolicy");
        assertEquals(0, noPolicy.exitCode(), noPolicy.output());
        assertEquals("reconstructed", noPolicy.property("raw.outcome"), noPolicy.output());
        assertEquals("failed", noPolicy.property("mat.outcome"), noPolicy.output());
        assertEquals("MODULE_NOT_OPEN", noPolicy.property("mat.code"), noPolicy.output());
        assertTrue(
                noPolicy.property("mat.message").contains("opens org.ozimdb.test.model to ozimdb.api"),
                noPolicy.output());

        ModulePathProcess.Result policy = run(database, application, model, "materialize", "policy");
        assertEquals(0, policy.exitCode(), policy.output());
        assertEquals("materialized", policy.property("mat.outcome"), policy.output());
        assertEquals("ada", policy.property("mat.name"), policy.output());
        assertEquals("42", policy.property("mat.score"), policy.output());
    }

    @Test
    void closedModelNeverMaterializes() throws Exception {
        Path openedModel = compileModel("ozimdb.api");
        Path application = compileApplication(openedModel);
        Path database = workspace.resolve("database");
        ModulePathProcess.Result built = run(database, application, openedModel, "build", "none");
        assertEquals(0, built.exitCode(), built.output());
        assertEquals("true", built.property("build.ok"), built.output());

        Path closedModel = compileModel(null);
        ModulePathProcess.Result noPolicy = run(database, application, closedModel, "materialize", "nopolicy");
        assertEquals(0, noPolicy.exitCode(), noPolicy.output());
        assertEquals("reconstructed", noPolicy.property("raw.outcome"), noPolicy.output());
        assertEquals("MODULE_NOT_OPEN", noPolicy.property("mat.code"), noPolicy.output());

        ModulePathProcess.Result policy = run(database, application, closedModel, "materialize", "policy");
        assertEquals(0, policy.exitCode(), policy.output());
        assertEquals("failed", policy.property("mat.outcome"), policy.output());
        assertEquals("MODULE_NOT_OPEN", policy.property("mat.code"), policy.output());
        assertTrue(
                policy.property("mat.message").contains("opens org.ozimdb.test.model to ozimdb.api"),
                policy.output());
    }

    private Path compileModel(String opensTarget) throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("module-info.java", FixtureSources.modelModuleInfo(opensTarget));
        sources.put("org/ozimdb/test/model/Secret.java", FixtureSources.secretClass());
        return ModularFixture.compile(workspace, MODEL_MODULE, sources, List.of());
    }

    private Path compileApplication(Path model) throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put(
                "module-info.java", FixtureSources.applicationModuleInfoWithCallsiteOpens("ozimdb.api"));
        sources.put(
                "org/ozimdb/test/application/OfflineMaterializeApplication.java", applicationClass());
        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        modulePath.add(model);
        return ModularFixture.compile(workspace, APPLICATION_MODULE, sources, modulePath);
    }

    private ModulePathProcess.Result run(
            Path database, Path application, Path model, String scenario, String variant)
            throws IOException, InterruptedException {
        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        modulePath.add(model);
        modulePath.add(application);
        return ModulePathProcess.run(
                modulePath,
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(database.toString(), scenario, variant),
                List.of());
    }

    private static String applicationClass() {
        return """
                package org.ozimdb.test.application;

                import java.lang.reflect.Field;
                import java.nio.file.Path;
                import org.ozim.db.api.Database;
                import org.ozim.db.api.Oid;
                import org.ozim.db.api.Session;
                import org.ozim.db.api.WriteTransaction;
                import org.ozim.db.api.config.ModuleOpeningPolicy;
                import org.ozim.db.api.exception.OfflineHistoryException;
                import org.ozim.db.api.history.HistoryTarget;
                import org.ozim.db.api.history.HydrationOptions;
                import org.ozim.db.api.history.MaterializedHistory;
                import org.ozim.db.api.history.OfflineHistory;
                import org.ozim.db.api.history.OfflineOptions;
                import org.ozim.db.api.query.FieldAccessor;
                import org.ozim.db.api.schema.ClassId;
                import org.ozim.db.api.schema.FieldId;
                import org.ozim.db.api.schema.SchemaBindings;
                import org.ozim.db.api.schema.SchemaDefinition;
                import org.ozim.db.api.TransactionId;
                import org.ozimdb.test.model.Secret;

                public final class OfflineMaterializeApplication {

                    private OfflineMaterializeApplication() {
                    }

                    public static void main(String[] args) throws Exception {
                        Path directory = Path.of(args[0]);
                        if ("build".equals(args[1])) {
                            build(directory);
                            print("build.ok", "true");
                            return;
                        }
                        materialize(directory, args[2]);
                    }

                    private static void build(Path directory) throws Exception {
                        Secret secret = new Secret();
                        secret.setName("ada");
                        secret.setScore(42);
                        try (Database database = Database.builder(directory)
                                .moduleOpening(ModuleOpeningPolicy.builder()
                                        .open(Secret.class.getModule(), "org.ozimdb.test.model")
                                        .build())
                                .open();
                                Session session = database.session();
                                WriteTransaction tx = session.write()) {
                            tx.schemas().register(SchemaDefinition.builder(Secret.class)
                                    .classId(ClassId.of(1))
                                    .field(FieldId.of(1), field("name"), Secret::getName)
                                    .field(FieldId.of(2), field("score"), Secret::getScore)
                                    .build());
                            Oid oid = tx.persist(secret);
                            print("build.oid", oid.value());
                            tx.commit();
                        }
                    }

                    private static void materialize(Path directory, String variant) throws Exception {
                        SchemaBindings bindings = SchemaBindings.builder()
                                .bind(Secret.class, ClassId.of(1), 1)
                                .field(FieldId.of(1), acc(Secret::getName))
                                .field(FieldId.of(2), acc(Secret::getScore))
                                .build();
                        HydrationOptions.Builder options = HydrationOptions.builder().schemaBindings(bindings);
                        if ("policy".equals(variant)) {
                            options = options.moduleOpening(ModuleOpeningPolicy.builder()
                                    .open(Secret.class.getModule(), "org.ozimdb.test.model")
                                    .build());
                        }
                        try (OfflineHistory history = OfflineHistory.open(
                                directory, OfflineOptions.builder().build())) {
                            var state = history.reconstruct(HistoryTarget.atTransaction(TransactionId.of(1)));
                            print("raw.outcome", "reconstructed");
                            print("raw.objects.count", state.objects().size());
                            try {
                                MaterializedHistory result = history.materialize(
                                        HistoryTarget.atTransaction(TransactionId.of(1)), options.build());
                                print("mat.outcome", "materialized");
                                Secret secret = (Secret) result.objects().get(Oid.of(1));
                                print("mat.name", secret.getName());
                                print("mat.score", secret.getScore());
                            } catch (OfflineHistoryException failure) {
                                print("mat.outcome", "failed");
                                print("mat.code", failure.code());
                                print("mat.message", String.valueOf(failure.getMessage()));
                            }
                        }
                        print("scenario.ok", "true");
                    }

                    private static <T, V> FieldAccessor<T, V> acc(FieldAccessor<T, V> accessor) {
                        return accessor;
                    }

                    private static Field field(String name) {
                        try {
                            return Secret.class.getDeclaredField(name);
                        } catch (NoSuchFieldException exception) {
                            throw new IllegalStateException(exception);
                        }
                    }

                    private static void print(String key, Object value) {
                        System.out.println(key + "=" + value);
                    }
                }
                """;
    }
}
