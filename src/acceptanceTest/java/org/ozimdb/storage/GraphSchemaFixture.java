package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine Graph/Schema fixture of ticket 12.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the engine provider is resolved
 * exactly as an application resolves it.</p>
 */
final class GraphSchemaFixture {

    static final String MAIN = "org.ozimdb.test.graphschema.GraphMain";

    private GraphSchemaFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "graphschema", MAIN, GraphSchemaFixtureSources::sources, directory, options);
    }
}
