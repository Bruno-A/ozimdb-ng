package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the scalar {@code SchemaType} tags of the version-1 codec.
 *
 * <p>The expected values are the contract's own tag table, not the production
 * encoder: tags are pinned as literal bytes and each rejection names the
 * contract rule that classifies the input. The grammar this codec owns is the
 * scalar subset of ticket 12a; the temporal, reference, container, and opaque
 * tags stay with ticket 12 and must be rejected here, not silently accepted.</p>
 */
class SchemaTypeScalarVectorAcceptanceTest {

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("codec-types", directory);
    }

    @Test
    void everyPrimitiveTypeUsesItsContractTag() {
        IntegrityModes.each(result, (mode, output) -> {
            assertVector(output, "type.primitive.boolean", "01");
            assertVector(output, "type.primitive.byte", "02");
            assertVector(output, "type.primitive.short", "03");
            assertVector(output, "type.primitive.int", "04");
            assertVector(output, "type.primitive.long", "05");
            assertVector(output, "type.primitive.float", "06");
            assertVector(output, "type.primitive.double", "07");
            assertVector(output, "type.primitive.char", "08");
        });

    }

    @Test
    void everyBoxedTypeUsesItsContractTag() {
        IntegrityModes.each(result, (mode, output) -> {
            assertVector(output, "type.boxed.boolean", "11");
            assertVector(output, "type.boxed.byte", "12");
            assertVector(output, "type.boxed.short", "13");
            assertVector(output, "type.boxed.int", "14");
            assertVector(output, "type.boxed.long", "15");
            assertVector(output, "type.boxed.float", "16");
            assertVector(output, "type.boxed.double", "17");
            assertVector(output, "type.boxed.character", "18");
        });

    }

    @Test
    void everyScalarSimpleTypeUsesItsContractTag() {
        IntegrityModes.each(result, (mode, output) -> {
            assertVector(output, "type.simple.string", "21");
            assertVector(output, "type.simple.big-decimal", "22");
            assertVector(output, "type.simple.big-integer", "23");
            assertVector(output, "type.simple.uuid", "24");
            assertVector(output, "type.simple.byte-array", "25");
            assertVector(output, "type.simple.enum", "26");
        });

    }

    @Test
    void everyVersionOneTagOutsideTheScalarGrammarIsRejected() {
        IntegrityModes.each(result, (mode, output) -> {
            assertVector(output, "reject.instant", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.duration", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.period", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.local-date", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.local-date-time", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.local-time", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.offset-date-time", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.offset-time", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.zoned-date-time", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.zone-id", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.zone-offset", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.opaque", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.reference", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.array", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.list", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.set", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.optional", "OUTSIDE_SCALAR_GRAMMAR");
            assertVector(output, "reject.map", "OUTSIDE_SCALAR_GRAMMAR");
        });

    }

    @Test
    void reservedAndUnknownTagsAreFatal() {
        IntegrityModes.each(result, (mode, output) -> {
            assertVector(output, "reject.unknown-zero", "UNKNOWN_TAG");
            assertVector(output, "reject.reserved-7f", "UNKNOWN_TAG");
            assertVector(output, "reject.unknown-55", "UNKNOWN_TAG");
        });

    }

    @Test
    void bytesAfterTheTagAreRejected() {
        IntegrityModes.each(result, (mode, output) -> {
            assertVector(output, "reject.trailing", "TRAILING_BYTES");
        });

    }

    private static void assertVector(ModulePathProcess.Result output, String property, String expected) {
        assertEquals(expected, output.property(property), "SchemaType vector " + property);
    }
}
