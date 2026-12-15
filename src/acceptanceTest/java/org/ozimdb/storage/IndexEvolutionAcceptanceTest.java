package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves index evolution under schema change (ticket 22, governed by Index
 * Evolution Under Field Removal or Rename): pure renames retain IndexIds,
 * valid retypes/enum/adapter/migration changes retain and rebuild, structurally
 * invalid indexes drop whole in the schema transaction without shrinking or
 * name rebinding, old snapshots keep their pinned catalogs, and aborted
 * evolution leaves no trace.
 */
class IndexEvolutionAcceptanceTest {

    @TempDir
    Path workspace;

    @Test
    void fieldRemovalDropsWholeIndexesAndReaddGetsAFreshFieldId() throws IOException {
        ModulePathProcess.Result result = run("removal");
        assertEquals("1", result.property("rem.legacyIndex"), result.output());
        assertEquals("2", result.property("rem.ageIndex"), result.output());
        assertEquals("3", result.property("rem.compositeIndex"), result.output());
        assertEquals("4", result.property("rem.replacementAgeIndex"), result.output());
        assertEquals("1,2,3", result.property("rem.pinnedCatalog"), result.output());
        assertEquals("bob", result.property("rem.pinnedLegacy"), result.output());
        assertEquals("op=index-probe;used=1;fallback=;residual=true",
                result.property("rem.pinnedLegacyPlan"), result.output());
        assertEquals("2", result.property("rem.version"), result.output());
        assertEquals("2,4", result.property("rem.catalogAfterDrop"), result.output());
        assertEquals("ada,cy", result.property("rem.ageEq"), result.output());
        assertEquals("op=index-probe;used=2,4;fallback=;residual=true",
                result.property("rem.ageEqPlan"), result.output());
        assertEquals("op=scan;used=;fallback=no-index;residual=true",
                result.property("rem.nameEqPlan"), result.output());
        assertEquals("3", result.property("rem.version3"), result.output());
        assertEquals("1,2,4", result.property("rem.v3FieldIds"), result.output());
        assertEquals("2,4", result.property("rem.catalogAfterReadd"), result.output());
        assertEquals("", result.property("rem.readdedLegacy"), result.output());
        assertEquals("op=scan;used=;fallback=no-index;residual=true",
                result.property("rem.readdedLegacyPlan"), result.output());
        assertEquals("5", result.property("rem.newLegacyIndex"), result.output());
        assertEquals("2,4,5", result.property("rem.catalogAfterCheckpoint"), result.output());
        assertEquals("dan", result.property("rem.legacyAfterReopen"), result.output());
        assertEquals("op=index-probe;used=5;fallback=;residual=true",
                result.property("rem.legacyAfterReopenPlan"), result.output());
        assertEquals("6", result.property("rem.freshAfterCheckpoint"), result.output());

        CheckpointView checkpoint = latestCheckpoint(workspace.resolve("removal").resolve("database"));
        assertEquals(3, checkpoint.indexCount(), "the checkpoint carries the live index definitions");
        assertEquals(5, checkpoint.indexHighWater(),
                "auto-dropped IndexIds 1 and 3 are never reused");
        assertTrue(
                checkpoint.blocks().stream()
                        .anyMatch(block -> block.type() == 2 && block.payload().length > 0),
                "the checkpoint carries a non-empty index-definition block");
    }

    @Test
    void persistedToTransientDropsTheIndexWithoutNameRevival() {
        ModulePathProcess.Result result = run("transient");
        assertEquals("1", result.property("tr.titleIndex"), result.output());
        assertEquals("2", result.property("tr.bodyIndex"), result.output());
        assertEquals("2", result.property("tr.version"), result.output());
        assertEquals("1", result.property("tr.catalogAfterTransient"), result.output());
        assertEquals("FIELD_NOT_PERSISTED", result.property("tr.bodyQuery"), result.output());
        assertEquals("3", result.property("tr.version3"), result.output());
        assertEquals("1", result.property("tr.catalogAfterReadd"), result.output());
        assertEquals("t2", result.property("tr.bodyAfterReadd"), result.output());
        assertEquals("op=scan;used=;fallback=no-index;residual=true",
                result.property("tr.bodyAfterReaddPlan"), result.output());
    }

    @Test
    void pureFieldAndClassRenamesRetainIndexIdsAndPinnedSnapshots() {
        ModulePathProcess.Result result = run("rename");
        assertEquals("1", result.property("ren.nameIndex"), result.output());
        assertEquals("2", result.property("ren.ageIndex"), result.output());
        assertEquals("1", result.property("ren.versionAfterFieldRename"), result.output());
        assertEquals("1,2", result.property("ren.catalogAfterFieldRename"), result.output());
        assertEquals("name,age,legacy", result.property("ren.v1FieldNames"), result.output());
        assertEquals("ada", result.property("ren.namedEq"), result.output());
        assertEquals("op=index-probe;used=1;fallback=;residual=true",
                result.property("ren.namedEqPlan"), result.output());
        assertEquals("ada", result.property("ren.pinnedEq"), result.output());
        assertEquals("op=index-probe;used=1;fallback=;residual=true",
                result.property("ren.pinnedEqPlan"), result.output());
        assertEquals("1", result.property("ren.versionAfterClassRename"), result.output());
        assertEquals("1,2", result.property("ren.catalogAfterClassRename"), result.output());
        assertEquals("ada", result.property("ren.classEq"), result.output());
        assertEquals("op=index-probe;used=1;fallback=;residual=true",
                result.property("ren.classEqPlan"), result.output());
        assertEquals("1,2", result.property("ren.reopenCatalog"), result.output());
        assertEquals("ada", result.property("ren.reopenEq"), result.output());
        assertEquals("op=index-probe;used=1;fallback=;residual=true",
                result.property("ren.reopenEqPlan"), result.output());
    }

    @Test
    void wideningAndEnumAppendRetainAndRebuildWithNulls() {
        ModulePathProcess.Result result = run("retype");
        assertEquals("1", result.property("ret.countIndex"), result.output());
        assertEquals("2", result.property("ret.compositeIndex"), result.output());
        assertEquals("2", result.property("ret.version"), result.output());
        assertEquals("1,2", result.property("ret.catalog"), result.output());
        assertEquals("a,d", result.property("ret.countEq5"), result.output());
        assertEquals("op=index-probe;used=1;fallback=;residual=true",
                result.property("ret.countEq5Plan"), result.output());
        assertEquals("a", result.property("ret.compositeEq"), result.output());
        assertEquals("op=composite-probe;used=2;fallback=;residual=true",
                result.property("ret.compositeEqPlan"), result.output());
        assertEquals("b", result.property("ret.countNull"), result.output());
        assertEquals("op=index-probe;used=1;fallback=;residual=true",
                result.property("ret.countNullPlan"), result.output());
        assertEquals("3", result.property("ret.shadeIndex"), result.output());
        assertEquals("2", result.property("ret.swatchVersion"), result.output());
        assertEquals("1,2,3", result.property("ret.catalogAfterEnum"), result.output());
        assertEquals("BLUE", result.property("ret.blueEq"), result.output());
        assertEquals("op=index-probe;used=3;fallback=;residual=true",
                result.property("ret.blueEqPlan"), result.output());
        assertEquals("GREEN", result.property("ret.greenEq"), result.output());
        assertEquals("op=index-probe;used=3;fallback=;residual=true",
                result.property("ret.greenEqPlan"), result.output());
    }

    @Test
    void migrationRetypesRetainWhileIneligibleRetypesDropWhole() {
        ModulePathProcess.Result result = run("migration");
        assertEquals("1", result.property("mig.pathIndex"), result.output());
        assertEquals("2", result.property("mig.pathVersion"), result.output());
        assertEquals("1", result.property("mig.pathCatalog"), result.output());
        assertEquals("9", result.property("mig.pathEq9"), result.output());
        assertEquals("op=scan;used=;fallback=migration;residual=true",
                result.property("mig.pathEq9Plan"),
                "The bound migration path makes evaluation post-upcast, so stored-value "
                        + "probing falls back to scan with identical results: " + result.output());
        assertEquals("9", result.property("mig.pathMigratedGet"), result.output());
        assertEquals("2", result.property("mig.bagIndex"), result.output());
        assertEquals("2", result.property("mig.bagVersion"), result.output());
        assertEquals("1", result.property("mig.catalogAfterBagDrop"), result.output());
        assertEquals("1,1", result.property("mig.bagEq"),
                "Post-upcast, the version-1 string tag wraps to the same one-element list "
                        + "the version-2 row carries, so both rows match: " + result.output());
        assertEquals("op=scan;used=;fallback=migration;residual=true",
                result.property("mig.bagEqPlan"), result.output());
        assertEquals("3", result.property("mig.docIndex"), result.output());
        assertEquals("2", result.property("mig.docVersion"), result.output());
        assertEquals("1", result.property("mig.catalogAfterDocDrop"), result.output());
        assertEquals("4", result.property("mig.priceIndex"), result.output());
        assertEquals("2", result.property("mig.priceVersion"), result.output());
        assertEquals("1,4", result.property("mig.finalCatalog"), result.output());
        assertEquals("2", result.property("mig.priceEqCount"), result.output());
        assertEquals("op=scan;used=;fallback=migration;residual=true",
                result.property("mig.priceEqPlan"),
                "The retained price index is not probed over stored values once evaluation "
                        + "is post-upcast: " + result.output());
    }

    @Test
    void hierarchyRemovalDropsEachConcreteOwnerIndependently() {
        ModulePathProcess.Result result = run("hierarchy");
        assertEquals("1", result.property("hier.childLegacyIndex"), result.output());
        assertEquals("2", result.property("hier.baseLegacyIndex"), result.output());
        assertEquals("3", result.property("hier.childNameIndex"), result.output());
        assertEquals("2", result.property("hier.baseVersion"), result.output());
        assertEquals("2", result.property("hier.childVersion"), result.output());
        assertEquals("3", result.property("hier.catalog"), result.output());
        assertEquals("e1", result.property("hier.childNameEq"), result.output());
        assertEquals("op=index-probe;used=3;fallback=;residual=true",
                result.property("hier.childNameEqPlan"), result.output());
    }

    @Test
    void abortedEvolutionAndNetPermutationsPublishOneNetDiff() {
        ModulePathProcess.Result result = run("abort");
        assertEquals("1", result.property("ab.legacyIndex"), result.output());
        assertEquals("2", result.property("ab.ageIndex"), result.output());
        assertEquals("3", result.property("ab.abortedDefineId"), result.output());
        assertEquals("1", result.property("ab.versionAfterAbort"), result.output());
        assertEquals("1,2", result.property("ab.catalogAfterAbort"), result.output());
        assertEquals("bob", result.property("ab.legacyAfterAbort"), result.output());
        assertEquals("op=index-probe;used=1;fallback=;residual=true",
                result.property("ab.legacyAfterAbortPlan"), result.output());
        assertEquals("op=scan;used=;fallback=no-index;residual=true",
                result.property("ab.nameAfterAbortPlan"), result.output());
        assertEquals("3", result.property("ab.permutedDefineId"), result.output());
        assertEquals("2", result.property("ab.versionAfterCommit"), result.output());
        assertEquals("2", result.property("ab.catalogAfterCommit"), result.output());
        assertEquals("3", result.property("ab.reusedDefineId"), result.output());
        assertEquals("2,3", result.property("ab.finalCatalog"), result.output());
        assertEquals("ada", result.property("ab.nameEq"), result.output());
        assertEquals("op=index-probe;used=3;fallback=;residual=true",
                result.property("ab.nameEqPlan"), result.output());
    }

    private CheckpointView latestCheckpoint(Path database) throws IOException {
        Path checkpoints = database.resolve("checkpoints");
        try (var entries = Files.list(checkpoints)) {
            return entries
                    .filter(Files::isRegularFile)
                    .map(path -> {
                        try {
                            return CheckpointView.parse(Files.readAllBytes(path));
                        } catch (IOException failure) {
                            throw new AssertionError("Cannot read checkpoint " + path, failure);
                        }
                    })
                    .max(Comparator.comparingLong(CheckpointView::sequence))
                    .orElseThrow(() -> new AssertionError("No checkpoint generation in " + checkpoints));
        }
    }

    private ModulePathProcess.Result run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        try {
            Files.createDirectories(database.getParent());
        } catch (IOException failure) {
            throw new AssertionError("Cannot create the fixture parent directory", failure);
        }
        return IndexEvolutionFixture.run(workspace, database, "scenario=" + scenario);
    }
}
