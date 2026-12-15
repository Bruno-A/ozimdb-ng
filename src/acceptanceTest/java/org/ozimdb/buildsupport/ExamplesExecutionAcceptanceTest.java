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
 * Proves the Graph/Schema and Query/Index examples actually run (tickets 17, 22).
 *
 * <p>Compiling is not passing: the basic-CRUD, schema-evolution-upcaster,
 * supported-cycle, and query/index examples run as real mains of the
 * {@code ozimdb.examples} module on a real module path against fresh database
 * directories, and each asserts its own observable outcome before printing it.
 * The remaining examples belong to later milestones and stay compile-proven
 * only.</p>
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
