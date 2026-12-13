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
 * Proves the {@code SchemaType} tags of the version-1 codec.
 *
 * <p>The expected values are the contract's own tag table, not the production
 * encoder: tags are pinned as literal bytes and each rejection names the
 * contract rule that classifies the input. Ticket 12a proved the scalar subset;
 * ticket 12 extends the same catalogue to the temporal, reference, container,
 * and opaque tags without changing a scalar byte, and re-covers the scalar
 * vectors as part of the complete catalogue.</p>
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
    void everyTemporalAndOpaqueSimpleTypeUsesItsContractTag() {
        IntegrityModes.each(result, (mode, output) -> {
            assertVector(output, "type.simple.instant", "27");
            assertVector(output, "type.simple.duration", "28");
            assertVector(output, "type.simple.period", "29");
            assertVector(output, "type.simple.local-date", "2a");
            assertVector(output, "type.simple.local-date-time", "2b");
            assertVector(output, "type.simple.local-time", "2c");
            assertVector(output, "type.simple.offset-date-time", "2d");
            assertVector(output, "type.simple.offset-time", "2e");
            assertVector(output, "type.simple.zoned-date-time", "2f");
            assertVector(output, "type.simple.zone-id", "30");
            assertVector(output, "type.simple.zone-offset", "31");
            assertVector(output, "type.simple.opaque", "32");
        });
    }

    @Test
    void recursiveTypesEncodeTheirTargetAndComponentTypes() {
        IntegrityModes.each(result, (mode, output) -> {
            assertVector(output, "type.reference.target-42", "40000000000000002a");
            assertVector(output, "type.array.int", "5004");
            assertVector(output, "type.array.byte-array", "5025");
            assertVector(output, "type.array.array-byte-array", "505025");
            assertVector(output, "type.list.string", "5121");
            assertVector(output, "type.set.boxed-boolean", "5211");
            assertVector(output, "type.optional.boxed-long", "5315");
            assertVector(output, "type.map.string-int", "542104");
            assertVector(output, "type.map.string-optional-reference", "542153400000000000000007");
            assertVector(output, "type.list.map-enum-reference", "515426400000000000000009");
        });
    }

    @Test
    void everyEncodedTypeReEncodesUnchangedAfterADecode() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals(output.property("type.reference.target-42"),
                    output.property("roundtrip.reference.target-42"));
            assertEquals(output.property("type.map.string-optional-reference"),
                    output.property("roundtrip.map.string-optional-reference"));
            assertEquals(output.property("type.list.map-enum-reference"),
                    output.property("roundtrip.list.map-enum-reference"));
            assertEquals(output.property("type.simple.instant"),
                    output.property("roundtrip.simple.instant"));
        });
    }

    @Test
    void truncatedRecursiveTypesAreRejected() {
        IntegrityModes.each(result, (mode, output) -> {
            assertVector(output, "reject.reference-truncated", "LENGTH_OUT_OF_RANGE");
            assertVector(output, "reject.reference-zero", "INVALID_IDENTITY");
            assertVector(output, "reject.array-missing-element", "LENGTH_OUT_OF_RANGE");
            assertVector(output, "reject.map-missing-value", "LENGTH_OUT_OF_RANGE");
        });
    }

    @Test
    void nestingBeyondTheHardLimitIsRejectedOnEncodeAndDecode() {
        IntegrityModes.each(result, (mode, output) -> {
            assertVector(output, "type.nesting-256.length", "257");
            assertVector(output, "type.nesting-257.encodeReject", "NESTING_TOO_DEEP");
            assertVector(output, "type.nesting-257.decodeReject", "NESTING_TOO_DEEP");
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
