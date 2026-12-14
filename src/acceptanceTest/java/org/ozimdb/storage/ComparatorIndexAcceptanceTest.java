package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves fixed comparators and transactional single-field indexes (ticket 20)
 * through the real engine: every eligible persisted type and its boxed
 * equivalent orders and compares by the fixed table, ineligible types stay
 * equality-only, and index definitions publish atomically with object
 * mutations, survive checkpoint and reopen, and leave no trace when aborted.
 */
class ComparatorIndexAcceptanceTest {

    @TempDir
    Path workspace;

    @Test
    void eligibleTypesCompareByTheFixedPersistedTable() {
        ModulePathProcess.Result result = run("vectors");
        assertEquals("bn,bf,bt", result.property("bool.asc"), result.output());
        assertEquals("bt,bn,bf", result.property("bool.desc"), result.output());
        assertEquals("bn,bf,bt", result.property("bool.boxedAsc"), result.output());
        assertEquals("bt", result.property("bool.eqTrue"), result.output());
        assertEquals("bt", result.property("bool.gtFalse"), result.output());
        assertEquals("lo,zero,hi", result.property("byte.asc"), result.output());
        assertEquals("lo,zero,hi", result.property("byte.boxedAsc"), result.output());
        assertEquals("lo", result.property("byte.eqMin"), result.output());
        assertEquals("hi", result.property("byte.gtZero"), result.output());
        assertEquals("lo,neg,hi", result.property("short.asc"), result.output());
        assertEquals("lo,neg,hi", result.property("short.boxedAsc"), result.output());
        assertEquals("lo,neg", result.property("short.ltZero"), result.output());
        assertEquals("min,neg,zero,max", result.property("int.asc"), result.output());
        assertEquals("min,neg,zero,max", result.property("int.boxedAsc"), result.output());
        assertEquals("max", result.property("int.eqMax"), result.output());
        assertEquals("min,neg", result.property("int.ltZero"), result.output());
        assertEquals("max", result.property("int.geMax"), result.output());
        assertEquals("min,neg,max", result.property("long.asc"), result.output());
        assertEquals("min,neg,max", result.property("long.boxedAsc"), result.output());
        assertEquals("max", result.property("long.gtNeg"), result.output());
        assertEquals("ninf,neg,nzero,pzero,tiny,val,pinf,nan", result.property("float.asc"), result.output());
        assertEquals("nan,pinf,val,tiny,pzero,nzero,neg,ninf", result.property("float.desc"), result.output());
        assertEquals("ninf,neg,nzero,pzero,tiny,val,pinf,nan", result.property("float.boxedAsc"), result.output());
        assertEquals("nan", result.property("float.eqNaN"), result.output());
        assertEquals("pinf,ninf,neg,nzero,pzero,tiny,val", result.property("float.ltNaN"), result.output());
        assertEquals("", result.property("float.gtNaN"), result.output());
        assertEquals("nzero", result.property("float.eqNegZero"), result.output());
        assertEquals("pzero", result.property("float.eqPosZero"), result.output());
        assertEquals("nan,pinf,nzero,pzero,tiny,val", result.property("float.geNegZero"), result.output());
        assertEquals("ninf,neg,nzero", result.property("float.ltPosZero"), result.output());
        assertEquals("ninf,neg,nzero,pzero,tiny,val,pinf,nan", result.property("double.asc"), result.output());
        assertEquals("nan,pinf,val,tiny,pzero,nzero,neg,ninf", result.property("double.desc"), result.output());
        assertEquals("ninf,neg,nzero,pzero,tiny,val,pinf,nan", result.property("double.boxedAsc"), result.output());
        assertEquals("nan", result.property("double.eqNaN"), result.output());
        assertEquals("pinf,ninf,neg,nzero,pzero,tiny,val", result.property("double.ltNaN"), result.output());
        assertEquals("", result.property("double.gtNaN"), result.output());
        assertEquals("nzero", result.property("double.eqNegZero"), result.output());
        assertEquals("pzero", result.property("double.eqPosZero"), result.output());
        assertEquals("lo,mid,edge,hi", result.property("char.asc"), result.output());
        assertEquals("lo,mid,edge,hi", result.property("char.boxedAsc"), result.output());
        assertEquals("lo", result.property("char.eqNul"), result.output());
        assertEquals("hi,edge", result.property("char.gtA"), result.output());
        assertEquals("empty,a,aa,b,fffd,emoji", result.property("text.asc"), result.output());
        assertEquals("emoji,fffd,b,aa,a,empty", result.property("text.desc"), result.output());
        assertEquals("aa", result.property("text.eqAa"), result.output());
        assertEquals("emoji,fffd", result.property("text.gtB"), result.output());
        assertEquals("empty,a,aa", result.property("text.ltB"), result.output());
        assertEquals("emoji", result.property("text.geEmoji"), result.output());
        assertEquals("decneg,dec1a,dec1b,dec2,dec10,dec1000", result.property("dec.asc"), result.output());
        assertEquals("dec1000,dec10,dec2,dec1a,dec1b,decneg", result.property("dec.desc"), result.output());
        assertEquals("dec1a,dec1b", result.property("dec.eqScale"), result.output());
        assertEquals("dec1000", result.property("dec.eqExp"), result.output());
        assertEquals("dec1000,dec2,dec10", result.property("dec.gtScale"), result.output());
        assertEquals("decneg,dec2,dec10,dec1b,dec1a,dec1000", result.property("big.asc"), result.output());
        assertEquals("dec1b", result.property("big.eq5"), result.output());
        assertEquals("lo,hi7,mid8,hiF", result.property("uuid.asc"), result.output());
        assertEquals("hiF,mid8", result.property("uuid.gt7"), result.output());
        assertEquals("lo", result.property("uuid.eqLo"), result.output());
        assertEquals("empty,zero,p1,p10,p12,two,ff", result.property("bytes.asc"), result.output());
        assertEquals("p12", result.property("bytes.eq12"), result.output());
        assertEquals("ff,p12,p10,two", result.property("bytes.gt1"), result.output());
        assertEquals("empty,zero", result.property("bytes.lt1"), result.output());
        assertEquals("apple,mango,zebra", result.property("enum.asc"), result.output());
        assertEquals("zebra,mango", result.property("enum.gtApple"), result.output());
        assertEquals("b,c,a", result.property("temp.instantAsc"), result.output());
        assertEquals("b,c,a", result.property("temp.durationAsc"), result.output());
        assertEquals("a,c,b", result.property("temp.dateAsc"), result.output());
        assertEquals("a,c,b", result.property("temp.dateTimeAsc"), result.output());
        assertEquals("b,a,c", result.property("temp.timeAsc"), result.output());
        assertEquals("a,b,c", result.property("temp.offsetDateTimeAsc"), result.output());
        assertEquals("a,b,c", result.property("temp.offsetTimeAsc"), result.output());
        assertEquals("b,c,a", result.property("temp.zoneOffsetAsc"), result.output());
        assertEquals("a,c", result.property("temp.instantGt"), result.output());
        assertEquals("a", result.property("temp.offsetDateTimeEqInstant"), result.output());
        assertEquals("a", result.property("temp.zoneOffsetEq"), result.output());
        assertEquals("c", result.property("temp.durationEq"), result.output());
        assertEquals("b,c", result.property("temp.offsetTimeGt"), result.output());
        assertEquals("1", result.property("kind.compositeId"), result.output());
        assertEquals("2", result.property("kind.fullTextId"), result.output());
        assertEquals("INVALID_INDEX_DEFINITION", result.property("kind.dupComposite"), result.output());
        assertEquals("INVALID_INDEX_DEFINITION", result.property("kind.badTokenizer"), result.output());
        assertEquals("2", result.property("kind.catalogSize"), result.output());
        assertEquals("COMPOSITE,FULL_TEXT", result.property("kind.catalogKinds"), result.output());
    }

    @Test
    void ineligibleTypesStayEqualityOnlyAcrossRangeSortAndIndex() {
        ModulePathProcess.Result result = run("ineligible");
        assertEquals("r1", result.property("bad.periodEq"), result.output());
        assertEquals("r1", result.property("bad.zonedEq"), result.output());
        assertEquals("r1", result.property("bad.zoneEq"), result.output());
        assertEquals("r1", result.property("bad.opaqueEq"), result.output());
        assertEquals("r1", result.property("bad.arrayEq"), result.output());
        assertEquals("r1", result.property("bad.listEq"), result.output());
        assertEquals("r1", result.property("bad.setEq"), result.output());
        assertEquals("r1", result.property("bad.mapEq"), result.output());
        assertEquals("r1", result.property("bad.optEq"), result.output());
        assertEquals("r2", result.property("bad.optEmptyEq"), result.output());
        assertEquals("r1", result.property("bad.refEq"), result.output());
        assertEquals("AMBIGUOUS_ATTACHMENT", result.property("bad.refDetached"), result.output());
        for (String field : List.of(
                "period", "zoned", "zone", "opaque", "array", "list", "set", "map", "opt", "ref")) {
            assertEquals("INCOMPATIBLE_FIELD_TYPE", result.property("bad." + field + "Range"),
                    field + " range: " + result.output());
            assertEquals("INCOMPATIBLE_FIELD_TYPE", result.property("bad." + field + "Sort"),
                    field + " sort: " + result.output());
            assertEquals("INVALID_INDEX_DEFINITION", result.property("bad." + field + "Index"),
                    field + " index: " + result.output());
        }
        assertEquals("INVALID_INDEX_DEFINITION", result.property("bad.compositeIndex"), result.output());
        assertEquals("0", result.property("bad.catalogAfterRejects"), result.output());
        assertEquals("r3", result.property("bad.txStillUsable"), result.output());
    }

    @Test
    void singleFieldIndexesPublishAtomicallyAndSurviveCheckpoint() throws IOException {
        ModulePathProcess.Result result = run("indexes");
        assertEquals("", result.property("idx.seedCatalog"), result.output());
        assertEquals("a,d", result.property("idx.scanEq"), result.output());
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("idx.scanEqPlan"), result.output());
        assertEquals("b", result.property("idx.scanNullAge"), result.output());
        assertEquals("c", result.property("idx.scanGt"), result.output());
        assertEquals("a,c", result.property("idx.scanAmountEq"), result.output());
        assertEquals("1", result.property("idx.ageIndexId"), result.output());
        assertEquals("a,d,e", result.property("idx.stagedBeforeDefine"), result.output());
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("idx.stagedBeforePlan"), result.output());
        assertEquals("a,d,e", result.property("idx.stagedAfterDefine"), result.output());
        assertEquals("op=index-probe;used=1;fallback=;residual=true", result.property("idx.stagedAfterPlan"), result.output());
        assertEquals("1", result.property("idx.catalogAfterDefine"), result.output());
        assertEquals("a,d,e", result.property("idx.indexEq"), result.output());
        assertEquals("op=index-probe;used=1;fallback=;residual=true", result.property("idx.indexEqPlan"), result.output());
        assertEquals("b", result.property("idx.indexNull"), result.output());
        assertEquals("op=index-probe;used=1;fallback=;residual=true", result.property("idx.indexNullPlan"), result.output());
        assertEquals("a,c,d,e", result.property("idx.indexNotNull"), result.output());
        assertEquals("a,d,e", result.property("idx.indexRange"), result.output());
        assertEquals("op=index-intersection;used=1;fallback=;residual=true", result.property("idx.indexRangePlan"), result.output());
        assertEquals("a,d", result.property("idx.indexResidual"), result.output());
        assertEquals("op=index-intersection;used=1;fallback=no-index;residual=true", result.property("idx.indexResidualPlan"), result.output());
        assertEquals("c", result.property("idx.indexNe"), result.output());
        assertEquals("op=scan;used=;fallback=unsupported-predicate;residual=true", result.property("idx.indexNePlan"), result.output());
        assertEquals("a,d,e", result.property("idx.indexOr"), result.output());
        assertEquals("op=scan;used=;fallback=no-index,incomplete-or;residual=true", result.property("idx.indexOrPlan"), result.output());
        assertEquals("2", result.property("idx.abortedDefineId"), result.output());
        assertEquals("1", result.property("idx.catalogAfterAbort"), result.output());
        assertEquals("", result.property("idx.abortedRowAbsent"), result.output());
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("idx.abortedRowPlan"), result.output());
        assertEquals("2", result.property("idx.nameIndexId"), result.output());
        assertEquals("3", result.property("idx.amountIndexId"), result.output());
        assertEquals("4", result.property("idx.dupAgeIndexId"), result.output());
        assertEquals("1,2,3,4", result.property("idx.catalogDuplicates"), result.output());
        assertEquals("a,c,g", result.property("idx.amountEqScale"), result.output());
        assertEquals("op=index-probe;used=3;fallback=;residual=true", result.property("idx.amountEqPlan"), result.output());
        assertEquals("a,d,e", result.property("idx.dupAgeEq"), result.output());
        assertEquals("op=index-probe;used=1,4;fallback=;residual=true", result.property("idx.dupAgePlan"), result.output());
        assertEquals("a", result.property("idx.nameEq"), result.output());
        assertEquals("op=index-probe;used=2;fallback=;residual=true", result.property("idx.nameEqPlan"), result.output());
        assertEquals("INVALID_INDEX_DEFINITION", result.property("idx.dropUnknown"), result.output());
        assertEquals("INVALID_INDEX_DEFINITION", result.property("idx.defineTags"), result.output());
        assertEquals("5", result.property("idx.netDefineId"), result.output());
        assertEquals("5", result.property("idx.reusedAfterNetId"), result.output());
        assertEquals("1,2,3,4,5", result.property("idx.catalogAfterNetReuse"), result.output());
        assertEquals("1,2,3,4,5", result.property("idx.catalogAfterCheckpoint"), result.output());
        assertEquals("a,d,e", result.property("idx.indexEqAfterCheckpoint"), result.output());
        assertEquals("op=index-probe;used=1,4;fallback=;residual=true", result.property("idx.planAfterCheckpoint"), result.output());
        assertEquals("6", result.property("idx.freshAfterDropId"), result.output());
        assertEquals("1,2,3,4,6", result.property("idx.finalCatalog"), result.output());
        assertEquals("a,c,g", result.property("idx.finalAmountEq"), result.output());
        assertEquals("op=index-probe;used=3,6;fallback=;residual=true", result.property("idx.finalAmountPlan"), result.output());

        CheckpointView checkpoint = latestCheckpoint(workspace.resolve("indexes").resolve("database"));
        assertEquals(5, checkpoint.indexCount(), "the final checkpoint carries every live index definition");
        assertEquals(6, checkpoint.indexHighWater(), "dropped IndexId 5 is never reused");
        assertTrue(
                checkpoint.blocks().stream()
                        .anyMatch(block -> block.type() == 2 && block.payload().length > 0),
                "the final checkpoint carries a non-empty index-definition block");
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
        return ComparatorIndexFixture.run(workspace, database, "scenario=" + scenario);
    }
}
