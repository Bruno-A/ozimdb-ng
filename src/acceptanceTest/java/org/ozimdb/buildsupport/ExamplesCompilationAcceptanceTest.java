package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.module.ModuleDescriptor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;

/**
 * Proves that the example sources compile and stay free of workarounds.
 *
 * <p>The examples are the executable documentation of the public API. They
 * compile during every acceptance build, they require only the aggregate
 * module, and they never name an internal implementation module.</p>
 */
class ExamplesCompilationAcceptanceTest {

    private static final List<String> EXAMPLES = List.of(
            "org.ozim.db.examples.BasicCrudExample",
            "org.ozim.db.examples.QueryAndIndexExample",
            "org.ozim.db.examples.SchemaEvolutionUpcasterExample",
            "org.ozim.db.examples.CyclicGraphExample",
            "org.ozim.db.examples.SignedIntegrityExample",
            "org.ozim.db.examples.OfflineHistoryExample",
            "org.ozim.db.examples.ModularApplicationExample");

    @Test
    void everyAcceptedExampleIsShippedInTheExampleModule() throws IOException {
        Path artifact = artifact("ozimdb-examples");
        try (JarFile jar = new JarFile(artifact.toFile())) {
            for (String example : EXAMPLES) {
                assertTrue(jar.getEntry(example.replace('.', '/') + ".class") != null,
                        "the example module must ship " + example);
            }
        }
    }

    @Test
    void theExampleModuleRequiresOnlyTheAggregate() {
        ModuleDescriptor descriptor = NamedModules.descriptor("ozimdb.examples");

        List<String> required = descriptor.requires().stream()
                .map(ModuleDescriptor.Requires::name)
                .sorted()
                .toList();
        assertEquals(List.of("java.base", "ozimdb"), required,
                "an example application requires only the aggregate module");
        assertFalse(descriptor.requires().stream()
                        .anyMatch(requirement -> requirement.name().startsWith("ozimdb.internal")),
                "an example application must not name an internal implementation module");
    }

    @Test
    void theExampleModuleOpensOnlyToTheApiModule() {
        ModuleDescriptor descriptor = NamedModules.descriptor("ozimdb.examples");

        assertFalse(descriptor.opens().isEmpty(),
                "the example application must open its callsite and model packages");
        for (ModuleDescriptor.Opens opens : descriptor.opens()) {
            assertEquals(Set.of("ozimdb.api"), opens.targets(),
                    "an example application opens only to the API module");
        }
    }

    @Test
    void theExampleModuleCarriesNoBenchmarkDependency() throws IOException {
        String lockFile = Files.readString(repositoryDirectory().resolve("ozimdb-examples/gradle.lockfile"));

        assertFalse(lockFile.contains("jmh"), "the example module must not depend on JMH");
        assertFalse(lockFile.contains("junit"), "the example module must not depend on JUnit");
    }

    private static Path artifact(String projectName) {
        String artifact = System.getProperty("ozimdb.module." + projectName);
        if (artifact == null) {
            throw new AssertionError("Missing artifact path for " + projectName);
        }
        return Path.of(artifact);
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
    }
}
