package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves full-text probing (ticket 21) through the real engine: the built-in
 * Unicode tokenizer lowercases with {@code Locale.ROOT} and splits on Unicode
 * non-letter/non-number characters, AND/OR term combination and token
 * deduplication follow the query tokens, a registered custom tokenizer probes
 * only its own index while a mismatched tokenizer scans, null and zero-token
 * documents contribute no postings, and adapter-declared {@code STRING} fields
 * are indexable while opaque fields are not.
 */
class FullTextIndexAcceptanceTest {

    @TempDir
    Path workspace;

    @Test
    void fullTextIndexesProbeByMatchingTokenizerWithAndOrAndDeduplication() {
        ModulePathProcess.Result result = run("indexed");
        assertEquals("1", result.property("idx.builtinId"), result.output());
        assertEquals("2", result.property("idx.customId"), result.output());
        assertEquals("3", result.property("idx.titleId"), result.output());
        assertEquals("d1,d2,d3,d6,d7", result.property("ft.builtinJava"), result.output());
        assertEquals("op=fulltext-probe;used=1;fallback=;residual=true", result.property("ft.builtinJavaPlan"), result.output());
        assertEquals("d1,d3", result.property("ft.builtinAnd"), result.output());
        assertEquals("op=fulltext-probe;used=1;fallback=;residual=true", result.property("ft.builtinAndPlan"), result.output());
        assertEquals("d1,d2,d3", result.property("ft.builtinAny"), result.output());
        assertEquals("op=fulltext-probe;used=1;fallback=;residual=true", result.property("ft.builtinAnyPlan"), result.output());
        assertEquals("d6", result.property("ft.builtinSplitTerm"), result.output());
        assertEquals("d1,d2,d3,d6,d7", result.property("ft.builtinDedup"), result.output());
        assertEquals("op=fulltext-probe;used=1;fallback=;residual=true", result.property("ft.builtinDedupPlan"), result.output());
        assertEquals("d7", result.property("ft.builtinAccent"), result.output());
        assertEquals("op=fulltext-probe;used=1;fallback=;residual=true", result.property("ft.builtinAccentPlan"), result.output());
        assertEquals("", result.property("ft.builtinMissing"), result.output());
        assertEquals("op=fulltext-probe;used=1;fallback=;residual=true", result.property("ft.builtinMissingPlan"), result.output());
        assertEquals("d4,d6", result.property("ft.titleJava"), result.output());
        assertEquals("op=fulltext-probe;used=3;fallback=;residual=true", result.property("ft.titleJavaPlan"), result.output());
        assertEquals("d1,d6", result.property("ft.customCap"), result.output());
        assertEquals("op=fulltext-probe;used=2;fallback=;residual=true", result.property("ft.customCapPlan"), result.output());
        assertEquals("d1", result.property("ft.customUpper"), result.output());
        assertEquals("d2,d3,d7", result.property("ft.customLower"), result.output());
        assertEquals("op=fulltext-probe;used=2;fallback=;residual=true", result.property("ft.customLowerPlan"), result.output());
        assertEquals("INVALID_QUERY", result.property("ft.zeroTerm"), result.output());
        assertEquals("INVALID_QUERY", result.property("ft.unregistered"), result.output());
        assertEquals("d2", result.property("ft.andOrdinary"), result.output());
        assertEquals("op=index-intersection;used=1;fallback=no-index;residual=true", result.property("ft.andOrdinaryPlan"), result.output());
        assertEquals("d5", result.property("ft.notJava"), result.output());
        assertEquals("op=scan;used=;fallback=unsupported-predicate;residual=true", result.property("ft.notJavaPlan"), result.output());
        assertEquals("1:FULL_TEXT:unicode;2:FULL_TEXT:case-sensitive;3:FULL_TEXT:unicode", result.property("ft.catalog"), result.output());
        assertEquals("1:FULL_TEXT:unicode;2:FULL_TEXT:case-sensitive;3:FULL_TEXT:unicode", result.property("ft.reopenCatalog"), result.output());
        assertEquals("d1,d2,d3,d6,d7", result.property("ft.reopenJava"), result.output());
        assertEquals("op=fulltext-probe;used=1;fallback=;residual=true", result.property("ft.reopenJavaPlan"), result.output());
    }

    @Test
    void tokenizerMismatchFallsBackToScanWithIdenticalResults() {
        ModulePathProcess.Result result = run("mismatch");
        assertEquals("1", result.property("mm.customId"), result.output());
        assertEquals("d1,d2,d3,d6,d7", result.property("mm.builtinScan"), result.output());
        assertEquals("op=scan;used=;fallback=tokenizer-mismatch;residual=true", result.property("mm.builtinScanPlan"), result.output());
        assertEquals("d1,d6", result.property("mm.customProbe"), result.output());
        assertEquals("op=fulltext-probe;used=1;fallback=;residual=true", result.property("mm.customProbePlan"), result.output());
        assertEquals("d4,d6", result.property("mm.titleScan"), result.output());
        assertEquals("op=scan;used=;fallback=no-index;residual=true", result.property("mm.titleScanPlan"), result.output());
    }

    @Test
    void adapterDeclaredStringIsFullTextIndexableButOpaqueIsNot() {
        ModulePathProcess.Result result = run("adapted");
        assertEquals("1", result.property("ad.indexId"), result.output());
        assertEquals("INVALID_INDEX_DEFINITION", result.property("ad.opaqueIndex"), result.output());
        assertEquals("a1", result.property("ad.java"), result.output());
        assertEquals("op=fulltext-probe;used=1;fallback=;residual=true", result.property("ad.javaPlan"), result.output());
    }

    private ModulePathProcess.Result run(String scenario) {
        Path database = workspace.resolve(scenario).resolve("database");
        try {
            java.nio.file.Files.createDirectories(database.getParent());
        } catch (java.io.IOException failure) {
            throw new AssertionError("Cannot create the fixture parent directory", failure);
        }
        return FullTextIndexFixture.run(workspace, database, "scenario=" + scenario);
    }
}
