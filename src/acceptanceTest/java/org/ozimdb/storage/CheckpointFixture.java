package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/** Runs the real-engine non-genesis checkpoint fixture. */
final class CheckpointFixture {

    static final String MAIN = "org.ozimdb.test.checkpoint.CheckpointMain";

    private CheckpointFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "checkpoint", MAIN, CheckpointFixtureSources::sources, directory, options);
    }
}
