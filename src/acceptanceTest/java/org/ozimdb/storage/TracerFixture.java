package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine scalar graph tracer fixture.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the engine provider is resolved
 * exactly as an application resolves it.</p>
 */
final class TracerFixture {

    static final String MAIN = "org.ozimdb.test.tracer.TracerMain";

    private TracerFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "tracer", MAIN, TracerFixtureSources::sources, directory, options);
    }
}
