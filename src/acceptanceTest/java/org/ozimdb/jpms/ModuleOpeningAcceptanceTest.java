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
import org.ozimdb.buildsupport.NamedModules;
import org.junit.jupiter.api.io.TempDir;

/**
 * Proves the API-mediated module opening.
 *
 * <p>An application opens its model package to {@code ozimdb.api} and declares
 * the package in its module-opening policy. The API validates that the package
 * is open to itself and then delegates {@code Module.addOpens} to the internal
 * schema module, which owns deep reflective access. No JVM opening flag and no
 * internal module name appears in the application.</p>
 */
class ModuleOpeningAcceptanceTest {

    private static final String APPLICATION_MODULE = "ozimdb.test.application";
    private static final String APPLICATION_CLASS = "org.ozimdb.test.application.Application";
    private static final String MODEL_MODULE = "ozimdb.test.model";

    @TempDir
    Path workspace;

    @Test
    void aDeclaredModelOpeningIsDelegatedToTheSchemaModule() throws IOException, InterruptedException {
        Path model = compileModel("ozimdb.api");
        Path application = compileApplication(model);

        ModulePathProcess.Result result = run(application, model);

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("opened", result.property("outcome"),
                "the opening must be applied before the engine creates the database: " + result.output());
        assertEquals("true", result.property("model.openToSchema"),
                "the API must delegate the opening to the internal schema module: " + result.output());
    }

    @Test
    void aMissingOpeningFailsWithModuleNotOpen() throws IOException, InterruptedException {
        Path model = compileModel(null);
        Path application = compileApplication(model);

        ModulePathProcess.Result result = run(application, model);

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("schema", result.property("outcome"), result.output());
        assertEquals("MODULE_NOT_OPEN", result.property("code"), result.output());
        assertTrue(result.contains("opens org.ozimdb.test.model to ozimdb.api"), result.output());
        assertEquals("false", result.property("model.openToSchema"),
                "a rejected opening must not open the package: " + result.output());
    }

    @Test
    void anOpeningToAnotherModuleFailsWithModuleNotOpen() throws IOException, InterruptedException {
        Path other = ModularFixture.compile(workspace, "ozimdb.test.other",
                Map.of("module-info.java", FixtureSources.otherModuleInfo()), List.of());
        Path model = compileModel("ozimdb.test.other");
        Path application = compileApplication(model);

        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        modulePath.add(other);
        modulePath.add(model);
        modulePath.add(application);

        ModulePathProcess.Result result = ModulePathProcess.run(
                modulePath,
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(workspace.resolve("database").toString(), "model"),
                List.of());

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("schema", result.property("outcome"),
                "opening a package to another module is insufficient: " + result.output());
        assertEquals("MODULE_NOT_OPEN", result.property("code"), result.output());
        assertTrue(result.contains("opens org.ozimdb.test.model to ozimdb.api"), result.output());
        assertEquals("false", result.property("model.openToSchema"), result.output());
    }

    @Test
    void anUnnamedModuleOpeningIsANoOp() throws IOException, InterruptedException {
        Path unnamed = ModularFixture.compile(workspace, "unnamed",
                Map.of("org/ozimdb/test/unnamed/Unnamed.java", FixtureSources.unnamedClass()), List.of());
        Path application = compileApplication(null);

        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        modulePath.add(application);

        ModulePathProcess.Result result = ModulePathProcess.run(
                modulePath,
                List.of(unnamed),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(workspace.resolve("database").toString(), "unnamed"),
                List.of());

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("opened", result.property("outcome"),
                "an unnamed module requires no opening and must not fail the open: " + result.output());
        assertFalse(result.contains("MODULE_NOT_OPEN"), result.output());
    }

    private Path compileModel(String opensTarget) throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("module-info.java", FixtureSources.modelModuleInfo(opensTarget));
        sources.put("org/ozimdb/test/model/Model.java", FixtureSources.modelClass());
        return ModularFixture.compile(workspace, MODEL_MODULE, sources, List.of());
    }

    private Path compileApplication(Path model) throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("module-info.java", FixtureSources.applicationModuleInfo(true, model != null));
        sources.put("org/ozimdb/test/application/Application.java", FixtureSources.applicationClass());
        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        if (model != null) {
            modulePath.add(model);
        }
        return ModularFixture.compile(workspace, APPLICATION_MODULE, sources, modulePath);
    }

    private ModulePathProcess.Result run(Path application, Path model) throws IOException, InterruptedException {
        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        modulePath.add(model);
        modulePath.add(application);
        return ModulePathProcess.run(
                modulePath,
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(workspace.resolve("database").toString(), "model"),
                List.of());
    }
}
