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

    /**
     * The captured result of a fixture run with the two output streams kept apart.
     *
     * @param exitCode the process exit code
     * @param stdout everything the child wrote to standard output
     * @param stderr everything the child wrote to standard error
     */
    public record SeparatedResult(int exitCode, String stdout, String stderr) {
    }

    /**
     * Runs one fixture module capturing standard output and standard error separately.
     *
     * @param modulePath the modules placed on the module path
     * @param module the module to run
     * @param mainClass the main class inside that module
     * @param programArguments the program arguments
     * @param jvmArguments the JVM arguments
     * @return the captured result with both streams kept apart
     * @throws IOException if the process cannot be started
     * @throws InterruptedException if the process is interrupted
     * @throws IllegalStateException when the child does not finish within the configured timeout
     */
    public static SeparatedResult runSeparated(
            List<Path> modulePath,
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
        command.add("--module");
        command.add(module + "/" + mainClass);
        command.addAll(programArguments);
        return executeSeparated(command, "modular fixture " + module);
    }

    /**
     * Runs a class-path main class capturing standard output and standard error separately.
     *
     * @param modulePath the modules placed on the module path, possibly empty
     * @param classPath the class path entries
     * @param mainClass the main class
     * @param programArguments the program arguments
     * @param jvmArguments the JVM arguments
     * @return the captured result with both streams kept apart
     * @throws IOException if the process cannot be started
     * @throws InterruptedException if the process is interrupted
     * @throws IllegalStateException when the child does not finish within the configured timeout
     */
    public static SeparatedResult runSeparatedClassPath(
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
        return executeSeparated(command, "fixture " + mainClass);
    }

    private static SeparatedResult executeSeparated(List<String> command, String description)
            throws IOException, InterruptedException {
        Process process = new ProcessBuilder(command).start();
        ExecutorService drain = Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable, "fixture-output-" + description);
            thread.setDaemon(true);
            return thread;
        });
        Future<String> stdout = drain.submit(() -> {
            try (var input = process.getInputStream()) {
                return new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
        });
        Future<String> stderr = drain.submit(() -> {
            try (var input = process.getErrorStream()) {
                return new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
        });
        long timeoutSeconds = timeoutSeconds();
        try {
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                process.waitFor(KILL_GRACE_SECONDS, TimeUnit.SECONDS);
                throw new IllegalStateException("The " + description + " did not finish in "
                        + timeoutSeconds + " seconds");
            }
            return new SeparatedResult(
                    process.exitValue(),
                    stdout.get(KILL_GRACE_SECONDS, TimeUnit.SECONDS),
                    stderr.get(KILL_GRACE_SECONDS, TimeUnit.SECONDS));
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

    /**
     * Starts a class-path main class and keeps it running.
     *
     * <p>The subprocess lease layer needs a child that holds a lease while the
     * parent observes it, so the child is started in the background and its
     * output is read line by line.</p>
     *
     * @param modulePath the modules placed on the module path, possibly empty
     * @param classPath the class path entries
     * @param mainClass the main class
     * @param programArguments the program arguments
     * @param jvmArguments the JVM arguments
     * @return the running child
     * @throws IOException if the process cannot be started
     */
    public static Running runClassPathAsync(
            List<Path> modulePath,
            List<Path> classPath,
            String mainClass,
            List<String> programArguments,
            List<String> jvmArguments)
            throws IOException {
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
        Process process = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .start();
        return new Running(process);
    }

    /**
     * A fixture child that is still running.
     *
     * <p>Its output is captured line by line, so a test can wait for a reported
     * property and then end the process without running any cleanup path.</p>
     */
    public static final class Running implements AutoCloseable {

        private final Process process;
        private final List<String> lines = new ArrayList<>();
        private final Object monitor = new Object();
        private boolean ended;

        private Running(Process process) {
            this.process = process;
            Thread drain = new Thread(this::drain, "fixture-output-running");
            drain.setDaemon(true);
            drain.start();
        }

        private void drain() {
            try (var input = process.getInputStream();
                    var reader = new java.io.BufferedReader(
                            new java.io.InputStreamReader(input, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    synchronized (monitor) {
                        lines.add(line);
                        monitor.notifyAll();
                    }
                }
            } catch (IOException ignored) {
                // The child ended; the captured lines stay available.
            } finally {
                synchronized (monitor) {
                    ended = true;
                    monitor.notifyAll();
                }
            }
        }

        /**
         * Waits until the child prints a line that starts with the given prefix.
         *
         * @param prefix the expected line prefix
         * @param timeoutMillis how long to wait
         * @return {@code true} when the line appeared in time, {@code false} when the timeout
         *         elapses or the child ends without printing it
         * @throws InterruptedException if the waiting thread is interrupted
         */
        public boolean awaitLine(String prefix, long timeoutMillis) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
            synchronized (monitor) {
                while (true) {
                    for (String line : lines) {
                        if (line.startsWith(prefix)) {
                            return true;
                        }
                    }
                    if (ended) {
                        return false;
                    }
                    long remaining = deadline - System.nanoTime();
                    if (remaining <= 0) {
                        return false;
                    }
                    TimeUnit.NANOSECONDS.timedWait(monitor, remaining);
                }
            }
        }

        /**
         * Returns every captured line.
         *
         * @return the captured output
         */
        public String output() {
            synchronized (monitor) {
                return String.join("\n", lines);
            }
        }

        /**
         * Ends the child without running any cleanup path.
         *
         * @return the exit code of the killed child
         * @throws InterruptedException if the waiting thread is interrupted
         */
        public int kill() throws InterruptedException {
            process.destroyForcibly();
            process.waitFor(KILL_GRACE_SECONDS, TimeUnit.SECONDS);
            return process.exitValue();
        }

        @Override
        public void close() {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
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
