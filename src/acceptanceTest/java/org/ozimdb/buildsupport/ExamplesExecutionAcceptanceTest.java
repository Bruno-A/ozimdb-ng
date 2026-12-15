package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the Graph/Schema, Query/Index, and History/Audit examples actually
 * run (tickets 17, 22, 26).
 *
 * <p>Compiling is not passing: the basic-CRUD, schema-evolution-upcaster,
 * supported-cycle, query/index, signed-integrity, and offline-history
 * examples run as real mains of the {@code ozimdb.examples} module on a real
 * module path against fresh database directories, and each asserts its own
 * observable outcome before printing it.</p>
 */
class ExamplesExecutionAcceptanceTest {

    @TempDir
    Path workspace;

    @Test
    void basicCrudExamplePersistsAndReadsBack() throws Exception {
        ModulePathProcess.Result result = runExample(
                "org.ozim.db.examples.BasicCrudExample", "crud");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("alice|100", result.property("loaded"), result.output());
    }

    @Test
    void schemaEvolutionExampleMigratesTheStoredAccount() throws Exception {
        ModulePathProcess.Result result = runExample(
                "org.ozim.db.examples.SchemaEvolutionUpcasterExample", "evolution");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("alice|100", result.property("migrated"), result.output());
    }

    @Test
    void queryAndIndexExampleMatchesThroughTheIndex() throws Exception {
        ModulePathProcess.Result result = runExample(
                "org.ozim.db.examples.QueryAndIndexExample", "query-index");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("alice|100", result.property("matched"), result.output());
    }

    @Test
    void signedIntegrityExampleCreatesASignedDatabaseThatVerifies() throws Exception {
        ModulePathProcess.Result result = runExample(
                "org.ozim.db.examples.SignedIntegrityExample", "signed");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("VALID", result.property("verification"), result.output());
        assertEquals("VERIFIED", result.property("authenticity"), result.output());
    }

    @Test
    void offlineHistoryExampleVerifiesMaterializesExportsAndRestores() throws Exception {
        Path directory = workspace.resolve("offline");
        Files.createDirectories(directory);
        Path source = directory.resolve("source");
        Path export = directory.resolve("export.json");
        Path restored = directory.resolve("restored");
        List<Path> modulePath = NamedModules.allArtifacts();
        ModulePathProcess.Result result = ModulePathProcess.run(
                modulePath,
                List.of(),
                "ozimdb.examples",
                "org.ozim.db.examples.OfflineHistoryExample",
                List.of(source.toString(), export.toString(), restored.toString()),
                List.of());

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("VALID", result.property("verification"), result.output());
        assertEquals("1", result.property("materialized"), result.output());
        assertEquals("alice|100", result.property("account"), result.output());
        assertEquals("1", result.property("restored"), result.output());
        assertTrue(Files.isRegularFile(export), "the example export must exist");
        assertTrue(Files.isDirectory(restored), "the example restore must exist");
    }

    @Test
    void modularApplicationExampleOpensCallsiteAndModelAndQueries() throws Exception {
        ModulePathProcess.Result result = runExample(
                "org.ozim.db.examples.ModularApplicationExample", "modular");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("alice|100", result.property("modular"), result.output());
    }

    @Test
    void cyclicGraphExamplePreservesManagedIdentity() throws Exception {
        ModulePathProcess.Result result = runExample(
                "org.ozim.db.examples.CyclicGraphExample", "cycle");

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true|first|second", result.property("cycle"), result.output());
    }

    private ModulePathProcess.Result runExample(String mainClass, String name) throws IOException, InterruptedException {
        Path directory = workspace.resolve(name);
        Files.createDirectories(directory);
        List<Path> modulePath = NamedModules.allArtifacts();
        assertTrue(modulePath.stream().anyMatch(path ->
                        path.equals(NamedModules.artifact("ozimdb-examples"))),
                "the examples module artifact must be on the module path");
        return ModulePathProcess.run(
                modulePath,
                List.of(),
                "ozimdb.examples",
                mainClass,
                List.of(directory.resolve("database").toString()),
                List.of());
    }
}
