package org.ozimdb.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.ozimdb.buildsupport.NamedModules;
import org.ozimdb.jpms.ModularFixture;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the Durable Core crash-matrix fixture in a child JVM.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the engine provider is
 * resolved exactly as an application resolves it. One child JVM runs one
 * matrix cell, so a fault that ends the process cannot disturb the next
 * cell.</p>
 */
final class CrashMatrixFixture {

    private static final String MAIN = "org.ozimdb.test.crash.CrashMain";
    private static final Map<Path, Path> COMPILED = new ConcurrentHashMap<>();

    private CrashMatrixFixture() {
    }

    /**
     * Runs one crash-matrix cell.
     *
     * @param workspace the scratch directory of the cell
     * @param mode the integrity mode of the cell
     * @param caseId the matrix case
     * @param phase the phase, {@code run} or {@code reopen}
     * @return the captured fixture output
     * @throws IOException if the child process cannot start
     * @throws InterruptedException if the child process is interrupted
     */
    static ModulePathProcess.Result run(Path workspace, String mode, String caseId, String phase)
            throws IOException, InterruptedException {
        Path classes = COMPILED.computeIfAbsent(workspace.resolve("crash-fixture"), CrashMatrixFixture::compile);
        ModulePathProcess.Result result = ModulePathProcess.runClassPath(
                NamedModules.allArtifacts(),
                List.of(classes),
                MAIN,
                List.of(workspace.toString(), mode, caseId, phase),
                List.of());
        if (result.exitCode() != 0) {
            throw new AssertionError("The crash-matrix fixture " + caseId + " failed:\n" + result.output());
        }
        if (!"true".equals(result.property("scenario.ok"))) {
            throw new AssertionError("The crash-matrix fixture " + caseId + " did not report completion:\n"
                    + result.output());
        }
        return result;
    }

    private static Path compile(Path key) {
        try {
            return ModularFixture.compileClasses(key, "crash", CrashMatrixFixtureSources.sources(), NamedModules.allArtifacts());
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
