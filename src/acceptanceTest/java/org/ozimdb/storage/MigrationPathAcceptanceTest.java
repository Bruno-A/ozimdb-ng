package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves migration-path execution of ticket 17 through the real engine.
 *
 * <p>Every case runs in a child JVM on a real module path: objects persisted
 * under an earlier schema version are lazily migrated through retained
 * direct, composed, multi-step, and automatic-segment chains; step output is
 * validated exactly; missing executables fail only the affected hydration;
 * and the post-migration graph is validated before any constructor runs.</p>
 */
class MigrationPathAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void directComposedMultiStepAndAutomaticChainsMigrate() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("chains");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("9", result.property("chains.direct.value"));
            assertEquals("1", result.property("chains.direct.directCount"));
            assertEquals("0", result.property("chains.direct.narrowCount"));
            assertEquals("0", result.property("chains.direct.composeCount"));
            assertEquals("9", result.property("chains.comp.value"));
            assertEquals("1", result.property("chains.comp.narrowCount"));
            assertEquals("1", result.property("chains.comp.composeCount"));
            assertEquals("9", result.property("chains.solo.value"));
            assertEquals("1", result.property("chains.solo.step1Count"));
            assertEquals("1", result.property("chains.solo.step2Count"));
            assertEquals("0", result.property("chains.solo.oldCount"));
            assertEquals("0", result.property("chains.solo.altCount"));
            assertEquals("Ada|42|null", result.property("chains.gap.loaded"),
                    "An automatic segment composes with a following explicit path");
            assertEquals("9|null", result.property("chains.after.loaded"),
                    "An explicit path composes with a following automatic segment");
            assertEquals("MIGRATION_FAILED", result.property("chains.amb.code"),
                    "Parallel chains to one target are ambiguous and never searched");
            assertEquals("1", result.property("chains.amb.source"));
            assertEquals("4", result.property("chains.amb.target"));
            assertEquals("null", result.property("chains.amb.upcaster"));
            assertEquals("true", result.property("chains.amb.oidOk"));
            assertEquals("0", result.property("chains.amb.totalCount"),
                    "No upcaster executes when the chain is ambiguous");
        });
    }

    @Test
    void invalidStepOutputsFailAtTheFailingStep() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("badsteps");
        IntegrityModes.each(results, (mode, result) -> {
            String[] names = {
                "unchanged", "wrongClass", "missing", "extra",
                "wrongType", "throws", "nullReturn", "wrongVersion"
            };
            for (int index = 0; index < names.length; index++) {
                String key = "bad." + names[index];
                assertEquals("MIGRATION_FAILED", result.property(key + ".code"), key);
                assertEquals("bad-" + index, result.property(key + ".upcaster"), key);
                assertEquals("1", result.property(key + ".source"), key);
                assertEquals("2", result.property(key + ".target"), key);
                assertEquals("true", result.property(key + ".oidOk"), key);
                assertEquals("5", result.property(key + ".fresh"),
                        "Objects stored at the target version remain readable: " + key);
            }
            assertEquals("MIGRATION_FAILED", result.property("bad.mid.code"));
            assertEquals("mid-bad-1-2", result.property("bad.mid.upcaster"));
            assertEquals("1", result.property("bad.mid.source"));
            assertEquals("2", result.property("bad.mid.target"));
            assertEquals("0", result.property("bad.mid.step2Count"),
                    "Validation after the first step prevents the second step from running");
        });
    }

    @Test
    void missingExecutablesFailOnlyTheAffectedHydration() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("missing");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("9", result.property("missing.oldSnapshot"),
                    "A snapshot pinned before the evolution still hydrates at its version");
            assertEquals("9", result.property("missing.sameHandle"));
            assertEquals("UPCASTER_MISSING", result.property("missing.reopened.code"));
            assertEquals("1", result.property("missing.reopened.source"));
            assertEquals("2", result.property("missing.reopened.target"));
            assertEquals("miss-1-2", result.property("missing.reopened.upcaster"));
            assertEquals("true", result.property("missing.reopened.oidOk"));
            assertEquals("5", result.property("missing.fresh"));
            assertEquals("2", result.property("missing.catalogVersion"),
                    "The durable catalog remains readable without a binding");
            assertEquals("CLASS_NOT_REGISTERED", result.property("missing.noBinding"));
            assertEquals("other", result.property("missing.other"),
                    "Unaffected classes remain readable");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("missing.startupWrong"),
                    "A startup path that does not match the retained steps fails the open");
            assertEquals("9", result.property("missing.startup"));
        });
    }

    @Test
    void postMigrationGraphValidationRunsBeforeConstruction() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("graph");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("UNSUPPORTED_GRAPH_CYCLE", result.property("graph.cycle"));
            assertEquals("0", result.property("graph.cycle.rootConstructions"),
                    "No POJO shell constructor runs when the migrated graph is unsupported");
            assertEquals("0", result.property("graph.cycle.childConstructions"),
                    "No record constructor runs when the migrated graph is unsupported");
            assertEquals("fresh|1", result.property("graph.cycle.fresh"));
            assertEquals("bee", result.property("graph.refGood.linkLabel"),
                    "A migration may retarget a reference to the new target Class ID");
            assertEquals("CORRUPTION_DETECTED", result.property("graph.refBad"),
                    "A migration-introduced unassignable reference fails before construction");
            assertEquals("bee", result.property("graph.target"));
            assertEquals("9", result.property("graph.shared.value"));
            assertEquals("true", result.property("graph.shared.same"),
                    "Shared references keep one identity through migration");
            assertEquals("1", result.property("graph.shared.countAfterFirst"),
                    "The upcaster runs once per stored object per hydration");
            assertEquals("1", result.property("graph.shared.countAfterSecond"),
                    "A transaction-cached object is not re-migrated on a later load");
        });
    }

    @Test
    void constructorAndAdapterFidelityApplyAfterMigration() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("fidelity");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("apples|3|migrated", result.property("fidelity.repair.loaded"),
                    "An upcaster supplies the value a validating constructor requires");
            assertEquals("CONSTRUCTOR_NORMALIZATION_UNSUPPORTED", result.property("fidelity.norm"));
            assertEquals("1", result.property("fidelity.norm.upcasterCount"),
                    "Constructor normalization is not retried through the upcaster");
            assertEquals("10", result.property("fidelity.money.loaded"),
                    "An opaque value migrated to the new adapter pair decodes with the new adapter");
            assertEquals("MIGRATION_FAILED", result.property("fidelity.moneyBad.code"),
                    "An opaque output with the old adapter pair fails step validation");
            assertEquals("money-bad-1-2", result.property("fidelity.moneyBad.upcaster"));
            assertEquals("1", result.property("fidelity.moneyBad.source"));
            assertEquals("2", result.property("fidelity.moneyBad.target"));
        });
    }

    @Test
    void abortedSchemaTransactionsPublishNothing() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("abort");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("1", result.property("abort.versionAfterRollback"));
            assertEquals("CLASS_NOT_REGISTERED", result.property("abort.descriptorAfterRollback"),
                    "The rolled-back version 2 descriptor was never published");
            assertEquals("9", result.property("abort.loadedV1"));
            assertEquals("2", result.property("abort.versionAfter"),
                    "The same path identity may be published after the abort");
            assertEquals("9", result.property("abort.migrated"));
        });
    }

    @Test
    void malformedRegistrationsRejectTheWholeBatch() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("reject");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("reg.dupId"));
            assertEquals("2", result.property("reg.versionAfterDupId"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("reg.dupEndpoint"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("reg.steppedAuto"));
            assertEquals("1", result.property("reg.autoVersion"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("reg.republish"));
            assertEquals("2", result.property("reg.versionAfterRepublish"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("reg.newClass"));
            assertEquals("CLASS_NOT_REGISTERED", result.property("reg.newClassVersion"));
        });
    }

    private Map<IntegrityMode, ModulePathProcess.Result> run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> MigrationPathFixture.run(space, directory, options),
                "scenario=" + scenario);
        results.forEach((mode, result) -> assertEquals(mode.name(), result.property("mode.name"),
                "The fixture must echo the integrity mode it actually ran"));
        return results;
    }
}
