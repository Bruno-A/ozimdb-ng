package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine sort, pagination, and page-hydration fixture of ticket 19.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the engine provider is resolved
 * exactly as an application resolves it.</p>
 */
final class SortPaginationFixture {

    static final String MAIN = "org.ozimdb.test.sortpage.SortPageMain";

    private SortPaginationFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "sort-pagination", MAIN, SortPaginationFixtureSources::sources, directory, options);
    }
}
