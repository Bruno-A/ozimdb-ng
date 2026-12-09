package org.ozimdb.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.ozimdb.buildsupport.NamedModules;
import org.ozimdb.jpms.ModularFixture;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Compiles and runs the real-engine SWMR fixture.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so sessions, transactions, and
 * their concurrency behaviour are exercised through the public API exactly as an
 * application would use them.</p>
 */
final class SwmrFixture {

    static final String MAIN = "org.ozimdb.test.swmr.SwmrMain";

    private static final Map<Path, Path> COMPILED = new ConcurrentHashMap<>();

    private SwmrFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        Path classes = COMPILED.computeIfAbsent(workspace, SwmrFixture::compile);
        List<String> arguments = new ArrayList<>();
        arguments.add(directory.toString());
        arguments.addAll(List.of(options));
        try {
            ModulePathProcess.Result result = ModulePathProcess.runClassPath(
                    NamedModules.allArtifacts(), List.of(classes), MAIN, arguments, List.of());
            if (result.exitCode() != 0) {
                throw new AssertionError(
                        "The SWMR fixture failed with exit code " + result.exitCode() + ":\n" + result.output());
            }
            if (!"true".equals(result.property("scenario.ok"))) {
                throw new AssertionError("The SWMR fixture did not report completion:\n" + result.output());
            }
            return result;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("The SWMR fixture was interrupted", exception);
        }
    }

    private static Path compile(Path workspace) {
        try {
            return ModularFixture.compileClasses(
                    workspace, "swmr", SwmrFixtureSources.sources(), NamedModules.allArtifacts());
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
