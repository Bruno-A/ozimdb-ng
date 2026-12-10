package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Proves the fixture failure protocol of the JPMS fixture harness.
 *
 * <p>The harness requires every fixture to print {@code scenario.ok=true} and
 * the runner to fail on its absence. The protocol is a fixed syntactic pattern,
 * so a check owns it: a fixture source that declares a main class must print
 * the marker, whatever it is called and wherever it lives.</p>
 */
class FixtureProtocolAcceptanceTest {

    // The literals are split so the check never matches its own source.
    private static final String MAIN_DECLARATION = "public static void main" + "(";
    private static final String MARKER = "scenario" + ".ok";

    /**
     * The sources that declare a main without being a fixture: the fixture that
     * exists to prove the harness stops a child that never completes, and the
     * launcher that runs a fixture rather than being one.
     */
    private static final List<String> EXEMPT = List.of(
            "org/ozimdb/jpms/HangingFixture.java",
            "org/ozimdb/storage/FixtureLauncher.java");

    @Test
    void everyFixtureSourcePrintsTheCompletionMarker() throws IOException {
        List<String> findings = new ArrayList<>();
        for (Path source : fixtureSources()) {
            if (isExempt(source)) {
                continue;
            }
            String content = Files.readString(source);
            if (!content.contains(MAIN_DECLARATION)) {
                continue;
            }
            if (!content.contains(MARKER)) {
                findings.add(source + " declares a fixture main but never prints " + MARKER);
            }
        }

        assertTrue(findings.isEmpty(), String.join("\n", findings));
    }

    @Test
    void theHarnessStatesTheProtocol() throws IOException {
        String harness = Files.readString(
                repositoryDirectory().resolve("docs/testing/jpms-fixture-harness.md"));

        assertTrue(harness.contains("scenario.ok=true"),
                "The fixture harness must state the completion marker it requires");
    }

    private static boolean isExempt(Path source) {
        Path root = repositoryDirectory().resolve("src/acceptanceTest/java");
        String relative = root.relativize(source).toString().replace('\\', '/');
        return EXEMPT.contains(relative);
    }

    private static List<Path> fixtureSources() throws IOException {
        Path root = repositoryDirectory().resolve("src/acceptanceTest/java");
        try (Stream<Path> files = Files.walk(root)) {
            return files.filter(path -> path.getFileName().toString().endsWith(".java"))
                    .sorted()
                    .toList();
        }
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", ".")).toAbsolutePath().normalize();
    }
}
