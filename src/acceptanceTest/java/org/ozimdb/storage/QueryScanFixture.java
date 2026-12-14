package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine scan-query fixture of ticket 18.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the engine provider is resolved
 * exactly as an application resolves it.</p>
 */
final class QueryScanFixture {

    static final String MAIN = "org.ozimdb.test.query.QueryMain";

    private QueryScanFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "query-scan", MAIN, QueryScanFixtureSources::sources, directory, options);
    }
}
