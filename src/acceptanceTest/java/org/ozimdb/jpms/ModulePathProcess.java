package org.ozimdb.jpms;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Runs a fixture module on a real module path in a child JVM.
 *
 * <p>The acceptance suite itself runs on the class path, so the module-path
 * behaviour of the bootstrap is proven in a separate process with the pinned
 * Java 17 toolchain.</p>
 */
public final class ModulePathProcess {

    private static final long TIMEOUT_SECONDS = 120;

    private ModulePathProcess() {
    }

    /**
     * The captured result of a fixture run.
     *
     * @param exitCode the process exit code
     * @param output the combined standard output and standard error
     */
    public record Result(int exitCode, String output) {

        /**
         * Returns the value of a reported fixture property.
         *
         * @param name the property name
         * @return the reported value, or {@code null} when the property is absent
         */
        public String property(String name) {
            String prefix = name + "=";
            for (String line : output.split("\\R")) {
                if (line.startsWith(prefix)) {
                    return line.substring(prefix.length()).trim();
                }
            }
            return null;
        }

        /**
         * Tells whether the output contains the given text.
         *
         * @param text the text to look for
         * @return {@code true} when the text is present
         */
        public boolean contains(String text) {
            return output.contains(text);
        }
    }

    /**
     * Runs a class-path main class with the project modules on the module path.
     *
     * @param modulePath the modules placed on the module path
     * @param classPath the class path entries
     * @param mainClass the main class
     * @param programArguments the program arguments
     * @param jvmArguments the JVM arguments
     * @return the captured result
     * @throws IOException if the process cannot be started
     * @throws InterruptedException if the process is interrupted
     */
    public static Result runClassPath(
            List<Path> modulePath,
            List<Path> classPath,
            String mainClass,
            List<String> programArguments,
            List<String> jvmArguments)
            throws IOException, InterruptedException {
        List<String> command = new ArrayList<>();
        command.add(javaExecutable().toString());
        command.addAll(jvmArguments);
        command.add("--module-path");
        command.add(ModulePaths.join(modulePath));
        command.add("--add-modules");
        command.add("ALL-MODULE-PATH");
        command.add("--class-path");
        command.add(ModulePaths.join(classPath));
        command.add(mainClass);
        command.addAll(programArguments);

        Process process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .start();
        String output;
        try (var input = process.getInputStream()) {
            output = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IllegalStateException("The fixture " + mainClass + " did not finish in time");
        }
        return new Result(process.exitValue(), output);
    }

    /**
     * Runs one fixture module.
     *
     * @param modulePath the modules placed on the module path
     * @param classPath the optional class path entries
     * @param module the module to run
     * @param mainClass the main class inside that module
     * @param programArguments the program arguments
     * @param jvmArguments the JVM arguments
     * @return the captured result
     * @throws IOException if the process cannot be started
     * @throws InterruptedException if the process is interrupted
     */
    public static Result run(
            List<Path> modulePath,
            List<Path> classPath,
            String module,
            String mainClass,
            List<String> programArguments,
            List<String> jvmArguments)
            throws IOException, InterruptedException {
        List<String> command = new ArrayList<>();
        command.add(javaExecutable().toString());
        command.addAll(jvmArguments);
        command.add("--module-path");
        command.add(ModulePaths.join(modulePath));
        if (!classPath.isEmpty()) {
            command.add("--class-path");
            command.add(ModulePaths.join(classPath));
        }
        command.add("--module");
        command.add(module + "/" + mainClass);
        command.addAll(programArguments);

        Process process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .start();
        String output;
        try (var input = process.getInputStream()) {
            output = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
        if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly();
            throw new IllegalStateException("The modular fixture " + module + " did not finish in time");
        }
        return new Result(process.exitValue(), output);
    }

    private static Path javaExecutable() {
        String configured = System.getProperty("ozimdb.javaExecutable");
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured);
        }
        return Path.of(System.getProperty("java.home"), "bin", "java");
    }
}
