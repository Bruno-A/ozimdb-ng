package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the omission, final-field, constructor, and adapter fidelity slice of
 * ticket 15 through the real engine.
 *
 * <p>Every case runs in a child JVM on a real module path in all three
 * Integrity Modes.</p>
 */
class OmissionFidelityAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void accessorOnlyRecordSelectionsMatchComponents() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("accessoronly");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("ada", result.property("accessoronly.name"));
            assertEquals("7", result.property("accessoronly.x"));
        });
    }

    @Test
    void omittedMembersAreNeverPersistedOrInvokedAndConflictsFailClosed() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("omission");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.persistKeyword"),
                    "A Java transient member cannot be persisted");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.persistAnnotated"),
                    "An @Transient field cannot be persisted");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.persistHidden"),
                    "An @Transient accessor cannot be persisted");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.persistStatic"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.persistedAndTransient"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.adapterOnTransient"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.accessorOnlyPojo"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.accessorOnlyTransientPojo"));
            assertEquals("INCOMPATIBLE_FIELD_TYPE", result.property("errors.incompatiblePairing"),
                    "The backing field type must be compatible with the accessor return type");
            assertEquals("none", result.property("errors.consistentMarkers"),
                    "Consistent omission markers without persistence register cleanly");
            assertEquals("0", result.property("omission.hiddenCallsAfterPersist"),
                    "An omitted accessor is never invoked during capture");
            assertEquals("ada", result.property("omission.name"));
            assertEquals("null", result.property("omission.keyword"));
            assertEquals("null", result.property("omission.annotated"));
            assertEquals("null", result.property("omission.hidden"));
            assertEquals("t0", result.property("omission.token"));
            assertEquals("1", result.property("omission.hiddenCallsAfterLoad"),
                    "Only the fixture's own load-time call increments the omitted getter counter");
        });
    }

    @Test
    void recordComponentOmissionFailsRegistrationNamingEveryComponent() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("recordomission");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.partial")
                    .split("\\|")[0]);
            assertTrue(
                    result.property("errors.partial").contains("c (index 2)"),
                    "The omitted component is named with its index: " + result.property("errors.partial"));
            assertTrue(
                    result.property("errors.onlyA").contains("b (index 1)")
                            && result.property("errors.onlyA").contains("c (index 2)"),
                    "Every omitted component is named in one failure: "
                            + result.property("errors.onlyA"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.annotatedComponent")
                    .split("\\|")[0]);
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.transientComponent")
                    .split("\\|")[0]);
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.accessorOnlyTransient")
                    .split("\\|")[0]);
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("errors.crossWired"),
                    "A record field paired with another component's accessor is rejected");
            assertEquals("UNSUPPORTED_FIELD_ACCESSOR", result.property("errors.accessorOnlyLambda"),
                    "A plain lambda cannot be matched to a record component");
            assertEquals("none", result.property("errors.mixedForms"),
                    "Field-aware and accessor-only record selections may be mixed");
        });
    }

    @Test
    void persistedFinalFieldsFailTogetherAndOmittedFinalsAreAllowed() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("finals");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("FINAL_POJO_FIELD_UNSUPPORTED", result.property("errors.twoFinals"));
            assertTrue(
                    result.property("errors.twoFinalsMessage").contains("first")
                            && result.property("errors.twoFinalsMessage").contains("second"),
                    "Every offending final field is named: "
                            + result.property("errors.twoFinalsMessage"));
            assertTrue(
                    result.property("errors.twoFinalsContext").contains("first")
                            && result.property("errors.twoFinalsContext").contains("second"),
                    "The structured context carries every final field: "
                            + result.property("errors.twoFinalsContext"));
            assertEquals("FINAL_POJO_FIELD_UNSUPPORTED", result.property("errors.finalWithAdapter"),
                    "An adapter does not exempt a final owning field");
            assertEquals("none", result.property("errors.allowedFinals"),
                    "Transient, annotated, and programmatically omitted finals are allowed");
        });
    }

    @Test
    void mutableRebindingRestoresHydrationWithoutRewritingHistory() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("rebind");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("FINAL_POJO_FIELD_UNSUPPORTED", result.property("rebind.finalCode"),
                    "The final-field binding is rejected under the retained Class ID");
            assertEquals("original", result.property("rebind.name"),
                    "The compatible mutable binding hydrates the retained history unchanged");
        });
    }

    @Test
    void constructorNormalizationFailsAfterWholeGraphPopulation() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("normalization");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("0", result.property("normalize.registerConstructions"),
                    "Registration never executes a record constructor as a probe");
            assertEquals("CONSTRUCTOR_NORMALIZATION_UNSUPPORTED", result.property("normalize.code"));
            assertEquals("1", result.property("normalize.failedConstructions"),
                    "One user load attempt constructs exactly once; no automatic retry");
            assertEquals("CONSTRUCTOR_NORMALIZATION_UNSUPPORTED", result.property("normalize.codeAgain"));
            assertEquals("2", result.property("normalize.totalConstructions"));
            assertEquals("p,1", result.property("normalize.unaffected"),
                    "Unaffected objects stay readable after a fidelity failure");
            assertEquals("ada", result.property("normalize.plainValue"));
            assertEquals("1", result.property("normalize.plainConstructions"));
            assertEquals("true", result.property("normalize.cachedSame"),
                    "The transaction cache returns the already-hydrated instance");
            assertEquals("1", result.property("normalize.cachedConstructions"),
                    "A cached instance is not reconstructed or re-verified");
            assertEquals("0", result.property("normalize.mutatorRegisterConstructions"));
            assertEquals("CONSTRUCTOR_NORMALIZATION_UNSUPPORTED", result.property("normalize.childCode"),
                    "A record constructor mutating a child POJO is detected whole-graph");
            assertEquals("kid", result.property("normalize.childAfterDisarm"),
                    "The failed attempt leaves stored history unchanged");
        });
    }

    @Test
    void adaptersRoundTripCanonicallyAndFailWithTheRightCodes() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("adapters");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("ADAPTER_ROUNDTRIP_MISMATCH", result.property("adapters.hiddenOid"),
                    "An adapter hiding an OID reference fails at capture");
            assertEquals("ADAPTER_ROUNDTRIP_MISMATCH", result.property("adapters.wrongType"),
                    "An adapter encoding the wrong declared type fails at capture");
            assertEquals("0", result.property("adapters.registerAdapterCalls"),
                    "Registration never executes adapter encode/decode");
            assertEquals("MIGRATION_REQUIRED", result.property("adapters.versionMismatch"),
                    "A different adapter version is a migration-required change and fails closed "
                            + "at registration without a supplied migration path");
            assertEquals("ADAPTER_ROUNDTRIP_MISMATCH", result.property("adapters.brokenDecode"),
                    "A non-canonical decode round trip fails at hydration");
            assertEquals("ada", result.property("adapters.goodToken"));
            assertEquals("none", result.property("adapters.normalizedAdapterMatching"),
                    "An adapter matches an accessor-only selection by normalized method identity");
            assertEquals("ADAPTER_ROUNDTRIP_MISMATCH", result.property("adapters.baselineFirst"),
                    "The adapter baseline is attributed before constructor normalization");
            assertEquals("0", result.property("adapters.baselineConstructions"),
                    "The canonical constructor never runs when the adapter baseline fails");
            assertEquals("CONSTRUCTOR_NORMALIZATION_UNSUPPORTED",
                    result.property("adapters.normalizationAfterBaseline"),
                    "With a canonical adapter, constructor transformation is normalization");
        });
    }

    @Test
    void inheritanceOverrideBridgeAndSyntheticRulesFailClosed() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("inheritance");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("ada", result.property("inheritance.name"));
            assertEquals("null", result.property("inheritance.secret"),
                    "A base field marker stays effective when flattened into the subclass");
            assertEquals("x1", result.property("inheritance.extra"));
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("inheritance.transientOverride"),
                    "Explicit persistence contradicts the exact override's @Transient marker");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("inheritance.baseAnnotatedAccessor"));
            assertEquals("none", result.property("inheritance.overrideClearsAnnotation"),
                    "A base accessor annotation is not inherited by an unannotated override");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("inheritance.hiddenField"),
                    "A subclass field hiding an inherited persisted field fails closed");
            assertEquals("none", result.property("inheritance.covariantBridge"),
                    "A covariant override resolves past its bridge method");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("inheritance.covariantTransient"),
                    "The @Transient marker on the covariant override is honored");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("inheritance.syntheticField"),
                    "A synthetic outer-reference field cannot be persisted");
            assertEquals("none", result.property("inheritance.baseRefUsesOverride"),
                    "A base-written reference dispatches to the unannotated override");
            assertEquals("INVALID_SCHEMA_DEFINITION", result.property("inheritance.baseRefHitsTransientOverride"),
                    "A base-written reference still hits the annotated override");
        });
    }

    private Map<IntegrityMode, ModulePathProcess.Result> run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> OmissionFidelityFixture.run(space, directory, options),
                "scenario=" + scenario);
        results.forEach((mode, result) -> assertEquals(mode.name(), result.property("mode.name"),
                "The fixture must echo the integrity mode it actually ran"));
        return results;
    }
}
