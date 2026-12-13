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
 * Proves the {@code OBJECT_PUT} and {@code OBJECT_DELETE} bodies of the
 * version-1 codec.
 *
 * <p>Object bodies are decoded against their retained descriptor, so the tests
 * cover the descriptor-driven rules as well as the bytes: identity agreement,
 * the exact field set in ascending Field ID order, nullability, width, and enum
 * vocabulary. Values and payloads are pinned as contract literals.</p>
 */
class ObjectPayloadAcceptanceTest {

    private static final String SIMPLE_OBJECT_PAYLOAD = CodecVectors.SIMPLE_OBJECT_PUT;

    private static final String FULL_OBJECT_PAYLOAD = CodecVectors.FULL_OBJECT_PUT;

    private static final String DELETE_PAYLOAD = CodecVectors.OBJECT_DELETE;

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("codec-object", directory);
    }

    @Test
    void objectPutPayloadsPinTheIdentityPrefixThenTheFieldsInOrder() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals(SIMPLE_OBJECT_PAYLOAD, output.property("payload.object.simple"));
            assertEquals(FULL_OBJECT_PAYLOAD, output.property("payload.object.full"));
            assertEquals(CodecVectors.FULL_GRAMMAR_OBJECT_PUT, output.property("payload.object.fullgrammar"));
        });
    }

    @Test
    void theFullGrammarObjectDecodesItsNestedValuesAgainstTheDescriptor() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("5", output.property("decode.object.fullgrammar.oid"));
            assertEquals("9", output.property("decode.object.fullgrammar.classId"));
            assertEquals("4", output.property("decode.object.fullgrammar.fields"));
            assertEquals("1:" + "1101" + "0000000000000000" + "00000000",
                    output.property("decode.object.fullgrammar.field0"));
            assertEquals("2:0a00000002060000000141060000000142",
                    output.property("decode.object.fullgrammar.field1"));
            assertEquals("3:0c00000001050000000473656c660f0000000000000005",
                    output.property("decode.object.fullgrammar.field2"));
            assertEquals(CodecVectors.FULL_GRAMMAR_OBJECT_PUT.substring(CodecVectors.OBJECT_PUT_BODY_OFFSET),
                    output.property("decode.object.fullgrammar.body"));
        });
    }

    @Test
    void objectDeletePayloadCarriesOnlyItsIdentity() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals(DELETE_PAYLOAD, output.property("payload.delete"));
        });
    }

    @Test
    void theSimpleObjectDecodesToItsIdentityAndFields() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("1", output.property("decode.object.simple.oid"));
            assertEquals("3", output.property("decode.object.simple.classId"));
            assertEquals("1", output.property("decode.object.simple.schemaVersion"));
            assertEquals("2", output.property("decode.object.simple.fields"));
            assertEquals("7:050000000178", output.property("decode.object.simple.field0"));
            assertEquals("9:0101", output.property("decode.object.simple.field1"));
        });
    }

    @Test
    void theFullObjectDecodesToItsIdentityAndFields() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("2", output.property("decode.object.full.oid"));
            assertEquals("5", output.property("decode.object.full.classId"));
            assertEquals("2", output.property("decode.object.full.schemaVersion"));
            assertEquals("2", output.property("decode.object.full.fields"));
            assertEquals("11:060000000653494c564552", output.property("decode.object.full.field0"));
            assertEquals("12:040100000004392e3530", output.property("decode.object.full.field1"));
        });
    }

    @Test
    void theDeletePayloadDecodesToItsIdentity() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("1", output.property("decode.delete.oid"));
            assertEquals("3", output.property("decode.delete.classId"));
            assertEquals("1", output.property("decode.delete.schemaVersion"));
        });
    }

    @Test
    void decodingAndReEncodingAnObjectBodyKeepsTheGoldenBytes() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals(CodecVectors.SIMPLE_OBJECT_PUT.substring(CodecVectors.OBJECT_PUT_BODY_OFFSET),
                    output.property("decode.object.simple.body"));
            assertEquals(CodecVectors.FULL_OBJECT_PUT.substring(CodecVectors.OBJECT_PUT_BODY_OFFSET),
                    output.property("decode.object.full.body"));
        });
    }

    @Test
    void malformedObjectPutPayloadsAreRejected() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("INVALID_PAYLOAD_VERSION", output.property("rejectObject.version"));
            assertEquals("RESERVED_BYTES_NONZERO", output.property("rejectObject.reserved"));
            assertEquals("INVALID_IDENTITY", output.property("rejectObject.oid-zero"));
            assertEquals("INVALID_IDENTITY", output.property("rejectObject.class-id-zero"));
            assertEquals("INVALID_IDENTITY", output.property("rejectObject.schema-version-zero"));
            assertEquals("DESCRIPTOR_MISMATCH", output.property("rejectObject.class-id-mismatch"));
            assertEquals("DESCRIPTOR_MISMATCH", output.property("rejectObject.schema-version-mismatch"));
            assertEquals("DESCRIPTOR_MISMATCH", output.property("rejectObject.field-count-mismatch"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("rejectObject.field-count-overflow"));
            assertEquals("DESCRIPTOR_MISMATCH", output.property("rejectObject.field-id-mismatch"));
            assertEquals("NONCANONICAL_ORDER", output.property("rejectObject.unsorted-fields"));
            assertEquals("NONCANONICAL_ORDER", output.property("rejectObject.duplicate-fields"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("rejectObject.wrong-width"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("rejectObject.null-for-primitive"));
            assertEquals("ENUM_NAME_UNKNOWN", output.property("rejectObject.unknown-enum-name"));
            assertEquals("DESCRIPTOR_MISMATCH", output.property("rejectObject.opaque-version-mismatch"));
            assertEquals("TRAILING_BYTES", output.property("rejectObject.trailing"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("rejectObject.truncated"));
        });
    }

    @Test
    void malformedObjectDeletePayloadsAreRejected() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("INVALID_PAYLOAD_VERSION", output.property("rejectDelete.version"));
            assertEquals("INVALID_IDENTITY", output.property("rejectDelete.oid-zero"));
            assertEquals("INVALID_IDENTITY", output.property("rejectDelete.class-id-zero"));
            assertEquals("INVALID_IDENTITY", output.property("rejectDelete.schema-version-zero"));
            assertEquals("TRAILING_BYTES", output.property("rejectDelete.trailing"));
        });
    }

    @Test
    void objectsThatDoNotMatchTheirDescriptorAreRejectedOnEncode() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("DESCRIPTOR_MISMATCH", output.property("encodeReject.object.class-mismatch"));
            assertEquals("DESCRIPTOR_MISMATCH", output.property("encodeReject.object.missing-field"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("encodeReject.object.wrong-type"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("encodeReject.object.null-primitive"));
            assertEquals("ENUM_NAME_UNKNOWN", output.property("encodeReject.object.unknown-enum"));
            assertEquals("DESCRIPTOR_MISMATCH", output.property("encodeReject.object.opaque-version-mismatch"));
            assertEquals("ENUM_NAME_UNKNOWN", output.property("encodeReject.object.nested-enum-unknown"));
        });
    }
}
