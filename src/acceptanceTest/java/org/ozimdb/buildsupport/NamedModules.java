package org.ozimdb.buildsupport;

import java.lang.module.ModuleDescriptor;
import java.lang.module.ModuleFinder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The named modules of the repository and their built artifacts.
 *
 * <p>The module graph is fixed by the accepted JPMS contract, so the mapping
 * and the artifact lookup live in one place for every acceptance test.</p>
 */
public final class NamedModules {

    private static final Map<String, String> PROJECT_MODULES = new LinkedHashMap<>();

    static {
        PROJECT_MODULES.put("ozimdb-api", "ozimdb.api");
        PROJECT_MODULES.put("ozimdb-internal-schema", "ozimdb.internal.schema");
        PROJECT_MODULES.put("ozimdb-internal-storage", "ozimdb.internal.storage");
        PROJECT_MODULES.put("ozimdb-internal-query", "ozimdb.internal.query");
        PROJECT_MODULES.put("ozimdb-internal-history", "ozimdb.internal.history");
        PROJECT_MODULES.put("ozimdb-internal-crypto", "ozimdb.internal.crypto");
        PROJECT_MODULES.put("ozimdb-internal-engine", "ozimdb.internal.engine");
        PROJECT_MODULES.put("ozimdb", "ozimdb");
        PROJECT_MODULES.put("ozimdb-cli", "ozimdb.cli");
        PROJECT_MODULES.put("ozimdb-test-support", "ozimdb.test.support");
        PROJECT_MODULES.put("ozimdb-examples", "ozimdb.examples");
    }

    private NamedModules() {
    }

    public static Map<String, String> projectModules() {
        return Map.copyOf(PROJECT_MODULES);
    }

    public static Path artifact(String projectName) {
        String artifact = System.getProperty("ozimdb.module." + projectName);
        if (artifact == null) {
            throw new AssertionError("Missing artifact path for " + projectName);
        }
        return Path.of(artifact);
    }

    public static ModuleDescriptor descriptor(String moduleName) {
        for (Map.Entry<String, String> entry : PROJECT_MODULES.entrySet()) {
            if (entry.getValue().equals(moduleName)) {
                return ModuleFinder.of(artifact(entry.getKey()))
                        .find(moduleName)
                        .orElseThrow(() -> new AssertionError("Missing named module " + moduleName))
                        .descriptor();
            }
        }
        throw new AssertionError("Unknown module " + moduleName);
    }

    public static List<Path> allArtifacts() {
        List<Path> artifacts = new ArrayList<>();
        PROJECT_MODULES.keySet().stream().sorted().map(NamedModules::artifact).forEach(artifacts::add);
        return artifacts;
    }

    public static List<Path> artifactsExcept(String... excludedProjects) {
        List<String> excluded = List.of(excludedProjects);
        List<Path> artifacts = new ArrayList<>();
        PROJECT_MODULES.entrySet().stream()
                .filter(entry -> !excluded.contains(entry.getKey()))
                .sorted(Map.Entry.comparingByKey())
                .map(entry -> artifact(entry.getKey()))
                .forEach(artifacts::add);
        return artifacts;
    }
}
