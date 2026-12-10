package org.ozimdb.jpms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.ozimdb.buildsupport.NamedModules;
import org.junit.jupiter.api.io.TempDir;

/**
 * Proves that the engine reaches the API-owned values through the internal bridge.
 *
 * <p>The public values keep their accepted surface: their constructors and
 * configuration accessors stay non-public and no consumer sees them. The engine
 * nevertheless creates and reads them, because the bridge lives in the same
 * module as the values and needs no {@code opens} directive and no unsafe
 * memory access.</p>
 */
class ApiBridgeAcceptanceTest {

    private static final String APPLICATION_MODULE = "ozimdb.test.application";
    private static final String APPLICATION_CLASS = "org.ozimdb.test.application.Application";

    @TempDir
    Path workspace;

    @Test
    void theEngineReadsTheBuilderConfigurationThroughTheBridge() throws IOException, InterruptedException {
        ModulePathProcess.Result result = runBridge();

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("unsupported", result.property("outcome"), result.output());
        assertEquals(workspace.resolve("database").toString(), result.property("bridge.directory"), result.output());
        assertEquals("strictLocal", result.property("bridge.profile"), result.output());
        assertEquals("PT10S", result.property("bridge.leaseTimeout"), result.output());
        assertEquals("PT30S", result.property("bridge.writerTimeout"), result.output());
        assertEquals("0", result.property("bridge.adapters"), result.output());
        assertEquals("0", result.property("bridge.tokenizers"), result.output());
        assertEquals("0", result.property("bridge.openings"), result.output());
        assertEquals("NONE", result.property("bridge.integrityMode"), result.output());
    }

    @Test
    void theEngineCreatesTheApiOwnedValuesThroughTheBridge() throws IOException, InterruptedException {
        ModulePathProcess.Result result = runBridge();

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("1", result.property("bridge.schemaClasses"), result.output());
        assertEquals("1", result.property("bridge.schemaVersion"), result.output());
        assertEquals("1", result.property("bridge.indexCount"), result.output());
        assertEquals("VALID", result.property("bridge.reportStatus"), result.output());
        assertEquals("1", result.property("bridge.reportSchemaVersion"), result.output());
        assertEquals("1", result.property("bridge.historicalObjects"), result.output());
        assertEquals("1", result.property("bridge.materializedObjects"), result.output());
        assertEquals("1", result.property("bridge.restoreSchemas"), result.output());
        assertEquals("2", result.property("bridge.restoreIndexes"), result.output());
        assertEquals("43", result.property("bridge.restoreOidHighWater"), result.output());
    }

    private ModulePathProcess.Result runBridge() throws IOException, InterruptedException {
        Path bridgeEngine = ModularFixture.compile(workspace, "ozimdb.internal.engine",
                Map.of(
                        "module-info.java", FixtureSources.bridgeEngineModuleInfo(),
                        "org/ozimdb/test/engine/BridgeProvider.java", FixtureSources.bridgeEngineProvider()),
                List.of(NamedModules.artifact("ozimdb-api")));

        Path application = ModularFixture.compile(workspace, APPLICATION_MODULE,
                Map.of(
                        "module-info.java", FixtureSources.applicationModuleInfo(true),
                        "org/ozimdb/test/application/Application.java", FixtureSources.applicationClass()),
                NamedModules.allArtifacts());

        List<Path> modulePath = new ArrayList<>(NamedModules.artifactsExcept("ozimdb-internal-engine"));
        modulePath.add(bridgeEngine);
        modulePath.add(application);

        return ModulePathProcess.run(
                modulePath,
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(workspace.resolve("database").toString()),
                List.of());
    }
}
