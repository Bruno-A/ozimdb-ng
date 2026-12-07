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
 * Compiles and runs the real-engine creation fixture.
 *
 * <p>The fixture application is a plain class-path consumer launched in a child
 * JVM whose module path holds the real project modules: the engine provider is
 * therefore resolved through the single JPMS service bootstrap exactly as an
 * application resolves it, while the fixture itself may use test-support. The
 * acceptance suite runs on the class path for the same reason.</p>
 */
final class CreationFixture {

    static final String MAIN = "org.ozimdb.test.creation.CreationMain";

    private static final Map<Path, Path> COMPILED = new ConcurrentHashMap<>();

    private CreationFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        Path classes = COMPILED.computeIfAbsent(workspace, CreationFixture::compile);
        List<String> arguments = new ArrayList<>();
        arguments.add(directory.toString());
        arguments.addAll(List.of(options));
        try {
            ModulePathProcess.Result result = ModulePathProcess.runClassPath(
                    NamedModules.allArtifacts(), List.of(classes), MAIN, arguments, List.of());
            if (result.exitCode() != 0) {
                throw new AssertionError(
                        "The creation fixture failed with exit code " + result.exitCode() + ":\n" + result.output());
            }
            if (!"true".equals(result.property("scenario.ok"))) {
                throw new AssertionError("The creation fixture did not report completion:\n" + result.output());
            }
            return result;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("The creation fixture was interrupted", exception);
        }
    }

    private static Path compile(Path workspace) {
        try {
            return ModularFixture.compileClasses(
                    workspace, "creation", CreationFixtureSources.sources(), NamedModules.allArtifacts());
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
