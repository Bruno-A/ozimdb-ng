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

    @Test
    void moduleArtifactsHaveNamedDescriptorsAndJava17Bytecode() throws IOException {
        for (Map.Entry<String, String> expected : NamedModules.projectModules().entrySet()) {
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
        assertTrue(hasArrayItem(model, "qualifiedAcceptanceDependencies", ":verifyQualifiedEvidence"));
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
        assertTrue(hasField(model, "benchmarkConfidenceIntervalPercent", "99.9"));
        // Ticket 30: the Full bundle's harness version is recorded in the
        // build model and in every retained baseline manifest, and the
        // bundle executes as three ordered parts so scenario order can vary.
        assertTrue(hasField(model, "benchmarkHarnessVersion", "2"));
        assertTrue(hasField(model, "benchmarkFullParts", "3"));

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

    @Test
    void frozenBenchmarkRunsFailFastOnADirtyTreeAndEvidenceParsersFailClosed() throws IOException {
        // Retro 2026-12-16 (ticket 30): dirty-tree baseline runs executed for
        // ~1.5 h before their manifests revealed gitDirty; the Full parts now
        // refuse to start on a dirty tree, evidence parsers throw on a
        // missing/mistyped boolean instead of defaulting to a benign value,
        // and each run snapshots its own environment manifest.
        String build = Files.readString(repositoryDirectory().resolve("build.gradle.kts"));
        assertTrue(build.contains("requireCleanTree = true"),
                "Full benchmark parts must require a clean tree");
        assertTrue(build.contains("benchmarkFull requires a clean working tree"),
                "The clean-tree guard must fail with an actionable message");
        assertTrue(build.contains("benchmark-full-run$benchmarkRunIndex-environment.json"),
                "Each Full run must snapshot its environment manifest per run");

        Path buildSupport = repositoryDirectory().resolve("buildSrc/src/main/java/org/ozimdb/buildsupport");
        try (Stream<Path> files = Files.walk(buildSupport)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                if (file.getFileName().toString().equals("JsonSupport.java")) {
                    continue;
                }
                assertFalse(Files.readString(file).contains("instanceof Boolean"),
                        file.getFileName() + " must parse evidence booleans fail-closed via JsonSupport.bool");
            }
        }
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
