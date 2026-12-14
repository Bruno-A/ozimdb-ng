package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine comparator and single-field-index fixture of ticket 20.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the engine provider is resolved
 * exactly as an application resolves it.</p>
 */
final class ComparatorIndexFixture {

    static final String MAIN = "org.ozimdb.test.cmp.CmpMain";

    private ComparatorIndexFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "comparator-index", MAIN, ComparatorIndexFixtureSources::sources, directory, options);
    }
}
