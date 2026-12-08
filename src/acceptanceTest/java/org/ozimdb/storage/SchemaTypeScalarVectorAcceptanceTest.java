package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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

    private static ModulePathProcess.Result result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModule.run("codec-types", directory);
    }

    @Test
    void everyPrimitiveTypeUsesItsContractTag() {
        assertVector("type.primitive.boolean", "01");
        assertVector("type.primitive.byte", "02");
        assertVector("type.primitive.short", "03");
        assertVector("type.primitive.int", "04");
        assertVector("type.primitive.long", "05");
        assertVector("type.primitive.float", "06");
        assertVector("type.primitive.double", "07");
        assertVector("type.primitive.char", "08");
    }

    @Test
    void everyBoxedTypeUsesItsContractTag() {
        assertVector("type.boxed.boolean", "11");
        assertVector("type.boxed.byte", "12");
        assertVector("type.boxed.short", "13");
        assertVector("type.boxed.int", "14");
        assertVector("type.boxed.long", "15");
        assertVector("type.boxed.float", "16");
        assertVector("type.boxed.double", "17");
        assertVector("type.boxed.character", "18");
    }

    @Test
    void everyScalarSimpleTypeUsesItsContractTag() {
        assertVector("type.simple.string", "21");
        assertVector("type.simple.big-decimal", "22");
        assertVector("type.simple.big-integer", "23");
        assertVector("type.simple.uuid", "24");
        assertVector("type.simple.byte-array", "25");
        assertVector("type.simple.enum", "26");
    }

    @Test
    void everyVersionOneTagOutsideTheScalarGrammarIsRejected() {
        assertVector("reject.instant", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.duration", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.period", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.local-date", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.local-date-time", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.local-time", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.offset-date-time", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.offset-time", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.zoned-date-time", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.zone-id", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.zone-offset", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.opaque", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.reference", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.array", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.list", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.set", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.optional", "OUTSIDE_SCALAR_GRAMMAR");
        assertVector("reject.map", "OUTSIDE_SCALAR_GRAMMAR");
    }

    @Test
    void reservedAndUnknownTagsAreFatal() {
        assertVector("reject.unknown-zero", "UNKNOWN_TAG");
        assertVector("reject.reserved-7f", "UNKNOWN_TAG");
        assertVector("reject.unknown-55", "UNKNOWN_TAG");
    }

    @Test
    void bytesAfterTheTagAreRejected() {
        assertVector("reject.trailing", "TRAILING_BYTES");
    }

    private static void assertVector(String property, String expected) {
        assertEquals(expected, result.property(property), "SchemaType vector " + property);
    }
}
