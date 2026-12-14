package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine schema-evolution fixture of ticket 16.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the engine provider is resolved
 * exactly as an application resolves it.</p>
 */
final class SchemaEvolutionFixture {

    static final String MAIN = "org.ozimdb.test.schemaevolution.EvolutionMain";

    private SchemaEvolutionFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "schemaevolution", MAIN, SchemaEvolutionFixtureSources::sources, directory, options);
    }
}
