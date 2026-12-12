package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class JavaSourceLayoutAcceptanceTest {

    private static final int MAXIMUM_PRODUCTION_SOURCE_LINES = 700;

    private static final Pattern PACKAGE_DECLARATION =
            Pattern.compile("(?m)^\\s*package\\s+([A-Za-z0-9_.$]+)\\s*;");

    @Test
    void javaPackagesMatchTheirSourceDirectories() throws IOException {
        Path repository = repositoryDirectory();
        try (var files = Files.walk(repository)) {
            for (Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".java"))
                    .filter(JavaSourceLayoutAcceptanceTest::isSourceFile)
                    .toList()) {
                Path sourceRoot = sourceRoot(file);
                String expected = expectedPackage(sourceRoot, file);
                String content = Files.readString(file);
                Matcher matcher = PACKAGE_DECLARATION.matcher(content);
                String actual = matcher.find() ? matcher.group(1) : "";

                assertEquals(expected, actual, "Package/path mismatch in " + file);
                if (!file.getFileName().toString().equals("module-info.java")) {
                    assertFalse(actual.isEmpty(), "Missing package declaration in " + file);
                }
            }
        }
    }

    private static boolean isSourceFile(Path file) {
        String relative = repositoryDirectory().relativize(file).toString().replace('\\', '/');
        if (relative.startsWith(".git/") || relative.startsWith(".gradle/")
                || relative.contains("/build/") || relative.startsWith("build/")) {
            return false;
        }
        Path current = file.getParent();
        while (current != null && current.getFileName() != null
                && !current.getFileName().toString().equals("java")) {
            current = current.getParent();
        }
        if (current == null || current.getFileName() == null) {
            return false;
        }
        Path sourceSet = current.getParent();
        Path src = sourceSet == null ? null : sourceSet.getParent();
        return src != null && src.getFileName().toString().equals("src");
    }

    private static Path sourceRoot(Path file) {
        Path current = file.getParent();
        while (current != null && !current.getFileName().toString().equals("java")) {
            current = current.getParent();
        }
        if (current == null) {
            throw new IllegalStateException("No Java source root for " + file);
        }
        return current;
    }

    private static String expectedPackage(Path sourceRoot, Path file) {
        if (file.getFileName().toString().equals("module-info.java")) {
            return "";
        }
        Path relativeParent = sourceRoot.relativize(file).getParent();
        return relativeParent == null ? "" : relativeParent.toString().replace(File.separatorChar, '.');
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
    }

    @Test
    void noProductionSourceExceedsTheSizeCeiling() throws IOException {
        Path repository = repositoryDirectory();
        List<String> oversized = new ArrayList<>();
        try (var modules = Files.list(repository)) {
            for (Path module : modules.filter(Files::isDirectory).toList()) {
                Path sourceRoot = module.resolve("src/main/java");
                if (!Files.isDirectory(sourceRoot)) {
                    continue;
                }
                try (var files = Files.walk(sourceRoot)) {
                    for (Path file : files.filter(JavaSourceLayoutAcceptanceTest::isJavaSource).toList()) {
                        int lines = Files.readAllLines(file).size();
                        if (lines > MAXIMUM_PRODUCTION_SOURCE_LINES) {
                            oversized.add(repository.relativize(file) + " (" + lines + " lines)");
                        }
                    }
                }
            }
        }

        assertTrue(
                oversized.isEmpty(),
                "A production source over " + MAXIMUM_PRODUCTION_SOURCE_LINES
                        + " lines usually mixes responsibilities; extract a collaborator:\n"
                        + String.join("\n", oversized));
    }

    private static boolean isJavaSource(Path file) {
        return file.getFileName().toString().endsWith(".java");
    }
}
