package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Proves production bounds checks cannot overflow an {@code int}.
 *
 * <p>An overflow-shaped comparison such as {@code position + length > limit}
 * passes on every ordinary payload and fails only on a hostile length near
 * {@code Integer.MAX_VALUE}, which is exactly the case a happy-path suite misses.
 * The positive form is {@code length > limit - position}. Like the banned-API
 * scan, this is a source guard: it catches the shape wherever a new reader is
 * copied, not only where a fixture happens to reach it.</p>
 *
 * <p>The sibling shape is a length <em>computed</em> from a constant plus
 * another length in {@code int} arithmetic: {@code FIXED_LENGTH + keyIdBytes.length}
 * wraps before any comparison sees it. The positive form computes the total in
 * {@code long} and narrows it once.</p>
 */
class BoundsArithmeticAcceptanceTest {

    private static final Pattern OVERFLOW_SHAPED =
            Pattern.compile("\\b(?:position|offset|from)\\s*\\+\\s*(?:length|size)\\s*[<>]");

    private static final Pattern CONSTANT_PLUS_LENGTH = Pattern.compile(
            "(?:\\bint\\s+\\w+\\s*=|\\breturn\\s+)(?![^;]*\\blong\\b)[^;]*"
                    + "\\b[A-Z][A-Z0-9_]{2,}\\s*\\+\\s*[^;]*\\b\\w*(?:[Ll]ength|[Ss]ize)\\b");

    @Test
    void productionSourcesCompareBoundsWithoutOverflow() throws IOException {
        Path repository = repositoryDirectory();
        List<String> findings = new ArrayList<>();
        try (var modules = Files.list(repository)) {
            for (Path module : modules.filter(Files::isDirectory).toList()) {
                Path sourceRoot = module.resolve("src/main/java");
                if (!Files.isDirectory(sourceRoot)) {
                    continue;
                }
                try (var files = Files.walk(sourceRoot)) {
                    for (Path file : files.filter(BoundsArithmeticAcceptanceTest::isJavaSource).toList()) {
                        List<String> lines = Files.readAllLines(file);
                        for (int index = 0; index < lines.size(); index++) {
                            if (OVERFLOW_SHAPED.matcher(lines.get(index)).find()) {
                                findings.add(repository.relativize(file) + ":"
                                        + (index + 1) + ": " + lines.get(index).trim());
                            }
                        }
                    }
                }
            }
        }

        assertTrue(
                findings.isEmpty(),
                "Compare bounds as `length > limit - position` so a hostile length cannot wrap negative:\n"
                        + String.join("\n", findings));
    }

    @Test
    void productionSourcesComputeLengthTotalsInLong() throws IOException {
        Path repository = repositoryDirectory();
        List<String> findings = new ArrayList<>();
        try (var modules = Files.list(repository)) {
            for (Path module : modules.filter(Files::isDirectory).toList()) {
                Path sourceRoot = module.resolve("src/main/java");
                if (!Files.isDirectory(sourceRoot)) {
                    continue;
                }
                try (var files = Files.walk(sourceRoot)) {
                    for (Path file : files.filter(BoundsArithmeticAcceptanceTest::isJavaSource).toList()) {
                        List<String> lines = Files.readAllLines(file);
                        for (int index = 0; index < lines.size(); index++) {
                            if (CONSTANT_PLUS_LENGTH.matcher(lines.get(index)).find()) {
                                findings.add(repository.relativize(file) + ":"
                                        + (index + 1) + ": " + lines.get(index).trim());
                            }
                        }
                    }
                }
            }
        }

        assertTrue(
                findings.isEmpty(),
                "Compute a constant-plus-length total in long so it cannot wrap before a comparison:\n"
                        + String.join("\n", findings));
    }

    @Test
    void theGuardRecognisesTheOverflowShapeAndTheSafeForm() {
        assertTrue(OVERFLOW_SHAPED.matcher("if (position + length > limit) {").find());
        assertTrue(OVERFLOW_SHAPED.matcher("if (offset + length > bytes.length) {").find());
        assertFalse(OVERFLOW_SHAPED.matcher("if (length > limit - position) {").find());
    }

    @Test
    void theGuardRecognisesTheConstantPlusLengthShapeAndTheSafeForm() {
        assertTrue(CONSTANT_PLUS_LENGTH.matcher("return FIXED_LENGTH + keyIdBytes.length;").find());
        assertTrue(CONSTANT_PLUS_LENGTH.matcher("int total = HEADER_LENGTH + payloadLength;").find());
        assertFalse(CONSTANT_PLUS_LENGTH.matcher("return (int) (FIXED_LENGTH + (long) keyIdBytes.length);").find());
        assertFalse(CONSTANT_PLUS_LENGTH.matcher("long total = HEADER_LENGTH + payloadLength;").find());
    }

    private static boolean isJavaSource(Path file) {
        return file.getFileName().toString().endsWith(".java");
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
    }
}
