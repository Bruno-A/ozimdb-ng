package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/** Runs the real-engine recovery and lifecycle fixture. */
final class RecoveryFixture {

    static final String MAIN = "org.ozimdb.test.recovery.RecoveryMain";

    private RecoveryFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "recovery", MAIN, RecoveryFixtureSources::sources, directory, options);
    }
}
