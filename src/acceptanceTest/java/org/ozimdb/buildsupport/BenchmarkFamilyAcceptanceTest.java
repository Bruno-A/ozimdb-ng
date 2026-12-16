package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Proves the benchmark Smoke covers every benchmark family its gates require.
 *
 * <p>The Durable Core gate requires the transaction, recovery, checkpoint,
 * storage, and graph-write families, the Graph/Schema gate adds schema
 * evolution, the Query/Index gate adds query, index, and index-rebuild, and
 * the History/Audit gate adds offline history.
 * The Foundation skeleton benchmark alone does not satisfy any of them, so
 * the compiled benchmark classes and the JMH benchmark list must name every
 * family, and the Smoke run must select the whole benchmark package rather
 * than one class.</p>
 */
class BenchmarkFamilyAcceptanceTest {

    private static final List<String> FAMILIES = List.of(
            "TransactionBenchmark",
            "RecoveryBenchmark",
            "CrashTailRecoveryBenchmark",
            "CheckpointBenchmark",
            "StorageBenchmark",
            "GraphWriteBenchmark",
            "SchemaEvolutionBenchmark",
            "QueryIndexBenchmark",
            "OfflineHistoryBenchmark");

    @Test
    void everyDurableCoreBenchmarkFamilyIsCompiled() throws IOException {
        Path classes = benchmarkClasses();

        for (String family : FAMILIES) {
            assertTrue(
                    Files.isRegularFile(classes.resolve("org/ozimdb/benchmarks/" + family + ".class")),
                    "The " + family + " family must compile");
        }
        assertTrue(
                Files.isRegularFile(classes.resolve("org/ozimdb/benchmarks/BuildSkeletonBenchmark.class")),
                "The Foundation skeleton benchmark stays part of the Smoke workload");
    }

    @Test
    void theJmhBenchmarkListNamesEveryFamily() throws IOException {
        Path classes = benchmarkClasses();
        Path list = classes.resolve("META-INF/BenchmarkList");
        assertTrue(Files.isRegularFile(list), "The JMH benchmark list must exist");

        String content = Files.readString(list);
        for (String family : FAMILIES) {
            assertTrue(
                    content.contains("org.ozimdb.benchmarks." + family),
                    "The JMH benchmark list must name the " + family + " family: " + content);
        }
    }

    @Test
    void everyDatabaseBenchmarkFamilyDeclaresAnIntegrityModeParameter() throws IOException {
        Path list = benchmarkClasses().resolve("META-INF/BenchmarkList");
        String content = Files.readString(list);

        // The Full baseline (ticket 30) varies Integrity Mode order across its
        // three retained runs; a family that opens a database must therefore
        // declare the mode as a JMH parameter so each raw result records the
        // mode it actually ran under. The skeleton benchmark opens nothing.
        for (String family : FAMILIES) {
            boolean found = false;
            for (String line : content.lines().toList()) {
                if (line.contains("org.ozimdb.benchmarks." + family + " ")) {
                    found = true;
                    // JMH encodes the parameter values in this list, so the
                    // mode names themselves are proven from the retained JMH
                    // JSON parameters of the Smoke/Full runs; here only the
                    // declared parameter is pinned.
                    org.junit.jupiter.api.Assertions.assertTrue(
                            line.contains("integrityMode"),
                            "The " + family + " benchmark must declare an integrityMode parameter: " + line);
                }
            }
            assertTrue(found, "The JMH benchmark list must name the " + family + " family");
        }
    }

    @Test
    void theSmokeRunSelectsTheWholeBenchmarkPackage() throws IOException {
        Path build = repositoryDirectory().resolve("build.gradle.kts");
        String content = Files.readString(build);

        assertTrue(
                content.contains("listOf(\"org.ozimdb.benchmarks\")"),
                "The Smoke run must select the whole benchmark package, not one class");
        // The skeleton class name legitimately appears as one selector among
        // the Full bundle's family groups (ticket 30); the Smoke selector
        // above is the package, never that single class.
    }

    private static Path benchmarkClasses() {
        String configured = System.getProperty("ozimdb.benchmarkClassesDirectory");
        if (configured == null || configured.isBlank()) {
            throw new AssertionError("Missing benchmark classes directory");
        }
        return Path.of(configured);
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", ".")).toAbsolutePath().normalize();
    }
}
