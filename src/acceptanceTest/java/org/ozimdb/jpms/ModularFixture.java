package org.ozimdb.jpms;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * Compiles named modules for the JPMS acceptance tests.
 *
 * <p>The acceptance suite runs on the class path, so a real module path has to
 * be built at test time. The fixtures are compiled with the JDK compiler that
 * runs the suite and with {@code --release 17}, so they carry the same class
 * file version as the shipped modules.</p>
 */
public final class ModularFixture {

    private ModularFixture() {
    }

    /**
     * Compiles one fixture on the class path.
     *
     * <p>The application under test is a plain class-path consumer; the engine
     * and its JPMS service wiring stay on the real module path of the child JVM.
     * This mirrors how the acceptance suite itself runs.</p>
     *
     * @param root the directory that receives the sources and the output
     * @param name the directory name of the fixture
     * @param sources the sources, keyed by their path
     * @param classPath the entries the fixture may compile against
     * @return the directory that holds the compiled classes
     * @throws IOException if the sources cannot be written
     */
    public static Path compileClasses(Path root, String name, Map<String, String> sources, List<Path> classPath)
            throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException(
                    "A JDK compiler is required to compile the acceptance fixtures");
        }
        Path sourceRoot = root.resolve("classes-sources").resolve(name);
        Path outputRoot = root.resolve("classes").resolve(name);
        Files.createDirectories(sourceRoot);
        Files.createDirectories(outputRoot);
        List<Path> sourceFiles = new ArrayList<>();
        for (Map.Entry<String, String> source : sources.entrySet()) {
            Path file = sourceRoot.resolve(source.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, source.getValue(), StandardCharsets.UTF_8);
            sourceFiles.add(file);
        }
        List<String> options = new ArrayList<>(List.of("--release", "17", "-d", outputRoot.toString()));
        if (!classPath.isEmpty()) {
            options.add("-classpath");
            options.add(ModulePaths.join(classPath));
        }
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fileManager =
                compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            Iterable<? extends JavaFileObject> units = fileManager.getJavaFileObjectsFromPaths(sourceFiles);
            boolean compiled = compiler.getTask(null, fileManager, diagnostics, options, null, units).call();
            if (!compiled) {
                throw new IllegalStateException("Cannot compile the fixture " + name + ": "
                        + diagnostics.getDiagnostics());
            }
        }
        return outputRoot;
    }

    /**
     * Compiles one named module from the given sources.
     *
     * @param root the directory that receives the sources and the output
     * @param moduleName the name of the compiled module
     * @param sources the module sources, keyed by their path inside the module
     * @param modulePath the modules the fixture may read
     * @return the directory that holds the compiled module
     * @throws IOException if the sources cannot be written
     */
    public static Path compile(Path root, String moduleName, Map<String, String> sources, List<Path> modulePath)
            throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new IllegalStateException(
                    "A JDK compiler is required to compile the modular acceptance fixtures");
        }

        Path sourceRoot = root.resolve("sources").resolve(moduleName);
        Path outputRoot = root.resolve("modules").resolve(moduleName);
        Files.createDirectories(sourceRoot);
        Files.createDirectories(outputRoot);

        List<Path> sourceFiles = new ArrayList<>();
        for (Map.Entry<String, String> source : sources.entrySet()) {
            Path file = sourceRoot.resolve(source.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, source.getValue(), StandardCharsets.UTF_8);
            sourceFiles.add(file);
        }

        List<String> options = new ArrayList<>(List.of("--release", "17", "-d", outputRoot.toString()));
        if (!modulePath.isEmpty()) {
            options.add("--module-path");
            options.add(ModulePaths.join(modulePath));
        }

        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fileManager =
                compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            Iterable<? extends JavaFileObject> units = fileManager.getJavaFileObjectsFromPaths(sourceFiles);
            boolean compiled = compiler.getTask(null, fileManager, diagnostics, options, null, units).call();
            if (!compiled) {
                throw new IllegalStateException("Cannot compile the modular fixture " + moduleName + ": "
                        + diagnostics.getDiagnostics());
            }
        }
        return outputRoot;
    }

}
