package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine omission and fidelity fixture of ticket 15.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the engine provider is resolved
 * exactly as an application resolves it.</p>
 */
final class OmissionFidelityFixture {

    static final String MAIN = "org.ozimdb.test.omission.OmissionMain";

    private OmissionFidelityFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "omissionfidelity", MAIN, OmissionFidelityFixtureSources::sources, directory, options);
    }
}
