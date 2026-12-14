package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the structural-container, identity, cycle, attachment, update, and
 * delete-integrity slice of ticket 14 through the real engine.
 *
 * <p>Every case runs in a child JVM on a real module path in all three
 * Integrity Modes: arrays, lists, sets, maps, and Optionals preserve their
 * contracted semantics, shared managed identity survives while container
 * aliasing is lost, unsupported cycles fail atomically at capture, ownership
 * is session-scoped, and deletes validate the final overlay at commit.</p>
 */
class GraphIntegrityAcceptanceTest {

    @TempDir
    static Path workspace;

    @Test
    void containersPreserveOrderDuplicatesNullsAndCanonicalHydration() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("containers");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("b,<null>,a,b", result.property("containers.tags"),
                    "Lists preserve encounter order, duplicates, and nulls");
            assertEquals("a,b", result.property("containers.tagSet"),
                    "Sets hydrate in canonical encoded order");
            assertEquals("LinkedHashSet", result.property("containers.tagSetClass"));
            assertEquals("ArrayList", result.property("containers.listClass"));
            assertEquals("LinkedHashMap", result.property("containers.scoresClass"));
            assertEquals("art=7,math=9", result.property("containers.scores"));
            assertEquals("true", result.property("containers.byNameNullValue"));
            assertEquals("Paris", result.property("containers.byNameA"));
            assertEquals("a,b,n", result.property("containers.byNameKeys"),
                    "Map hydration follows canonical key order");
            assertEquals("none", result.property("containers.byChildNull"));
            assertEquals("shared", result.property("containers.byChildShared"));
            assertEquals("Paris,Lyon,Same,Same,<null>", result.property("containers.list"));
            assertEquals("5", result.property("containers.listSize"));
            assertEquals("true", result.property("containers.equalDistinct"),
                    "Equal-but-distinct managed objects keep distinct identity");
            assertEquals("true", result.property("containers.sharedSame"),
                    "A shared managed object keeps one hydrated instance");
            assertEquals("true", result.property("containers.optSame"));
            assertEquals("[Lyon, Paris, <null>]", result.property("containers.array"));
            assertEquals("Child[]", result.property("containers.arrayClass"));
            assertEquals("a,null,b", result.property("containers.matrix"));
            assertEquals("[3, 1, 3]", result.property("containers.numbers"));
            assertEquals("k=v", result.property("containers.arrayKeys"));
            assertEquals("true", result.property("containers.aliasLost"),
                    "Shared container aliasing is not preserved");
            assertEquals("true", result.property("containers.aliasChildSame"),
                    "Managed identity inside shared containers is preserved");
            assertEquals("true", result.property("containers.optEmpty"),
                    "Optional.empty() survives as a present empty Optional");
            assertEquals("true", result.property("containers.optNull"),
                    "A null Optional field remains distinct from Optional.empty()");
        });
    }

    @Test
    void unrepresentableContainersFailAtomicallyAtCapture() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("containererrors");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("UNSUPPORTED_CONTAINER_VALUE", result.property("errors.brokenSet"),
                    "A set that loses entries under LinkedHashSet semantics fails at capture");
            assertEquals("TRANSACTION_POISONED", result.property("errors.brokenSetPoisoned"),
                    "A container-value failure makes the transaction rollback-only");
            assertEquals("UNSUPPORTED_CONTAINER_VALUE", result.property("errors.arrayKeyCollision"),
                    "Two array keys with the same canonical encoding cannot coexist");
            assertEquals("UNSUPPORTED_GRAPH_CYCLE", result.property("errors.containerCycle"),
                    "A list containing itself is a container-only cycle");
        });
    }

    @Test
    void pojoBrokenCyclesRoundTripAndRecordOnlyCyclesFailAtCapture() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("cycles");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("cycles.loopNext"));
            assertEquals("true", result.property("cycles.loopKids"));
            assertEquals("true", result.property("cycles.loopByName"));
            assertEquals("true", result.property("cycles.loopByLoopKey"));
            assertEquals("true", result.property("cycles.loopArray"));
            assertEquals("true", result.property("cycles.loopOpt"));
            assertEquals("mix", result.property("cycles.mixedName"));
            assertEquals("mixedloop", result.property("cycles.mixedLoopName"));
            assertEquals("true", result.property("cycles.mixedCloses"),
                    "A mixed POJO/record cycle closes on the same record instance");
            assertEquals("UNSUPPORTED_GRAPH_CYCLE", result.property("cycles.recordList"));
            assertEquals("TRANSACTION_POISONED", result.property("cycles.recordListPoisoned"));
            assertEquals("UNSUPPORTED_GRAPH_CYCLE", result.property("cycles.recordMutual"));
            assertEquals("UNSUPPORTED_GRAPH_CYCLE", result.property("cycles.hubSubcycle"),
                    "A POJO elsewhere in the component does not legalize a record-only subcycle");
            assertEquals("root", result.property("cycles.loopStillThere"),
                    "Failed captures commit no partial graph");
        });
    }

    @Test
    void attachmentOwnershipIsSessionScopedAndReleasedOnClose() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("attachment");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("attachment.sameTxAgain"),
                    "Persisting an attached root in the same transaction returns its OID");
            assertEquals("AMBIGUOUS_ATTACHMENT", result.property("attachment.crossTx"),
                    "An instance owned by an earlier transaction is not re-adopted");
            assertEquals("true", result.property("attachment.crossTxRepair"),
                    "An ambiguous-attachment failure leaves the transaction usable");
            assertEquals("AMBIGUOUS_ATTACHMENT", result.property("attachment.crossSession"));
            assertEquals("AMBIGUOUS_ATTACHMENT", result.property("attachment.nestedCrossSession"),
                    "A reachable object owned by another session is not adopted");
            assertEquals("true", result.property("attachment.rollbackNewInstance"));
            assertEquals("none", result.property("attachment.afterSessionClose"),
                    "Closing the owning session releases attachment ownership");
            assertEquals("true", result.property("attachment.afterSessionCloseNewOid"));
        });
    }

    @Test
    void managedIdentityIsPreservedAcrossLoadsWithinATransaction() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("identity");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("true", result.property("identity.readParentFirst"));
            assertEquals("true", result.property("identity.readChildFirst"));
            assertEquals("true", result.property("identity.persistLoadedChild"),
                    "Persisting a child loaded in the same write transaction returns its OID");
        });
    }

    @Test
    void updatePreservesIdentityValidatesTheWholeGraphAndNeverCascades() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("update");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("B", result.property("update.directAfter"),
                    "An explicit update replaces the root graph under the same OID");
            assertEquals("A", result.property("update.oldChildAlive"),
                    "Update never cascade-deletes formerly referenced children");
            assertEquals("TYPE_MISMATCH/TransactionException", result.property("update.typeMismatch"),
                    "Update type mismatch is a deterministic repairable transaction failure");
            assertEquals("repaired", result.property("update.afterRepair"));
            assertEquals("mutated", result.property("update.sameInstanceRecaptured"),
                    "Updating with the attached instance recaptures its current state");
            assertEquals("UNSUPPORTED_GRAPH_CYCLE", result.property("update.cycleThroughExisting"),
                    "A cycle through an already-attached record child is rejected");
            assertEquals("TRANSACTION_POISONED", result.property("update.cyclePoisoned"));
            assertEquals("a", result.property("update.cycleOriginal"));
        });
    }

    @Test
    void deleteValidatesTheFinalOverlayAndPermitsMutualDeletion() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("delete");
        IntegrityModes.each(results, (mode, result) -> {
            for (String edge : new String[] {"direct", "list", "set", "mapValue", "mapKey", "array", "opt"}) {
                assertEquals("REFERENTIAL_INTEGRITY_VIOLATION", result.property("delete." + edge),
                        "A live " + edge + " reference blocks deletion of its target");
                assertEquals("ENTITY_NOT_FOUND", result.property("delete." + edge + "Gone"),
                        "After repair the " + edge + " deletion commits");
            }
            assertEquals("REFERENTIAL_INTEGRITY_VIOLATION", result.property("delete.rollbackBlocked"));
            assertEquals("rollbackChild", result.property("delete.rollbackRestores"),
                    "Rollback after a referential failure restores the original graph");
            assertEquals("none", result.property("delete.emptyOptional"),
                    "Optional.empty() removes the graph edge and does not block deletion");
            assertEquals("REFERENTIAL_INTEGRITY_VIOLATION", result.property("delete.mutualOne"),
                    "Deleting one side of a mutual cycle fails");
            assertEquals("none", result.property("delete.mutualBoth"),
                    "Deleting both sides of a mutual cycle commits as a unit");
            assertEquals("REFERENTIAL_INTEGRITY_VIOLATION", result.property("delete.globalFirst"));
            assertEquals("REFERENTIAL_INTEGRITY_VIOLATION", result.property("delete.globalStillBlocked"),
                    "The scan is global: repairing an unrelated object does not unblock deletion");
            assertEquals("none", result.property("delete.globalRepaired"));
        });
    }

    @Test
    void hydrationEqualityCollapseFailsAtomicallyAndRetries() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("collapse");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("UNSUPPORTED_CONTAINER_VALUE", result.property("collapse.code"),
                    "Current Java equality collapsing a stored set fails atomically");
            assertEquals("2", result.property("collapse.afterReset"),
                    "The same load succeeds once equality is restored");
        });
    }

    @Test
    void recordComponentContainersObservePopulatedShells() {
        Map<IntegrityMode, ModulePathProcess.Result> results = run("recordset");
        IntegrityModes.each(results, (mode, result) -> {
            assertEquals("2", result.property("recordset.size"));
            assertEquals("a,b", result.property("recordset.names"),
                    "A record component set of value-equal POJOs hydrates populated, not collapsed");
        });
    }

    private Map<IntegrityMode, ModulePathProcess.Result> run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        Map<IntegrityMode, ModulePathProcess.Result> results = ApplicationFixtureModes.runAll(
                workspace, database,
                (space, directory, options) -> GraphIntegrityFixture.run(space, directory, options),
                "scenario=" + scenario);
        results.forEach((mode, result) -> assertEquals(mode.name(), result.property("mode.name"),
                "The fixture must echo the integrity mode it actually ran"));
        return results;
    }
}
