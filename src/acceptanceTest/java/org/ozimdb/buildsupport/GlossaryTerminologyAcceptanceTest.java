package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class GlossaryTerminologyAcceptanceTest {

    private static final List<BannedTerm> BANNED_TERMS = List.of(
            new BannedTerm(Pattern.compile("\\bdatabaseId\\b"), "databaseUuid"),
            new BannedTerm(Pattern.compile("\\bdatabase\\s+id\\b", Pattern.CASE_INSENSITIVE), "Database UUID"),
            new BannedTerm(Pattern.compile("\\bruntimeBindings\\b"), "runtimeJavaBindings"),
            new BannedTerm(Pattern.compile("\\bruntime\\s+bindings?\\b", Pattern.CASE_INSENSITIVE),
                    "Runtime Java Binding"),
            new BannedTerm(Pattern.compile("\\bindex\\s+snapshot\\b", Pattern.CASE_INSENSITIVE), "Index Catalog"),
            new BannedTerm(Pattern.compile("\\bpoint[\\s-]+in[\\s-]+time\\s+selectors?\\b",
                    Pattern.CASE_INSENSITIVE), "History Target"),
            new BannedTerm(Pattern.compile("\\btime\\s+selectors?\\b", Pattern.CASE_INSENSITIVE), "History Target"));

    @Test
    void apiSourcesUseGlossaryVocabulary() throws IOException {
        Path sourceRoot = repositoryDirectory().resolve("ozimdb-api/src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".java"))
                    .toList()) {
                List<String> lines = Files.readAllLines(file);
                for (int index = 0; index < lines.size(); index++) {
                    int lineNumber = index + 1;
                    for (BannedTerm term : BANNED_TERMS) {
                        assertFalse(
                                term.pattern().matcher(lines.get(index)).find(),
                                () -> file + ":" + lineNumber + " uses avoided vocabulary; use "
                                        + term.replacement());
                    }
                }
            }
        }
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
    }

    private record BannedTerm(Pattern pattern, String replacement) {
    }
}
