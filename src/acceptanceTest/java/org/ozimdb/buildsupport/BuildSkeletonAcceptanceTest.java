package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.lang.module.ModuleFinder;
import java.lang.module.ModuleReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class BuildSkeletonAcceptanceTest {

    private static final Map<String, String> EXPECTED_MODULES =
            Map.ofEntries(
                    Map.entry("ozimdb-api", "ozimdb.api"),
                    Map.entry("ozimdb-internal-schema", "ozimdb.internal.schema"),
                    Map.entry("ozimdb-internal-storage", "ozimdb.internal.storage"),
                    Map.entry("ozimdb-internal-query", "ozimdb.internal.query"),
                    Map.entry("ozimdb-internal-history", "ozimdb.internal.history"),
                    Map.entry("ozimdb-internal-crypto", "ozimdb.internal.crypto"),
                    Map.entry("ozimdb-internal-engine", "ozimdb.internal.engine"),
                    Map.entry("ozimdb", "ozimdb"),
                    Map.entry("ozimdb-cli", "ozimdb.cli"),
                    Map.entry("ozimdb-test-support", "ozimdb.test.support"),
                    Map.entry("ozimdb-examples", "ozimdb.examples"));

    @Test
    void moduleArtifactsHaveNamedDescriptorsAndJava17Bytecode() throws IOException {
        for (Map.Entry<String, String> expected : EXPECTED_MODULES.entrySet()) {
            String artifactPath = System.getProperty("ozimdb.module." + expected.getKey());
            assertNotNull(artifactPath, "Missing artifact path for " + expected.getKey());

            Path artifact = Path.of(artifactPath);
            try (JarFile jar = new JarFile(artifact.toFile())) {
                JarEntry descriptor = jar.getJarEntry("module-info.class");
                assertNotNull(descriptor, expected.getValue() + " has no module descriptor");
                try (DataInputStream bytes = new DataInputStream(jar.getInputStream(descriptor))) {
                    assertEquals(0xCAFEBABE, bytes.readInt(), "Invalid class-file magic");
                    bytes.readUnsignedShort();
                    assertEquals(61, bytes.readUnsignedShort(), "Expected Java 17 class-file version");
                }
            }

            ModuleReference reference = ModuleFinder.of(artifact).find(expected.getValue())
                    .orElseThrow(() -> new AssertionError("Missing named module " + expected.getValue()));
            assertEquals(expected.getValue(), reference.descriptor().name());
            assertFalse(reference.descriptor().isAutomatic());
        }
    }

    @Test
    void environmentManifestRecordsReproducibleBuildInputs() throws IOException {
        Path evidenceDirectory = Path.of(System.getProperty("ozimdb.evidenceDirectory", "build/evidence"));
        String manifest = Files.readString(evidenceDirectory.resolve("environment.json"));

        assertTrue(hasField(manifest, "schemaVersion", "1"));
        assertTrue(hasField(manifest, "targetRelease", "17"));
        assertTrue(hasField(manifest, "wrapperVersion", "8.14.6"));
        assertTrue(Pattern.compile("\"buildJavaVersion\"\\s*:\\s*\"17[^\"]*\"")
                .matcher(manifest)
                .find());
        assertTrue(Pattern.compile("\"compileToolchainVersion\"\\s*:\\s*\"17[^\"]*\"")
                .matcher(manifest)
                .find());
        assertTrue(Pattern.compile("\"gitRevision\"\\s*:\\s*\"[0-9a-f]{40}\"")
                .matcher(manifest)
                .find());
        assertTrue(Pattern.compile("\"taskRequests\"\\s*:\\s*\\[\\s*\"[^\"]+\"")
                .matcher(manifest)
                .find());
    }

    @Test
    void requiredTasksExposeWiredEntryPoints() throws IOException {
        Path evidenceDirectory = Path.of(System.getProperty("ozimdb.evidenceDirectory", "build/evidence"));
        String model = Files.readString(evidenceDirectory.resolve("build-model.json"));

        assertTrue(hasArrayItem(model, "tasks", ":acceptance"));
        assertTrue(hasArrayItem(model, "tasks", ":qualifiedAcceptance"));
        assertTrue(hasArrayItem(model, "tasks", ":benchmarkFull"));
        assertTrue(hasArrayItem(model, "tasks", ":writeApiManifest"));
        assertTrue(hasArrayItem(model, "tasks", ":writeModuleManifest"));
        assertTrue(hasArrayItem(model, "tasks", ":checkApiCompatibility"));
        assertTrue(hasArrayItem(model, "tasks", ":updateApiBaseline"));
        assertTrue(hasArrayItem(model, "tasks", ":stageBuildSupportToolSources"));
        assertTrue(hasArrayItem(model, "acceptanceDependencies", ":acceptanceTest"));
        assertTrue(hasArrayItem(model, "acceptanceDependencies", ":collectAcceptanceEvidence"));
        assertTrue(hasArrayItem(model, "acceptanceDependencies", ":writeAcceptanceSummary"));
        assertTrue(hasArrayItem(model, "acceptanceDependencies", ":writeApiManifest"));
        assertTrue(hasArrayItem(model, "acceptanceDependencies", ":writeModuleManifest"));
        assertTrue(hasArrayItem(model, "acceptanceDependencies", ":checkApiCompatibility"));
        assertFalse(hasArrayItem(model, "acceptanceDependencies", ":updateApiBaseline"));
        assertTrue(hasArrayItem(model, "acceptanceTestDependencies", ":writeApiManifest"));
        assertTrue(hasArrayItem(model, "acceptanceTestDependencies", ":writeModuleManifest"));
        assertTrue(hasArrayItem(model, "acceptanceTestDependencies", ":checkApiCompatibility"));
        assertTrue(hasArrayItem(model, "verifyAcceptanceEvidenceDependencies", ":writeApiManifest"));
        assertTrue(hasArrayItem(model, "verifyAcceptanceEvidenceDependencies", ":writeModuleManifest"));
        assertTrue(hasArrayItem(model, "verifyAcceptanceEvidenceDependencies", ":checkApiCompatibility"));
        assertTrue(hasArrayItem(model, "apiCompatibilityDependencies", ":writeApiManifest"));
        assertTrue(hasArrayItem(model, "qualifiedAcceptanceDependencies", ":acceptance"));
        assertTrue(hasArrayItem(model, "qualifiedAcceptanceDependencies", ":writeQualifiedAcceptanceEvidence"));
        assertTrue(hasArrayItem(model, "benchmarkFullDependencies", ":benchmarkFullRun"));
        assertTrue(hasArrayItem(model, "benchmarkFullDependencies", ":writeBenchmarkFullEvidence"));
        assertTrue(hasArrayItem(model, "benchmarkSmokeDependencies", ":benchmarkSmokeRun"));
        assertTrue(hasArrayItem(model, "benchmarkSmokeDependencies", ":writeBenchmarkSmokeEvidence"));
    }

    @Test
    void benchmarkSourceSetCompilesAndJmhStaysBenchmarkOnly() throws IOException {
        Path evidenceDirectory = Path.of(System.getProperty("ozimdb.evidenceDirectory", "build/evidence"));
        String model = Files.readString(evidenceDirectory.resolve("build-model.json"));
        assertTrue(hasArrayItem(model, "sourceSets", "benchmark"));
        assertTrue(hasArrayItem(model, "benchmarkJmhDependencies", "org.openjdk.jmh:jmh-core"));
        assertFalse(hasArrayItem(model, "apiJmhDependencies", "org.openjdk.jmh:jmh-core"));
        assertTrue(hasField(model, "benchmarkSmokeForks", "1"));
        assertTrue(hasField(model, "benchmarkSmokeWarmupIterations", "1"));
        assertTrue(hasField(model, "benchmarkSmokeMeasurementIterations", "1"));
        assertTrue(hasField(model, "benchmarkFullForks", "3"));
        assertTrue(hasField(model, "benchmarkFullWarmupIterations", "5"));
        assertTrue(hasField(model, "benchmarkFullMeasurementIterations", "10"));
        assertTrue(hasField(model, "benchmarkFullGcProfiling", "true"));

        String classesPath = System.getProperty("ozimdb.benchmarkClassesDirectory");
        assertNotNull(classesPath, "Missing benchmark classes directory");
        Path classes = Path.of(classesPath);
        assertTrue(Files.isRegularFile(classes.resolve("org/ozimdb/benchmarks/BuildSkeletonBenchmark.class")));
        try (Stream<Path> files = Files.walk(classes)) {
            assertTrue(files.anyMatch(path -> path.getFileName().toString().contains("_jmhType")));
        }
    }

    @Test
    void dependenciesAreVerifiedAndLocked() throws IOException {
        Path evidenceDirectory = Path.of(System.getProperty("ozimdb.evidenceDirectory", "build/evidence"));
        String model = Files.readString(evidenceDirectory.resolve("build-model.json"));
        assertTrue(hasField(model, "dependencyVerificationMode", "STRICT"));
        assertTrue(hasField(model, "dependencyLockingMode", "STRICT"));

        Path repository = repositoryDirectory();
        String verification = Files.readString(repository.resolve("gradle/verification-metadata.xml"));
        assertTrue(verification.contains("<verify-metadata>true</verify-metadata>"));
        assertTrue(verification.contains("org.junit"));
        assertTrue(verification.contains("org.openjdk.jmh"));
        assertTrue(Pattern.compile("<sha256 value=\"[0-9a-f]{64}\"").matcher(verification).find());

        String rootLocks = Files.readString(repository.resolve("gradle.lockfile"));
        assertTrue(rootLocks.contains("org.junit.jupiter:junit-jupiter:5.13.4"));
        assertTrue(rootLocks.contains("org.junit.platform:junit-platform-launcher:1.13.4"));

        String benchmarkLocks = Files.readString(repository.resolve("ozimdb-benchmarks/gradle.lockfile"));
        assertTrue(benchmarkLocks.contains("org.openjdk.jmh:jmh-core:1.37"));
        assertTrue(benchmarkLocks.contains("org.openjdk.jmh:jmh-generator-annprocess:1.37"));
    }

    @Test
    void buildAvoidsUnsafeAndNonPublicJvmWorkarounds() throws IOException {
        Path repository = repositoryDirectory();
        String unsafeType = "sun.misc." + "Unsafe";
        String internalPackage = "jdk." + "internal";
        String reflectivePackage = "sun." + "reflect";
        String addOpens = "--add-" + "opens";

        try (Stream<Path> files = Files.walk(repository)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String relative = repository.relativize(file).toString().replace(File.separatorChar, '/');
                if (relative.startsWith(".git/") || relative.startsWith(".gradle/")
                        || relative.contains("/build/") || relative.startsWith("build/")) {
                    continue;
                }
                String name = file.getFileName().toString();
                if (!name.endsWith(".java") && !name.endsWith(".kts") && !name.endsWith(".properties")) {
                    continue;
                }
                String content = Files.readString(file);
                assertFalse(content.contains(unsafeType), relative + " uses Unsafe");
                assertFalse(content.contains(internalPackage), relative + " uses JVM internals");
                assertFalse(content.contains(reflectivePackage), relative + " uses deprecated reflection internals");
                assertFalse(content.contains(addOpens), relative + " uses --add-" + "opens");
            }
        }

        Path evidenceDirectory = Path.of(System.getProperty("ozimdb.evidenceDirectory", "build/evidence"));
        String model = Files.readString(evidenceDirectory.resolve("build-model.json"));
        assertTrue(hasField(model, "buildCacheEnabled", "false"));
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
    }

    private static boolean hasArrayItem(String json, String arrayName, String expectedItem) {
        return Pattern.compile("\"" + Pattern.quote(arrayName) + "\"\\s*:\\s*\\[[^]]*\""
                        + Pattern.quote(expectedItem) + "\"",
                        Pattern.DOTALL)
                .matcher(json)
                .find();
    }

    private static boolean hasField(String json, String name, String expectedValue) {
        return Pattern.compile("\"" + Pattern.quote(name) + "\"\\s*:\\s*\"?"
                        + Pattern.quote(expectedValue) + "\"?")
                .matcher(json)
                .find();
    }
}
