package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine integrated-hardening fixture.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so hostile and failing workloads
 * are exercised through the public API exactly as an application would run
 * them.</p>
 */
final class HardeningFixture {

    static final String MAIN = "org.ozimdb.test.hardening.HardeningMain";

    private HardeningFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "hardening", MAIN, HardeningFixtureSources::sources, directory, options);
    }
}
