package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves snapshot-bound 3VL scan queries (ticket 18) through the real engine.
 *
 * <p>Every case runs in a child JVM on a real module path: direct method
 * references bind eagerly to exact ClassId/FieldId pairs, SQL three-valued
 * logic governs every comparison and connective, full-text scan fallback uses
 * the selected tokenizer without an index, and queries capture the exact root,
 * catalogs, and staged write-overlay changes of their transaction.</p>
 */
class QueryScanAcceptanceTest {

    @TempDir
    Path workspace;

    @Test
    void comparisonsUseSqlThreeValuedLogicOverNullFields() {
        ModulePathProcess.Result result = run("basic");
        assertEquals("ada", result.property("basic.eqName"), result.output());
        assertEquals("alan", result.property("basic.gtAge"), result.output());
        assertEquals("ada,alan", result.property("basic.geAge"), result.output());
        assertEquals("edsger", result.property("basic.ltAge"), result.output());
        assertEquals("ada,edsger", result.property("basic.leAge"), result.output());
        assertEquals("alan,edsger", result.property("basic.neAge"), result.output());
        assertEquals("alan,edsger", result.property("basic.notEqAge"), result.output());
        assertEquals("grace", result.property("basic.isNullAge"), result.output());
        assertEquals("ada,alan,edsger", result.property("basic.isNotNullAge"), result.output());
        assertEquals("ada,alan", result.property("basic.orAgeName"), result.output());
        assertEquals("", result.property("basic.andContradiction"), result.output());
        assertEquals("ada,alan,edsger", result.property("basic.notIsNull"), result.output());
        assertEquals("grace", result.property("basic.notIsNotNull"), result.output());
        assertEquals("alan", result.property("basic.repeatedWhere"), result.output());
        assertEquals("true", result.property("basic.booleanEq"), result.output());
    }

    @Test
    void completeThreeValuedTruthTablesHoldForConnectivesAndNegation() {
        ModulePathProcess.Result result = run("basic");
        assertEquals("FALSE", result.property("basic.notT"), result.output());
        assertEquals("TRUE", result.property("basic.notF"), result.output());
        assertEquals("UNKNOWN", result.property("basic.notU"), result.output());
        String[] states = {"TRUE", "FALSE", "UNKNOWN"};
        String[][] andTable = {
            {"TRUE", "FALSE", "UNKNOWN"},
            {"FALSE", "FALSE", "FALSE"},
            {"UNKNOWN", "FALSE", "UNKNOWN"},
        };
        String[][] orTable = {
            {"TRUE", "TRUE", "TRUE"},
            {"TRUE", "FALSE", "UNKNOWN"},
            {"TRUE", "UNKNOWN", "UNKNOWN"},
        };
        String[] letters = {"T", "F", "U"};
        for (int left = 0; left < 3; left++) {
            for (int right = 0; right < 3; right++) {
                assertEquals(andTable[left][right],
                        result.property("basic.and" + letters[left] + letters[right]),
                        "AND of " + states[left] + " and " + states[right] + ": " + result.output());
                assertEquals(orTable[left][right],
                        result.property("basic.or" + letters[left] + letters[right]),
                        "OR of " + states[left] + " and " + states[right] + ": " + result.output());
            }
        }
    }

    @Test
    void fullTextScanFallbackUsesSelectedTokenizerAndNullDocumentsAreUnknown() {
        ModulePathProcess.Result result = run("basic");
        assertEquals("ada,edsger", result.property("basic.ftAllJava"), result.output());
        assertEquals("ada,alan,edsger", result.property("basic.ftAnyJavaTea"), result.output());
        assertEquals("edsger", result.property("basic.ftAllJavaCoffee"), result.output());
        assertEquals("alan", result.property("basic.ftNotJava"), result.output());
        assertEquals("ada,comma", result.property("basic.ftGuardJava"), result.output());
        assertEquals("false", result.property("basic.ftGuardSawNull"), result.output());
        assertEquals("comma", result.property("basic.ftCommaJava"), result.output());
        assertEquals("INVALID_QUERY", result.property("basic.ftUnregistered"), result.output());
    }

    @Test
    void fieldReferencesBindEagerlyToExactPersistedFields() {
        ModulePathProcess.Result result = run("binding");
        assertEquals("1:ada", result.property("binding.inherited"), result.output());
        assertEquals("0", result.property("binding.getterCallsAfterQuery"), result.output());
        assertEquals("FIELD_NOT_PERSISTED", result.property("binding.derivedCode"), result.output());
        assertEquals("FIELD_NOT_PERSISTED", result.property("binding.transientCode"), result.output());
        assertEquals("INVALID_SCHEMA_DEFINITION", result.property("binding.wrongOwnerCode"), result.output());
        assertEquals("CLASS_NOT_REGISTERED", result.property("binding.unregisteredCode"), result.output());
        assertEquals("UNSUPPORTED_FIELD_ACCESSOR", result.property("binding.staticCode"), result.output());
        assertEquals("1", result.property("binding.reusedOnSub"), result.output());
        assertEquals("1", result.property("binding.reusedOnBase"), result.output());
        assertEquals("0", result.property("binding.exactRootSubExcludesBase"), result.output());
        assertEquals("0", result.property("binding.exactRootBaseExcludesSub"), result.output());
        assertEquals("1", result.property("binding.genericDirect"), result.output());
        assertEquals("1", result.property("binding.genericViaInterface"), result.output());
    }

    @Test
    void writeTransactionQueriesSeeTheStagedOverlay() {
        ModulePathProcess.Result result = run("overlay");
        assertEquals("2", result.property("overlay.stagedUncommitted"), result.output());
        assertEquals("1", result.property("overlay.createdBeforePersist"), result.output());
        assertEquals("2", result.property("overlay.afterStagedDelete"), result.output());
        assertEquals("CLASS_NOT_REGISTERED", result.property("overlay.afterRollbackCode"), result.output());
        assertEquals("2", result.property("overlay.afterCommit"), result.output());
    }

    @Test
    void persistedEqualityAndRangeSemanticsFollowSchemaTypes() {
        ModulePathProcess.Result result = run("types");
        assertEquals("r1", result.property("types.enumEq"), result.output());
        assertEquals("r2,r3", result.property("types.enumGt"), result.output());
        assertEquals("r1,r3", result.property("types.decimalEqScale"), result.output());
        assertEquals("r2,r3", result.property("types.uuidGt"), result.output());
        assertEquals("r1", result.property("types.blobEq"), result.output());
        assertEquals("r2", result.property("types.blobGt"), result.output());
        assertEquals("r2", result.property("types.floatEqNaN"), result.output());
        assertEquals("r1,r3", result.property("types.floatLtNaN"), result.output());
        assertEquals("", result.property("types.floatGtNaN"), result.output());
        assertEquals("r3", result.property("types.floatEqNegZero"), result.output());
        assertEquals("", result.property("types.floatEqPosZero"), result.output());
        assertEquals("r2,r3", result.property("types.instantGt"), result.output());
        assertEquals("r1,r3", result.property("types.optionalEq"), result.output());
        assertEquals("r2", result.property("types.optionalEmpty"), result.output());
        assertEquals("r2", result.property("types.listEq"), result.output());
        assertEquals("INCOMPATIBLE_FIELD_TYPE", result.property("types.listRangeCode"), result.output());
        assertEquals("INCOMPATIBLE_FIELD_TYPE", result.property("types.listSortCode"), result.output());
        assertEquals("1", result.property("types.adaptedEq"), result.output());
        assertEquals("1", result.property("types.refEqAttached"), result.output());
        assertEquals("AMBIGUOUS_ATTACHMENT", result.property("types.refEqDetachedCode"), result.output());
        assertEquals("INCOMPATIBLE_FIELD_TYPE", result.property("types.refRangeCode"), result.output());
    }

    @Test
    void sortingPaginationAndPageOnlyHydrationSubstrateHolds() {
        ModulePathProcess.Result result = run("sortpage");
        assertEquals("n2,n4,n1,n3", result.property("sortpage.ascAge"), result.output());
        assertEquals("n1,n3,n4,n2", result.property("sortpage.descAge"), result.output());
        assertEquals("n2,n4,n3,n1", result.property("sortpage.appendedKeys"), result.output());
        assertEquals("n4,n1", result.property("sortpage.offsetLimit"), result.output());
        assertEquals("0", result.property("sortpage.offsetBeyond"), result.output());
        assertEquals("0:true", result.property("sortpage.limitZero"), result.output());
        assertEquals("IllegalArgumentException", result.property("sortpage.negativeOffset"), result.output());
        assertEquals("IllegalArgumentException", result.property("sortpage.negativeLimit"), result.output());
        assertEquals("1:ok", result.property("sortpage.offPageBoomExcluded"), result.output());
        assertEquals("1", result.property("sortpage.offPageConstructions"), result.output());
        assertEquals("0:0", result.property("sortpage.limitZeroConstructions"), result.output());
        assertEquals("CONSTRUCTOR_REJECTED", result.property("sortpage.boomOnPageCode"), result.output());
    }

    @Test
    void boundQueriesPinSnapshotRowsAndBindingGenerations() {
        ModulePathProcess.Result result = run("snapshot");
        assertEquals("SnapV1", result.property("snapshot.oldBoundClass"), result.output());
        assertEquals("ada", result.property("snapshot.oldBoundName"), result.output());
        assertEquals("ada,grace", result.property("snapshot.oldRows"), result.output());
        assertEquals("CLASS_NOT_REGISTERED", result.property("snapshot.oldV2Code"), result.output());
        assertEquals("SnapV2", result.property("snapshot.newClass"), result.output());
        assertEquals("ada", result.property("snapshot.newTitle"), result.output());
        assertEquals("42", result.property("snapshot.newScore"), result.output());
    }

    private ModulePathProcess.Result run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        try {
            java.nio.file.Files.createDirectories(database.getParent());
        } catch (java.io.IOException failure) {
            throw new AssertionError("Cannot create the fixture parent directory", failure);
        }
        return QueryScanFixture.run(workspace, database, "scenario=" + scenario);
    }
}
