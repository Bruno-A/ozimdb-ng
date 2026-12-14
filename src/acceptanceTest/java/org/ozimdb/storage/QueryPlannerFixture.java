package org.ozimdb.storage;

import java.nio.file.Path;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the real-engine deterministic-planner fixture of ticket 21.
 *
 * <p>The fixture is a plain class-path consumer launched in a child JVM whose
 * module path holds the real project modules, so the engine provider is resolved
 * exactly as an application resolves it.</p>
 */
final class QueryPlannerFixture {

    static final String MAIN = "org.ozimdb.test.plan.PlanMain";

    private QueryPlannerFixture() {
    }

    static ModulePathProcess.Result run(Path workspace, Path directory, String... options) {
        return ClassPathFixture.run(
                workspace, "query-planner", MAIN, QueryPlannerFixtureSources::sources, directory, options);
    }
}
