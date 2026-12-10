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

    static String unnamedClass() {
        return """
                package org.ozimdb.test.unnamed;

                public final class Unnamed {
                }
                """;
    }
}
