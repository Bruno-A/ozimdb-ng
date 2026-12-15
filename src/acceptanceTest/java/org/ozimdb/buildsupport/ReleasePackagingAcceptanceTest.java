package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Proves the release artifacts are reproducibly packaged from fixed inputs.
 *
 * <p>Every shipped module jar carries a {@code module-info.class}, its
 * entries in reproducible order with one normalized timestamp, and a
 * manifest with no build-time or host data. The module list retained in the
 * evidence names exactly the shipped modules, and the dependency lockfiles
 * report no third-party runtime dependency: JUnit appears only on the
 * acceptance classpaths and JMH only on the benchmark classpaths.</p>
 */
class ReleasePackagingAcceptanceTest {

    @Test
    void releaseArtifactsAreReproduciblyPackaged() throws IOException {
        for (Map.Entry<String, String> expected : NamedModules.projectModules().entrySet()) {
            Path artifact = NamedModules.artifact(expected.getKey());
            assertTrue(Files.isRegularFile(artifact),
                    expected.getValue() + " release artifact must exist: " + artifact);

            try (JarFile jar = new JarFile(artifact.toFile())) {
                assertNotNull(jar.getJarEntry("module-info.class"),
                        expected.getValue() + " must ship its module descriptor");
                assertEquals(Set.of("Manifest-Version"), attributeNames(jar),
                        expected.getValue() + " manifest must carry no build-time or host data");

                List<String> names = new ArrayList<>();
                List<JarEntry> entries = new ArrayList<>();
                jar.entries().asIterator().forEachRemaining(entry -> {
                    entries.add(entry);
                    names.add(entry.getName());
                });
                List<String> sorted = names.stream().sorted().toList();
                assertEquals(sorted, names,
                        expected.getValue() + " entries must be in reproducible order: " + names);

                long timestamp = entries.get(0).getTime();
                for (JarEntry entry : entries) {
                    assertEquals(timestamp, entry.getTime(),
                            expected.getValue() + " entry " + entry.getName()
                                    + " must carry the normalized reproducible timestamp");
                }
            }
        }
    }

    @Test
    void shippedModuleLockfilesCarryNoThirdPartyDependency() throws IOException {
        Path repository = repositoryDirectory();
        for (String projectName : NamedModules.projectModules().keySet()) {
            Path lockfile = repository.resolve(projectName + "/gradle.lockfile");
            assertTrue(Files.isRegularFile(lockfile),
                    projectName + " must ship a dependency lockfile report");
            for (String line : Files.readAllLines(lockfile)) {
                if (line.isBlank() || line.startsWith("#") || line.startsWith("empty=")) {
                    continue;
                }
                throw new AssertionError(projectName
                        + " shipped lockfile names a third-party dependency: " + line);
            }
        }
    }

    @Test
    void testAndBenchmarkDependenciesStayOffShippedClasspaths() throws IOException {
        Path repository = repositoryDirectory();

        for (String line : Files.readAllLines(repository.resolve("gradle.lockfile"))) {
            assertConfinedTo(line, "acceptanceTest", "root (JUnit is acceptance-only)");
        }
        for (String line : Files.readAllLines(
                repository.resolve("ozimdb-benchmarks/gradle.lockfile"))) {
            assertConfinedTo(line, "benchmark", "benchmark module (JMH is benchmark-only)");
        }
    }

    @Test
    void moduleListNamesExactlyTheReleaseArtifacts() throws IOException {
        String manifest = Files.readString(
                Path.of(System.getProperty("ozimdb.evidenceDirectory", "build/evidence"))
                        .resolve("module-manifest.json"));

        long moduleObjects = Pattern.compile("\"name\":\"[^\"]+\",\"open\":")
                .matcher(manifest)
                .results()
                .count();
        assertEquals(NamedModules.projectModules().size(), moduleObjects,
                "the module list must name exactly the shipped modules");
        for (String moduleName : NamedModules.projectModules().values()) {
            assertTrue(manifest.contains("\"name\":\"" + moduleName + "\",\"open\":"),
                    "the module list must name " + moduleName);
        }
    }

    private static Set<String> attributeNames(JarFile jar) throws IOException {
        assertNotNull(jar.getManifest(), "every release artifact must carry a manifest");
        Set<String> names = new java.util.TreeSet<>();
        for (Object name : jar.getManifest().getMainAttributes().keySet()) {
            names.add(name.toString());
        }
        return names;
    }

    private static void assertConfinedTo(String line, String prefix, String owner) {
        if (line.isBlank() || line.startsWith("#") || line.startsWith("empty=")) {
            return;
        }
        int separator = line.indexOf('=');
        assertTrue(separator > 0, "malformed lockfile line for " + owner + ": " + line);
        for (String configuration : line.substring(separator + 1).split(",")) {
            assertTrue(configuration.startsWith(prefix),
                    owner + " dependency must stay on " + prefix + "* classpaths: " + line);
        }
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
    }
}
