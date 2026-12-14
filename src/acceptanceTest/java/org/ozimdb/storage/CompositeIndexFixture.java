package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine composite-index fixture of ticket 21.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the engine provider is resolved
 * exactly as an application resolves it.</p>
 */
final class CompositeIndexFixture {

    static final String MAIN = "org.ozimdb.test.comp.CompMain";

    private CompositeIndexFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "composite-index", MAIN, CompositeIndexFixtureSources::sources, directory, options);
    }
}
