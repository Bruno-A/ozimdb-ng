package org.ozimdb.jpms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
 * Proves Record/POJO hydration in real named modules (ticket 13).
 *
 * <p>The model module is compiled by each scenario with its own opening
 * directive, so an opened-to-{@code ozimdb.api} package hydrates through the
 * API-delegated schema opening, an exported-but-closed public record still
 * hydrates through its public canonical constructor, and private POJO state
 * without a qualifying opening fails registration with {@code MODULE_NOT_OPEN}.
 * No internal module name and no JVM opening flag appears in the application.
 * The classloader scenario loads the same model class through two loaders and
 * proves conflicting startup bindings fail the open atomically.</p>
 */
class NamedModuleHydrationAcceptanceTest {

    private static final String APPLICATION_MODULE = "ozimdb.test.application";
    private static final String APPLICATION_CLASS = "org.ozimdb.test.application.HydrationApplication";
    private static final String MODEL_MODULE = "ozimdb.test.model";

    @TempDir
    Path workspace;

    @Test
    void openedPojoPackageHydratesThroughDelegatedOpeningAndStartupRebind() throws Exception {
        Path model = compileModel("ozimdb.api");
        Path application = compileApplication(model, null);

        ModulePathProcess.Result result = run(application, model, "pojo");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("ada", result.property("pojo.name"), result.output());
        assertEquals("42", result.property("pojo.score"), result.output());
    }

    @Test
    void migrationExecutesForOpenedPojoInNamedModule() throws Exception {
        Path model = compileModel("ozimdb.api");
        Path application = compileApplication(model, null);

        ModulePathProcess.Result result = run(application, model, "migrate");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("ada", result.property("migrate.name"), result.output());
        assertEquals("42", result.property("migrate.score"), result.output());
    }

    @Test
    void publicRecordInExportedClosedPackageHydratesWithoutDeepOpening() throws Exception {
        Path model = compileModel(null);
        Path application = compileApplication(model, null);

        ModulePathProcess.Result result = run(application, model, "record");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("p", result.property("record.label"), result.output());
        assertEquals("3", result.property("record.v"), result.output());
    }

    @Test
    void privatePojoStateWithoutOpeningFailsRegistration() throws Exception {
        Path model = compileModel(null);
        Path application = compileApplication(model, null);

        ModulePathProcess.Result result = run(application, model, "blocked");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("MODULE_NOT_OPEN", result.property("blocked.code"), result.output());
        assertTrue(result.property("blocked.message").contains("opens org.ozimdb.test.model to ozimdb.api"),
                result.output());
    }

    @Test
    void privatePojoStateOpenedToAnotherModuleFailsRegistration() throws Exception {
        Path other = ModularFixture.compile(workspace, "ozimdb.test.other",
                Map.of("module-info.java", FixtureSources.otherModuleInfo()), List.of());
        Path model = compileModel("ozimdb.test.other");
        Path application = compileApplication(model, other);

        ModulePathProcess.Result result = run(application, model, other, "blocked");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("MODULE_NOT_OPEN", result.property("blocked.code"), result.output());
        assertTrue(result.property("blocked.message").contains("opens org.ozimdb.test.model to ozimdb.api"),
                result.output());
    }

    @Test
    void conflictingClassloaderStartupBindingsFailOpenAtomically() throws Exception {
        Path modelClasses = ModularFixture.compileClasses(
                workspace, "loadermodel",
                Map.of("org/ozimdb/test/model/Secret.java", FixtureSources.secretClass()),
                List.of());
        Path model = compileModel(null);
        Path application = compileApplication(model, null);

        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        modulePath.add(model);
        modulePath.add(application);

        ModulePathProcess.Result result = ModulePathProcess.run(
                modulePath,
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(workspace.resolve("database").toString(), "loaders",
                        modelClasses.toString()),
                List.of());

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("true", result.property("loaders.distinct"),
                "the two loaders must load distinct Secret classes: " + result.output());
        assertEquals("INVALID_SCHEMA_DEFINITION", result.property("loaders.code"), result.output());
        assertEquals("true", result.property("loaders.reopened"),
                "a rejected conflicting startup binding must release the lease: " + result.output());
    }

    @Test
    void conflictingModuleLayerStartupBindingsFailOpenAtomically() throws Exception {
        Path model = compileModel("ozimdb.api");
        Path application = compileApplication(model, null);

        ModulePathProcess.Result result = runWithArgument(application, model, "layers", model.toString());

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("true", result.property("layers.distinct"),
                "the two layers must load distinct Secret classes: " + result.output());
        assertEquals("INVALID_SCHEMA_DEFINITION", result.property("layers.code"), result.output());
        assertEquals("true", result.property("layers.reopened"), result.output());
    }

    @Test
    void pojoInNonExportedPackageFailsRegistrationModuleNotOpen() throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("module-info.java", FixtureSources.hiddenModelModuleInfo());
        sources.put("org/ozimdb/test/model/Secret.java", FixtureSources.secretClass());
        // Compile the application against the exported model first; the hidden
        // model then replaces it on the runtime module path (same output dir).
        Path exportedModel = compileModel(null);
        Path application = compileApplication(exportedModel, null);
        Path model = ModularFixture.compile(workspace, MODEL_MODULE, sources, List.of());

        ModulePathProcess.Result result = run(application, model, "privatepkg");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("MODULE_NOT_OPEN", result.property("privatepkg.code"), result.output());
        assertTrue(result.property("privatepkg.message")
                .contains("opens org.ozimdb.test.model to ozimdb.api"), result.output());
    }

    @Test
    void queryBindsThroughOpenedCallsitePackage() throws Exception {
        Path model = compileModel("ozimdb.api");
        Path application = compileQueryApplication(model, "ozimdb.api");

        ModulePathProcess.Result result = run(application, model, "query");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("1", result.property("query.nameCount"), result.output());
        assertEquals("ada", result.property("query.name"), result.output());
        assertEquals("1", result.property("query.scoreCount"), result.output());
        assertEquals("ada", result.property("query.scoreName"), result.output());
    }

    @Test
    void queryCallsiteWithoutOpeningFailsModuleNotOpen() throws Exception {
        Path model = compileModel("ozimdb.api");
        Path application = compileQueryApplication(model, null);

        ModulePathProcess.Result result = run(application, model, "queryclosed");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("MODULE_NOT_OPEN", result.property("queryclosed.code"), result.output());
        assertTrue(result.property("queryclosed.message")
                .contains("opens org.ozimdb.test.application to ozimdb.api"), result.output());
    }

    @Test
    void queryCallsiteOpenedToAnotherModuleFailsModuleNotOpen() throws Exception {
        Path model = compileModel("ozimdb.api");
        Path application = compileQueryApplication(model, "ozimdb.test.model");

        ModulePathProcess.Result result = run(application, model, "queryclosed");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("MODULE_NOT_OPEN", result.property("queryclosed.code"), result.output());
        assertTrue(result.property("queryclosed.message")
                .contains("opens org.ozimdb.test.application to ozimdb.api"), result.output());
    }

    @Test
    void queryBindingIsIsolatedAcrossClassloaders() throws Exception {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("org/ozimdb/test/model/Secret.java", FixtureSources.secretClass());
        sources.put("org/ozimdb/test/model/QueryHelper.java", FixtureSources.queryHelperClass());
        Path modelClasses = ModularFixture.compileClasses(
                workspace, "queryloadermodel", sources, NamedModules.allArtifacts());
        Path model = compileModel("ozimdb.api");
        Path application = compileApplication(model, null);

        ModulePathProcess.Result result = runWithArgument(application, model, "queryloaders", modelClasses.toString());

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("true", result.property("queryloaders.distinct"), result.output());
        assertEquals("1", result.property("queryloaders.a.count"), result.output());
        assertEquals("ada-a", result.property("queryloaders.a.name"), result.output());
        assertEquals("1", result.property("queryloaders.b.count"), result.output());
        assertEquals("ada-b", result.property("queryloaders.b.name"), result.output());
    }

    @Test
    void applicationFixtureNamesNoInternalModuleOrJvmOpeningFlag() {
        String application = FixtureSources.hydrationApplicationClass();
        assertFalse(application.contains("ozimdb.internal"), application);
        assertFalse(application.contains("--add-" + "opens"), application);
        assertFalse(FixtureSources.secretClass().contains("ozimdb.internal"), application);
    }

    private Path compileModel(String opensTarget) throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("module-info.java", FixtureSources.modelModuleInfo(opensTarget));
        sources.put("org/ozimdb/test/model/Secret.java", FixtureSources.secretClass());
        sources.put("org/ozimdb/test/model/Pair.java", FixtureSources.pairRecordClass());
        sources.put("org/ozimdb/test/model/MigratingV1.java", FixtureSources.migratingV1Class());
        sources.put("org/ozimdb/test/model/MigratingV2.java", FixtureSources.migratingV2Class());
        return ModularFixture.compile(workspace, MODEL_MODULE, sources, List.of());
    }

    private Path compileQueryApplication(Path model, String callsiteTarget) throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("module-info.java", FixtureSources.applicationModuleInfoWithCallsiteOpens(callsiteTarget));
        sources.put("org/ozimdb/test/application/HydrationApplication.java",
                FixtureSources.hydrationApplicationClass());
        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        if (model != null) {
            modulePath.add(model);
        }
        return ModularFixture.compile(workspace, APPLICATION_MODULE, sources, modulePath);
    }

    private Path compileApplication(Path model, Path other) throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("module-info.java", FixtureSources.applicationModuleInfo(true, true));
        sources.put("org/ozimdb/test/application/HydrationApplication.java",
                FixtureSources.hydrationApplicationClass());
        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        if (model != null) {
            modulePath.add(model);
        }
        if (other != null) {
            modulePath.add(other);
        }
        return ModularFixture.compile(workspace, APPLICATION_MODULE, sources, modulePath);
    }

    private ModulePathProcess.Result run(Path application, Path model, String mode)
            throws IOException, InterruptedException {
        return run(application, model, null, mode);
    }

    private ModulePathProcess.Result runWithArgument(Path application, Path model, String mode, String extraArgument)
            throws IOException, InterruptedException {
        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        modulePath.add(model);
        modulePath.add(application);
        return ModulePathProcess.run(
                modulePath,
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(workspace.resolve("database").toString(), mode, extraArgument),
                List.of());
    }

    private ModulePathProcess.Result run(Path application, Path model, Path other, String mode)
            throws IOException, InterruptedException {
        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        if (other != null) {
            modulePath.add(other);
        }
        modulePath.add(model);
        modulePath.add(application);
        return ModulePathProcess.run(
                modulePath,
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(workspace.resolve("database").toString(), mode),
                List.of());
    }
}
