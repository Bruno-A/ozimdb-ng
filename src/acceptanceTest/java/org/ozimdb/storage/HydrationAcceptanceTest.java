package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the Record/POJO hydration slice of ticket 13 through the real engine.
 *
 * <p>Every case runs in a child JVM on a real module path: records hydrate
 * through their exact canonical constructors, POJOs through accessible no-arg
 * construction plus field writes, shared managed references keep OID identity,
 * startup re-registration publishes runtime bindings for read-only hydration,
 * and hydration failures return no partial root while unaffected reads stay
 * usable.</p>
 */
class HydrationAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void recordsHydrateWithSharedIdentityAndDistinctEqualInstances() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("record");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("env", result.property("record.title"));
            assertEquals("1,2", result.property("record.point"));
            assertEquals("true", result.property("record.sharedInTrail"),
                    "A shared managed instance keeps one hydrated instance");
            assertEquals("true", result.property("record.equalDistinct"),
                    "Equal-but-distinct instances keep distinct OIDs and identity");
            assertEquals("2", result.property("record.trailSize"));
        });
    }

    @Test
    void mixedPojoRecordCyclesCloseThroughShells() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("mixed");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("outer", result.property("mixed.name"));
            assertEquals("h1", result.property("mixed.label"));
            assertEquals("true", result.property("mixed.closes"),
                    "A POJO-broken record cycle closes on the same record instance");
        });
    }

    @Test
    void recordOnlyCyclesFailAtPersistAndUnaffectedReadsStayUsable() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("cycle");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("UNSUPPORTED_GRAPH_CYCLE", result.property("cycle.code"),
                    "A record-only cycle fails atomically at persist, before any OID is committed");
            assertEquals("TRANSACTION_POISONED", result.property("cycle.poisoned"),
                    "A graph-capture failure makes the write transaction rollback-only");
            assertEquals("3,4", result.property("cycle.unaffected"));
        });
    }

    @Test
    void constructorRejectionFailsClosedAndUnaffectedReadsStayUsable() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("ctor");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("CONSTRUCTOR_REJECTED", result.property("ctor.code"));
            assertEquals("5,6", result.property("ctor.unaffected"));
            assertEquals("7", result.property("ctor.afterDisarm"));
        });
    }

    @Test
    void invalidRecordAndPojoDeclarationsFailAtRegistration() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("errors");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.partialRecord"));
            assertEquals("none", result.property("errors.accessorOnlyRecord"),
                    "Accessor-only record selections match their components since ticket 15");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.pojoNoCtor"));
        });
    }

    @Test
    void startupReregistrationPublishesBindingsForReadOnlyHydration() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("startup");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("startup.sameInstance"),
                    "A read transaction returns one instance per OID");
            assertEquals("startup", result.property("startup.title"));
            assertEquals("9,8", result.property("startup.point"));
            assertEquals("true", result.property("startup.sharedInTrail"));
        });
    }

    @Test
    void driftedStartupRegistrationFailsOpenAtomically() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("startupdrift");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("SCHEMA_VERSION_CONFLICT", result.property("startupdrift.code"));
            assertEquals("true", result.property("startupdrift.reopened"),
                    "A failed startup registration releases the lease for a plain reopen");
        });
    }

    @Test
    void startupRegistrationWithoutRetainedDescriptorOrDuplicatedFailsOpen() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("startupfail");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("startupfail.freshCode"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("startupfail.duplicateCode"));
            assertEquals("true", result.property("startupfail.reopened"));
        });
    }

    private Map<IntegrityMode, ModulePathProcess.Result> run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> HydrationFixture.run(space, directory, options),
                "scenario=" + scenario);
        results.forEach((mode, result) -> assertEquals(mode.name(), result.property("mode.name"),
                "The fixture must echo the integrity mode it actually ran"));
        return results;
    }
}
