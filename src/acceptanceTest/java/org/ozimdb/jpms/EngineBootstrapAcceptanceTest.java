package org.ozimdb.jpms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.ozimdb.buildsupport.NamedModules;
import org.junit.jupiter.api.io.TempDir;

/**
 * Proves that the engine bootstrap resolves exactly one provider.
 *
 * <p>The bootstrap runs in a real module path, because that is the only place
 * where the JPMS service rules apply: the module that calls the service loader
 * must declare the service use, and only the engine module may implement the
 * qualified-exported provider type.</p>
 */
class EngineBootstrapAcceptanceTest {

    private static final String APPLICATION_MODULE = "ozimdb.test.application";
    private static final String APPLICATION_CLASS = "org.ozimdb.test.application.Application";

    @TempDir
    Path workspace;

    @Test
    void zeroProvidersFailWithInvalidConfiguration() throws IOException, InterruptedException {
        Path application = ModularFixture.compile(workspace, APPLICATION_MODULE,
                Map.of(
                        "module-info.java", FixtureSources.applicationModuleInfo(false),
                        "org/ozimdb/test/application/Application.java", FixtureSources.applicationClass()),
                List.of(NamedModules.artifact("ozimdb-api")));

        Path directory = workspace.resolve("database");
        ModulePathProcess.Result result = ModulePathProcess.run(
                List.of(NamedModules.artifact("ozimdb-api"), application),
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(directory.toString()),
                List.of());

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("configuration", result.property("outcome"), result.output());
        assertEquals("INVALID_CONFIGURATION", result.property("code"), result.output());
        assertTrue(result.contains("No OZimDB engine provider is resolvable"), result.output());
        assertFalse(Files.exists(directory), "no database directory may be created before the provider resolves");
    }

    @Test
    void exactlyOneProviderIsResolvedAndUsed() throws IOException, InterruptedException {
        Path application = ModularFixture.compile(workspace, APPLICATION_MODULE,
                Map.of(
                        "module-info.java", FixtureSources.applicationModuleInfo(true),
                        "org/ozimdb/test/application/Application.java", FixtureSources.applicationClass()),
                NamedModules.allArtifacts());

        Path directory = workspace.resolve("database");
        List<Path> modulePath = new java.util.ArrayList<>(NamedModules.allArtifacts());
        modulePath.add(application);
        ModulePathProcess.Result result = ModulePathProcess.run(
                modulePath,
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(directory.toString()),
                List.of());

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("opened", result.property("outcome"),
                "the single engine provider must be resolved and invoked: " + result.output());
        assertTrue(Files.isDirectory(directory), "the engine must create the database directory");
        assertTrue(Files.exists(directory.resolve("MANIFEST")), "the engine must publish the genesis pair");
    }

    @Test
    void multipleProvidersFailWithInvalidConfiguration() throws IOException, InterruptedException {
        Path application = ModularFixture.compile(workspace, APPLICATION_MODULE,
                Map.of(
                        "module-info.java", FixtureSources.applicationModuleInfo(true),
                        "org/ozimdb/test/application/Application.java", FixtureSources.applicationClass()),
                NamedModules.allArtifacts());

        Path duplicateEngine = ModularFixture.compile(workspace, "ozimdb.internal.engine",
                Map.of(
                        "module-info.java", """
                                module ozimdb.internal.engine {
                                    requires ozimdb.api;
                                    provides org.ozim.db.api.internal.EngineProvider
                                        with org.ozimdb.test.engine.FirstProvider,
                                             org.ozimdb.test.engine.SecondProvider;
                                }
                                """,
                        "org/ozimdb/test/engine/FirstProvider.java", """
                                package org.ozimdb.test.engine;

                                import org.ozim.db.api.Database;
                                import org.ozim.db.api.DatabaseBuilder;
                                import org.ozim.db.api.internal.EngineProvider;

                                public final class FirstProvider implements EngineProvider {

                                    public FirstProvider() {
                                    }

                                    @Override
                                    public Database create(DatabaseBuilder builder) {
                                        throw new UnsupportedOperationException("first provider");
                                    }
                                }
                                """,
                        "org/ozimdb/test/engine/SecondProvider.java", """
                                package org.ozimdb.test.engine;

                                import org.ozim.db.api.Database;
                                import org.ozim.db.api.DatabaseBuilder;
                                import org.ozim.db.api.internal.EngineProvider;

                                public final class SecondProvider implements EngineProvider {

                                    public SecondProvider() {
                                    }

                                    @Override
                                    public Database create(DatabaseBuilder builder) {
                                        throw new UnsupportedOperationException("second provider");
                                    }
                                }
                                """),
                List.of(NamedModules.artifact("ozimdb-api")));

        List<Path> modulePath = NamedModules.artifactsExcept("ozimdb-internal-engine");
        modulePath = new java.util.ArrayList<>(modulePath);
        modulePath.add(duplicateEngine);
        modulePath.add(application);

        Path directory = workspace.resolve("database");
        ModulePathProcess.Result result = ModulePathProcess.run(
                modulePath,
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(directory.toString()),
                List.of());

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("configuration", result.property("outcome"), result.output());
        assertEquals("INVALID_CONFIGURATION", result.property("code"), result.output());
        assertTrue(result.contains("Several OZimDB engine providers are resolvable"), result.output());
        assertTrue(result.contains("FirstProvider") && result.contains("SecondProvider"), result.output());
        assertFalse(Files.exists(directory), "no database directory may be created before the provider resolves");
    }

    @Test
    void theRepositoryDeclaresNoSecondServiceBootstrap() throws IOException {
        Path repository = Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
        List<String> productionRoots = List.of(
                "ozimdb-api/src/main/java",
                "ozimdb-internal-engine/src/main/java",
                "ozimdb-internal-schema/src/main/java",
                "ozimdb-internal-storage/src/main/java",
                "ozimdb-internal-query/src/main/java",
                "ozimdb-internal-history/src/main/java",
                "ozimdb-internal-crypto/src/main/java",
                "ozimdb/src/main/java",
                "ozimdb-cli/src/main/java");

        int lookups = 0;
        for (String productionRoot : productionRoots) {
            try (var files = Files.walk(repository.resolve(productionRoot))) {
                for (Path file : files.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().endsWith(".java"))
                        .toList()) {
                    int occurrences = count(Files.readString(file), "ServiceLoader.load");
                    assertTrue(occurrences <= 1,
                            file + " must not contain a second service bootstrap: " + occurrences + " lookups");
                    lookups += occurrences;
                }
            }
        }

        assertEquals(1, lookups,
                "the engine provider must be the one and only service bootstrap of the repository");
    }

    private static int count(String content, String needle) {
        int occurrences = 0;
        int index = content.indexOf(needle);
        while (index >= 0) {
            occurrences++;
            index = content.indexOf(needle, index + needle.length());
        }
        return occurrences;
    }
}
