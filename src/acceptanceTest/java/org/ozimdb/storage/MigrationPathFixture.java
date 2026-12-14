package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine migration-path fixture of ticket 17.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the engine provider is resolved
 * exactly as an application resolves it.</p>
 */
final class MigrationPathFixture {

    static final String MAIN = "org.ozimdb.test.migrationpath.MigrationMain";

    private MigrationPathFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "migrationpath", MAIN, MigrationPathFixtureSources::sources, directory, options);
    }
}
