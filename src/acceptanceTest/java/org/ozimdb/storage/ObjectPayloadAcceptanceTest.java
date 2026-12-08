package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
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

    private static ModulePathProcess.Result result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModule.run("codec-object", directory);
    }

    @Test
    void objectPutPayloadsPinTheIdentityPrefixThenTheFieldsInOrder() {
        assertEquals(SIMPLE_OBJECT_PAYLOAD, result.property("payload.object.simple"));
        assertEquals(FULL_OBJECT_PAYLOAD, result.property("payload.object.full"));
    }

    @Test
    void objectDeletePayloadCarriesOnlyItsIdentity() {
        assertEquals(DELETE_PAYLOAD, result.property("payload.delete"));
    }

    @Test
    void theSimpleObjectDecodesToItsIdentityAndFields() {
        assertEquals("1", result.property("decode.object.simple.oid"));
        assertEquals("3", result.property("decode.object.simple.classId"));
        assertEquals("1", result.property("decode.object.simple.schemaVersion"));
        assertEquals("2", result.property("decode.object.simple.fields"));
        assertEquals("7:050000000178", result.property("decode.object.simple.field0"));
        assertEquals("9:0101", result.property("decode.object.simple.field1"));
    }

    @Test
    void theFullObjectDecodesToItsIdentityAndFields() {
        assertEquals("2", result.property("decode.object.full.oid"));
        assertEquals("5", result.property("decode.object.full.classId"));
        assertEquals("2", result.property("decode.object.full.schemaVersion"));
        assertEquals("2", result.property("decode.object.full.fields"));
        assertEquals("11:060000000653494c564552", result.property("decode.object.full.field0"));
        assertEquals("12:040100000004392e3530", result.property("decode.object.full.field1"));
    }

    @Test
    void theDeletePayloadDecodesToItsIdentity() {
        assertEquals("1", result.property("decode.delete.oid"));
        assertEquals("3", result.property("decode.delete.classId"));
        assertEquals("1", result.property("decode.delete.schemaVersion"));
    }

    @Test
    void decodingAndReEncodingAnObjectBodyKeepsTheGoldenBytes() {
        assertEquals(CodecVectors.SIMPLE_OBJECT_PUT.substring(CodecVectors.OBJECT_PUT_BODY_OFFSET),
                result.property("decode.object.simple.body"));
        assertEquals(CodecVectors.FULL_OBJECT_PUT.substring(CodecVectors.OBJECT_PUT_BODY_OFFSET),
                result.property("decode.object.full.body"));
    }

    @Test
    void malformedObjectPutPayloadsAreRejected() {
        assertEquals("INVALID_PAYLOAD_VERSION", result.property("rejectObject.version"));
        assertEquals("RESERVED_BYTES_NONZERO", result.property("rejectObject.reserved"));
        assertEquals("INVALID_IDENTITY", result.property("rejectObject.oid-zero"));
        assertEquals("INVALID_IDENTITY", result.property("rejectObject.class-id-zero"));
        assertEquals("INVALID_IDENTITY", result.property("rejectObject.schema-version-zero"));
        assertEquals("DESCRIPTOR_MISMATCH", result.property("rejectObject.class-id-mismatch"));
        assertEquals("DESCRIPTOR_MISMATCH", result.property("rejectObject.schema-version-mismatch"));
        assertEquals("DESCRIPTOR_MISMATCH", result.property("rejectObject.field-count-mismatch"));
        assertEquals("LENGTH_OUT_OF_RANGE", result.property("rejectObject.field-count-overflow"));
        assertEquals("DESCRIPTOR_MISMATCH", result.property("rejectObject.field-id-mismatch"));
        assertEquals("NONCANONICAL_ORDER", result.property("rejectObject.unsorted-fields"));
        assertEquals("NONCANONICAL_ORDER", result.property("rejectObject.duplicate-fields"));
        assertEquals("VALUE_TYPE_MISMATCH", result.property("rejectObject.wrong-width"));
        assertEquals("VALUE_TYPE_MISMATCH", result.property("rejectObject.null-for-primitive"));
        assertEquals("ENUM_NAME_UNKNOWN", result.property("rejectObject.unknown-enum-name"));
        assertEquals("TRAILING_BYTES", result.property("rejectObject.trailing"));
        assertEquals("LENGTH_OUT_OF_RANGE", result.property("rejectObject.truncated"));
    }

    @Test
    void malformedObjectDeletePayloadsAreRejected() {
        assertEquals("INVALID_PAYLOAD_VERSION", result.property("rejectDelete.version"));
        assertEquals("INVALID_IDENTITY", result.property("rejectDelete.oid-zero"));
        assertEquals("INVALID_IDENTITY", result.property("rejectDelete.class-id-zero"));
        assertEquals("INVALID_IDENTITY", result.property("rejectDelete.schema-version-zero"));
        assertEquals("TRAILING_BYTES", result.property("rejectDelete.trailing"));
    }

    @Test
    void objectsThatDoNotMatchTheirDescriptorAreRejectedOnEncode() {
        assertEquals("DESCRIPTOR_MISMATCH", result.property("encodeReject.object.class-mismatch"));
        assertEquals("DESCRIPTOR_MISMATCH", result.property("encodeReject.object.missing-field"));
        assertEquals("VALUE_TYPE_MISMATCH", result.property("encodeReject.object.wrong-type"));
        assertEquals("VALUE_TYPE_MISMATCH", result.property("encodeReject.object.null-primitive"));
        assertEquals("ENUM_NAME_UNKNOWN", result.property("encodeReject.object.unknown-enum"));
    }
}
