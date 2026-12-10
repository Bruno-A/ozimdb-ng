package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Proves the version-1 mutation-log failure taxonomy has no dead constant.
 *
 * <p>{@code MutationLogFailure} is a closed taxonomy: every constant names a
 * definitive outcome the engine maps to a public {@code ErrorCode}. A constant
 * the storage module never throws can never occur, so any engine branch that
 * maps it is unreachable and the public code it names is unreachable too. That
 * is a silent hole in the error taxonomy, and it is invisible to a behavioural
 * suite because no scenario can reach it.</p>
 *
 * <p>This is a source guard for the same reason the banned-API scan is: it
 * catches the shape wherever a new failure is added, not only where a fixture
 * happens to reach it.</p>
 */
class MutationLogFailureTaxonomyAcceptanceTest {

    private static final String STORAGE_MODULE = "ozimdb-internal-storage";
    private static final String ENGINE_MODULE = "ozimdb-internal-engine";
    private static final String TAXONOMY =
            "org/ozim/db/internal/storage/log/MutationLogFailure.java";
    private static final String ENGINE_FAILURES =
            "org/ozim/db/internal/engine/EngineFailures.java";

    private static final Pattern ENUM_CONSTANT = Pattern.compile("(?m)^ {4}([A-Z][A-Z0-9_]*),?\\s*$");

    @Test
    void everyFailureConstantIsThrownByTheStorageModule() throws IOException {
        Path repository = repositoryDirectory();
        Set<String> constants = taxonomyConstants(repository);
        Set<String> thrown = thrownConstants(repository);
        Set<String> dead = new LinkedHashSet<>(constants);
        dead.removeAll(thrown);

        assertTrue(
                dead.isEmpty(),
                "Every MutationLogFailure constant names an outcome the storage module can produce. "
                        + "A constant nothing throws can never occur, so the engine branch that maps it is "
                        + "unreachable and the public code it names is unreachable too. Either throw it or "
                        + "remove it:\n" + String.join("\n", dead));
    }

    @Test
    void everyEngineMappingBranchNamesAThrowableConstant() throws IOException {
        Path repository = repositoryDirectory();
        Set<String> constants = taxonomyConstants(repository);
        Set<String> thrown = thrownConstants(repository);
        List<String> findings = new ArrayList<>();
        for (String mapped : engineMappedConstants(repository)) {
            if (!constants.contains(mapped)) {
                findings.add("the engine maps " + mapped + ", which is not a MutationLogFailure constant");
            } else if (!thrown.contains(mapped)) {
                findings.add("the engine maps " + mapped + ", which the storage module never throws");
            }
        }

        assertTrue(
                findings.isEmpty(),
                "Every engine branch over the mutation-log taxonomy must name a constant the storage "
                        + "module can actually throw:\n" + String.join("\n", findings));
    }

    private static Set<String> taxonomyConstants(Path repository) throws IOException {
        Path file = repository.resolve(STORAGE_MODULE).resolve("src/main/java").resolve(TAXONOMY);
        Set<String> constants = new LinkedHashSet<>();
        Matcher matcher = ENUM_CONSTANT.matcher(Files.readString(file));
        while (matcher.find()) {
            constants.add(matcher.group(1));
        }
        return constants;
    }

    private static Set<String> thrownConstants(Path repository) throws IOException {
        Set<String> thrown = new LinkedHashSet<>();
        Path sourceRoot = repository.resolve(STORAGE_MODULE).resolve("src/main/java");
        try (var files = Files.walk(sourceRoot)) {
            for (Path file : files.filter(path -> path.getFileName().toString().endsWith(".java")).toList()) {
                // Every reference to a constant in the storage module either builds the
                // exception that carries it or compares against one. Only a comparison
                // proves nothing: a constant that is merely compared against is never
                // produced.
                String text = Files.readString(file)
                        .replaceAll("[!=]= MutationLogFailure\\.([A-Z][A-Z0-9_]*)", " ");
                Matcher matcher = Pattern.compile("MutationLogFailure\\.([A-Z][A-Z0-9_]*)").matcher(text);
                while (matcher.find()) {
                    thrown.add(matcher.group(1));
                }
            }
        }
        return thrown;
    }

    private static Set<String> engineMappedConstants(Path repository) throws IOException {
        Path file = repository.resolve(ENGINE_MODULE).resolve("src/main/java").resolve(ENGINE_FAILURES);
        String text = Files.readString(file).replaceAll("\\s+", " ");
        Set<String> mapped = new LinkedHashSet<>();
        Matcher matcher = Pattern.compile("case\\s+([A-Z][A-Z0-9_]*(?:\\s*,\\s*[A-Z][A-Z0-9_]*)*)\\s*->").matcher(text);
        while (matcher.find()) {
            for (String label : matcher.group(1).split(",")) {
                mapped.add(label.trim());
            }
        }
        return mapped;
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", ".")).toAbsolutePath().normalize();
    }
}
