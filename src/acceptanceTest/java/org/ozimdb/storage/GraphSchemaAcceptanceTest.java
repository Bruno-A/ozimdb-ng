package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the Graph/Schema vertical slice of ticket 12 through the real engine.
 *
 * <p>Every case runs in a child JVM on a real module path: temporal values,
 * flattened inheritance, structural containers with shared and cyclic
 * references, and custom adapters persist, commit, close, reopen, and
 * rehydrate; registration and adapter contract failures surface through the
 * public error taxonomy.</p>
 */
class GraphSchemaAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void temporalValuesRoundTripThroughCommitCloseReopen() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("temporal");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("INSTANT,LOCAL_DATE,DURATION,PERIOD,ZONE_ID,OFFSET_TIME,ZONED_DATE_TIME",
                    result.property("temporal.descriptor.types"));
            assertEquals("2024-01-02T03:04:05Z", result.property("temporal.at"));
            assertEquals("2024-02-29", result.property("temporal.day"));
            assertEquals("PT48H", result.property("temporal.span"));
            assertEquals("P1Y2M3D", result.property("temporal.cadence"));
            assertEquals("Europe/Paris", result.property("temporal.zone"));
            assertEquals("09:30+02:00", result.property("temporal.localOpen"));
            assertEquals("2024-06-01T12:00+02:00[Europe/Paris]", result.property("temporal.zoned"));
        });
    }

    @Test
    void inheritedFieldsFlattenIntoTheConcreteDescriptor() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("superclass");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("superclass.descriptor.superclass.present"));
            assertEquals("true", result.property("superclass.descriptor.superclass.isNamed"));
            assertEquals("2", result.property("superclass.descriptor.fields"));
            assertEquals("name,salary", result.property("superclass.descriptor.fieldnames"));
            assertEquals("Ada|42", result.property("superclass.loaded"));
        });
    }

    @Test
    void containersAndSharedReferencesRoundTripWithCanonicalMapOrder() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("graph");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("Report", result.property("graph.title"));
            assertEquals("b,a", result.property("graph.tags"));
            assertEquals("art=7,math=9", result.property("graph.scores"),
                    "Map hydration follows canonical encoded key order, not encounter order");
            assertEquals("Q1", result.property("graph.subtitle"));
            assertEquals("Paris", result.property("graph.address"));
            assertEquals("2", result.property("graph.previous.size"));
            assertEquals("Paris,Lyon", result.property("graph.previous.cities"));
            assertEquals("true", result.property("graph.sharedIsPrevious0"),
                    "A shared managed instance keeps one OID and one hydrated instance");
        });
    }

    @Test
    void pojoCyclesRoundTripThroughShellHydration() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("cycle");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("A", result.property("cycle.first"));
            assertEquals("B", result.property("cycle.second"));
            assertEquals("true", result.property("cycle.closes"));
        });
    }

    @Test
    void opaqueAndDeclaredAdaptersRoundTripTheirValues() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("adapters");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("s3cr3t", result.property("adapters.token"));
            assertEquals("EUR 12.50", result.property("adapters.price"));
        });
    }

    @Test
    void registrationAndAdapterContractFailuresFailClosed() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("errors");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.superclassMissing"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.referenceMissing"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.twoEnumVocabularies"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.adapterDeclaredReference"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.adapterDeclaredPrimitiveComponent"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.adapterDeclaredOidReference"));
            assertEquals("ADAPTER_ROUNDTRIP_MISMATCH", result.property("errors.adapterWrongOutput"));
        });
    }

    @Test
    void snapshotsPinTheirCatalogGenerationAndExactReregistrationPublishesNothing() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("snapshot");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("1", result.property("snapshot.before.classes"));
            assertEquals("1", result.property("snapshot.old.classes"),
                    "A snapshot keeps the catalog generation it began with");
            assertEquals("Paris", result.property("snapshot.old.address"));
            assertEquals("2", result.property("snapshot.after.classes"));
            assertEquals("EMPTY_TRANSACTION", result.property("snapshot.reregisterEmpty"),
                    "Exact re-registration stages no durable record");
        });
    }

    private Map<IntegrityMode, ModulePathProcess.Result> run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> GraphSchemaFixture.run(space, directory, options),
                "scenario=" + scenario);
        results.forEach((mode, result) -> assertEquals(mode.name(), result.property("mode.name"),
                "The fixture must echo the integrity mode it actually ran"));
        return results;
    }
}
