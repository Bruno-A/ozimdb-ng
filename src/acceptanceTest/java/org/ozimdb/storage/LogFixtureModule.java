package org.ozimdb.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.buildsupport.NamedModules;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the mutation-log acceptance fixture on a real module path.
 *
 * <p>The fixture is compiled as the named module {@code
 * ozimdb.internal.engine}, so it reads the production storage and crypto
 * packages through the same qualified exports the real engine uses. The real
 * engine jar is left off the module path so exactly one module owns that name.</p>
 */
final class LogFixtureModule {

    private static final String MODULE = "ozimdb.internal.engine";
    private static final String MAIN = "org.ozimdb.fixture.LogFixture";

    private LogFixtureModule() {
    }

    /**
     * Runs one fixture scenario and requires it to succeed.
     *
     * @param scenario the scenario name
     * @param directory the scratch directory
     * @return the captured fixture output
     * @throws IOException if the child process cannot start
     * @throws InterruptedException if the child process is interrupted
     */
    static ModulePathProcess.Result run(String scenario, Path directory) throws IOException, InterruptedException {
        return run(scenario, directory, IntegrityMode.NONE);
    }

    /**
     * Runs one fixture scenario in one integrity mode and requires it to succeed.
     *
     * @param scenario the scenario name
     * @param directory the scratch directory
     * @param mode the integrity mode under test
     * @return the captured fixture output
     * @throws IOException if the child process cannot start
     * @throws InterruptedException if the child process is interrupted
     */
    static ModulePathProcess.Result run(String scenario, Path directory, IntegrityMode mode)
            throws IOException, InterruptedException {
        ModulePathProcess.Result result = ModulePathProcess.run(
                modulePath(),
                List.of(),
                MODULE,
                MAIN,
                List.of(scenario, directory.toString(), mode.name()),
                List.of());
        if (result.exitCode() != 0) {
            throw new AssertionError("The mutation-log fixture scenario " + scenario + " failed:\n"
                    + result.output());
        }
        if (!"true".equals(result.property("scenario.ok"))) {
            throw new AssertionError("The fixture scenario " + scenario + " did not report completion:\n"
                    + result.output());
        }
        return result;
    }

    private static List<Path> modulePath() {
        List<Path> path = new ArrayList<>(NamedModules.artifactsExcept(
                "ozimdb-internal-engine", "ozimdb", "ozimdb-cli", "ozimdb-examples"));
        path.add(fixtureDirectory());
        return path;
    }

    private static Path fixtureDirectory() {
        String configured = System.getProperty("ozimdb.logFixtureClasses");
        if (configured == null || configured.isBlank()) {
            throw new AssertionError("Missing the compiled mutation-log fixture directory");
        }
        return Path.of(configured);
    }
}
