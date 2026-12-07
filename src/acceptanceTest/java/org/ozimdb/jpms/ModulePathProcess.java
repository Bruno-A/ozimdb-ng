package org.ozimdb.jpms;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Runs a fixture in a child JVM and captures what it prints.
 *
 * <p>The acceptance suite itself runs on the class path, so module-path
 * behaviour is proven in a separate process with the pinned Java 17 toolchain,
 * and a class-path application fixture runs against a real module path.</p>
 *
 * <p>Output is drained on a separate daemon thread so the configured timeout
 * applies: a child that never exits is killed and reported, never silently
 * hangs the gate. The timeout is
 * {@code ozimdb.fixtureTimeoutSeconds} (default 120).</p>
 */
public final class ModulePathProcess {

    private static final long DEFAULT_TIMEOUT_SECONDS = 120;
    private static final long KILL_GRACE_SECONDS = 5;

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
     * Runs a class-path main class with optional project modules on the module
     * path.
     *
     * @param modulePath the modules placed on the module path, possibly empty
     * @param classPath the class path entries
     * @param mainClass the main class
     * @param programArguments the program arguments
     * @param jvmArguments the JVM arguments
     * @return the captured result
     * @throws IOException if the process cannot be started
     * @throws InterruptedException if the process is interrupted
     * @throws IllegalStateException when the child does not finish within the configured timeout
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
        if (!modulePath.isEmpty()) {
            command.add("--module-path");
            command.add(ModulePaths.join(modulePath));
            command.add("--add-modules");
            command.add("ALL-MODULE-PATH");
        }
        command.add("--class-path");
        command.add(ModulePaths.join(classPath));
        command.add(mainClass);
        command.addAll(programArguments);
        return execute(command, "fixture " + mainClass);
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
     * @throws IllegalStateException when the child does not finish within the configured timeout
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
        return execute(command, "modular fixture " + module);
    }

    private static Result execute(List<String> command, String description)
            throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .start();
        ExecutorService drain = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "fixture-output-" + description);
            thread.setDaemon(true);
            return thread;
        });
        Future<String> output = drain.submit(() -> {
            try (var input = process.getInputStream()) {
                return new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
        });
        long timeoutSeconds = timeoutSeconds();
        try {
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                process.waitFor(KILL_GRACE_SECONDS, TimeUnit.SECONDS);
                throw new IllegalStateException("The " + description + " did not finish in "
                        + timeoutSeconds + " seconds" + partialOutput(output));
            }
            return new Result(process.exitValue(), output.get(KILL_GRACE_SECONDS, TimeUnit.SECONDS));
        } catch (TimeoutException exception) {
            throw new IllegalStateException("The " + description + " produced no captured output", exception);
        } catch (ExecutionException exception) {
            throw new IllegalStateException("The " + description + " output could not be read", exception.getCause());
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
            drain.shutdownNow();
        }
    }

    private static String partialOutput(Future<String> output) {
        try {
            String captured = output.get(KILL_GRACE_SECONDS, TimeUnit.SECONDS);
            return captured.isEmpty() ? "" : ":\n" + captured;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return "";
        } catch (ExecutionException | TimeoutException exception) {
            return "";
        }
    }

    private static long timeoutSeconds() {
        long configured = Long.getLong("ozimdb.fixtureTimeoutSeconds", DEFAULT_TIMEOUT_SECONDS);
        return configured > 0 ? configured : DEFAULT_TIMEOUT_SECONDS;
    }

    private static Path javaExecutable() {
        String configured = System.getProperty("ozimdb.javaExecutable");
        if (configured != null && !configured.isBlank()) {
            return Path.of(configured);
        }
        return Path.of(System.getProperty("java.home"), "bin", "java");
    }
}
