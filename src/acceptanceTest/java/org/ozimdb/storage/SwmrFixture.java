package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine SWMR fixture.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so sessions, transactions, and
 * their concurrency behaviour are exercised through the public API exactly as an
 * application would use them.</p>
 */
final class SwmrFixture {

    static final String MAIN = "org.ozimdb.test.swmr.SwmrMain";

    private SwmrFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "swmr", MAIN, SwmrFixtureSources::sources, directory, options);
    }
}
