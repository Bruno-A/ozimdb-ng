package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Proves the user-facing documentation describes the shipped system.
 *
 * <p>The README is the entry point a consumer reads before the contracts:
 * it must not present the repository as a build skeleton awaiting later
 * tickets, and it must state the platform support, known limitations,
 * examples, CLI, and release-packaging facts the contracts fix. The ADR
 * series it points at must stay a contiguous numbered series.</p>
 */
class DocumentationConsistencyAcceptanceTest {

    @Test
    void readmeDescribesTheShippedSystem() throws IOException {
        String readme = Files.readString(repositoryDirectory().resolve("README.md"))
                .toLowerCase(Locale.ROOT);

        assertFalse(readme.contains("subsequent tickets"),
                "the README must not present shipped behavior as future work");
        assertFalse(readme.contains("build skeleton; database behavior is implemented"),
                "the README must not describe the repository as a skeleton");

        assertTrue(readme.contains("windows"), "the README must state the Windows posture");
        assertTrue(readme.contains("durability_unsupported"),
                "the README must name the fail-fast Windows durability code");
        assertTrue(readme.contains("known limitations"),
                "the README must carry a known-limitations section");
        assertTrue(readme.contains("qualified"),
                "the README must qualify the strict-local durability claim");

        assertTrue(readme.contains("seven examples"),
                "the README must name the seven acceptance-run examples");
        assertTrue(readme.contains("verify") && readme.contains("export")
                        && readme.contains("restore"),
                "the README must document the CLI verify/export/restore commands");
        assertTrue(readme.contains("benchmark smoke"),
                "the README must state that clean acceptance runs benchmark Smoke");
        assertTrue(readme.contains("no numerical") || readme.contains("without numerical"),
                "the README must state that benchmark Smoke carries no numerical assertion");
        assertTrue(readme.contains("reproducib"),
                "the README must state the release-artifact reproducibility properties");
    }

    @Test
    void adrSeriesIsContiguousFrom0001() throws IOException {
        Path adrDirectory = repositoryDirectory().resolve("docs/adr");
        List<String> files;
        try (Stream<Path> stream = Files.list(adrDirectory)) {
            files = stream.map(path -> path.getFileName().toString()).sorted().toList();
        }
        assertFalse(files.isEmpty(), "the ADR series must exist");
        for (int index = 0; index < files.size(); index++) {
            String expectedPrefix = String.format(Locale.ROOT, "%04d-", index + 1);
            assertTrue(files.get(index).startsWith(expectedPrefix),
                    "ADR series must be contiguous; expected " + expectedPrefix
                            + "* but found " + files.get(index) + " in " + files);
        }
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
    }
}
