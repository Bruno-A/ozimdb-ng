package org.ozimdb.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.buildsupport.NamedModules;
import org.ozimdb.jpms.ModularFixture;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the subprocess Directory Lease fixture.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the Directory Lease it holds
 * is a real OS lease over the real {@code LOCK} artifact.</p>
 */
final class LeaseFixture {

    static final String MAIN = "org.ozimdb.test.lease.LeaseMain";
    private static final Map<Path, Path> COMPILED = new ConcurrentHashMap<>();

    private LeaseFixture() {
    }

    /**
     * Runs one lease command and waits for the child to finish.
     *
     * @param workspace the scratch directory of the fixture
     * @param directory the database directory
     * @param mode the Integrity Mode under test
     * @param command the lease command
     * @param argument the command argument
     * @return the captured fixture output
     * @throws IOException if the child process cannot start
     * @throws InterruptedException if the child process is interrupted
     */
    static ModulePathProcess.Result run(
            Path workspace, Path directory, IntegrityMode mode, String command, String argument)
            throws IOException, InterruptedException {
        ModulePathProcess.Result result = ModulePathProcess.runClassPath(
                NamedModules.allArtifacts(),
                List.of(classes(workspace)),
                MAIN,
                List.of(directory.toString(), command, argument, "mode=" + mode.name()),
                List.of());
        if (result.exitCode() != 0) {
            throw new AssertionError("The lease fixture " + command + " failed:\n" + result.output());
        }
        if (!"true".equals(result.property("scenario.ok"))) {
            throw new AssertionError("The lease fixture " + command + " did not report completion:\n"
                    + result.output());
        }
        return result;
    }

    /**
     * Starts a lease command that keeps running.
     *
     * @param workspace the scratch directory of the fixture
     * @param directory the database directory
     * @param mode the Integrity Mode under test
     * @param command the lease command
     * @param argument the command argument
     * @return the running child
     * @throws IOException if the child process cannot start
     */
    static ModulePathProcess.Running start(
            Path workspace, Path directory, IntegrityMode mode, String command, String argument)
            throws IOException {
        return ModulePathProcess.runClassPathAsync(
                NamedModules.allArtifacts(),
                List.of(classes(workspace)),
                MAIN,
                List.of(directory.toString(), command, argument, "mode=" + mode.name()),
                List.of());
    }

    private static Path classes(Path workspace) {
        return COMPILED.computeIfAbsent(
                workspace.resolve("lease-fixture"),
                key -> {
                    try {
                        return ModularFixture.compileClasses(
                                key, "lease", LeaseFixtureSources.sources(), NamedModules.allArtifacts());
                    } catch (IOException exception) {
                        throw new UncheckedIOException(exception);
                    }
                });
    }
}
