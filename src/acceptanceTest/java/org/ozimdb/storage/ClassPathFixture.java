package org.ozimdb.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.ozimdb.buildsupport.NamedModules;
import org.ozimdb.jpms.ModularFixture;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Compiles one class-path fixture once and runs it in a child JVM on the real
 * module path.
 *
 * <p>The fixture is a plain class-path consumer of the public API, so the engine
 * and its JPMS service wiring are resolved exactly as an application resolves
 * them. Each named fixture compiles into its own directory under the workspace.</p>
 */
final class ClassPathFixture {

    private static final Map<Path, Path> COMPILED = new ConcurrentHashMap<>();

    private ClassPathFixture() {
    }

    static ModulePathProcess.Result run(
            Path workspace,
            String name,
            String mainClass,
            Supplier<Map<String, String>> sources,
            Path directory,
            String... options) {
        return run(workspace, name, mainClass, sources, directory, List.of(), options);
    }

    static ModulePathProcess.Result run(
            Path workspace,
            String name,
            String mainClass,
            Supplier<Map<String, String>> sources,
            Path directory,
            List<String> jvmArguments,
            String... options) {
        Path classes = COMPILED.computeIfAbsent(
                workspace.resolve(name), key -> compile(key, name, sources.get()));
        List<String> arguments = new ArrayList<>();
        arguments.add(directory.toString());
        arguments.addAll(List.of(options));
        try {
            ModulePathProcess.Result result = ModulePathProcess.runClassPath(
                    NamedModules.allArtifacts(), List.of(classes), mainClass, arguments, jvmArguments);
            if (result.exitCode() != 0) {
                throw new AssertionError("The " + name + " fixture failed with exit code "
                        + result.exitCode() + ":\n" + result.output());
            }
            if (!"true".equals(result.property("scenario.ok"))) {
                throw new AssertionError("The " + name + " fixture did not report completion:\n"
                        + result.output());
            }
            return result;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("The " + name + " fixture was interrupted", exception);
        }
    }

    private static Path compile(Path key, String name, Map<String, String> sources) {
        try {
            return ModularFixture.compileClasses(key, name, sources, NamedModules.allArtifacts());
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
