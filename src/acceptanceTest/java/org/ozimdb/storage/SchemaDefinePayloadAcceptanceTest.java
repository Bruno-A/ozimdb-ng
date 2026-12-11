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
 * Proves the {@code SCHEMA_DEFINE} body of the version-1 codec.
 *
 * <p>The payload is pinned as literal bytes: the four-byte {@code PV1} prefix,
 * the Class ID and schema version the mutation log frames, the change flags and
 * reserved word, and the descriptor body in canonical Field ID order. Decoding
 * that payload and re-encoding the body must reproduce the golden bytes
 * unchanged, and every malformed descriptor rule names its contract failure.</p>
 */
class SchemaDefinePayloadAcceptanceTest {

    private static final String SIMPLE_PAYLOAD = CodecVectors.SIMPLE_SCHEMA_DEFINE;

    private static final String FULL_PAYLOAD = CodecVectors.FULL_SCHEMA_DEFINE;

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("codec-schema-define", directory);
    }

    @Test
    void theSimpleDescriptorPayloadPinsEveryIdentityAndFieldByte() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals(SIMPLE_PAYLOAD, output.property("payload.simple"));
        });

    }

    @Test
    void theFullDescriptorPayloadPinsSuperclassJavaNameAdapterAndVocabulary() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals(FULL_PAYLOAD, output.property("payload.full"));
        });

    }

    @Test
    void theSimpleDescriptorDecodesToItsIdentityAndFields() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("3", output.property("decode.simple.classId"));
            assertEquals("1", output.property("decode.simple.schemaVersion"));
            assertEquals("absent", output.property("decode.simple.superclass"));
            assertEquals("absent", output.property("decode.simple.javaName"));
            assertEquals("2", output.property("decode.simple.fields"));
            assertEquals("7:6e616d65:21:-:0:", output.property("decode.simple.field0"));
            assertEquals("9:616374697665:01:-:0:", output.property("decode.simple.field1"));
        });

    }

    @Test
    void theFullDescriptorDecodesToItsIdentityAndFields() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("5", output.property("decode.full.classId"));
            assertEquals("2", output.property("decode.full.schemaVersion"));
            assertEquals("1", output.property("decode.full.superclass"));
            assertEquals("636f6d2e6578616d706c652e4163636f756e74", output.property("decode.full.javaName"));
            assertEquals("2", output.property("decode.full.fields"));
            assertEquals("11:74696572:26:-:0:474f4c44,53494c564552", output.property("decode.full.field0"));
            assertEquals("12:73636f7265:22:646563696d616c2d74657874:2:", output.property("decode.full.field1"));
        });

    }

    @Test
    void decodingAndReEncodingTheBodyKeepsTheGoldenBytes() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals(CodecVectors.SIMPLE_SCHEMA_DEFINE.substring(CodecVectors.SCHEMA_DEFINE_BODY_OFFSET),
                    output.property("decode.simple.body"));
            assertEquals(CodecVectors.FULL_SCHEMA_DEFINE.substring(CodecVectors.SCHEMA_DEFINE_BODY_OFFSET),
                    output.property("decode.full.body"));
        });

    }

    @Test
    void malformedDescriptorPayloadsAreRejected() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("INVALID_PAYLOAD_VERSION", output.property("rejectPayload.version"));
            assertEquals("RESERVED_BYTES_NONZERO", output.property("rejectPayload.reserved"));
            assertEquals("INVALID_IDENTITY", output.property("rejectPayload.class-id"));
            assertEquals("INVALID_IDENTITY", output.property("rejectPayload.schema-version"));
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.flags-zero"));
            assertEquals("OUTSIDE_SCALAR_GRAMMAR", output.property("rejectPayload.flags-binding"));
            assertEquals("OUTSIDE_SCALAR_GRAMMAR", output.property("rejectPayload.flags-migration"));
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.flags-unknown"));
            assertEquals("RESERVED_BYTES_NONZERO", output.property("rejectPayload.flags-reserved"));
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.superclass-presence"));
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.java-name-presence"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("rejectPayload.field-count"));
            assertEquals("NONCANONICAL_ORDER", output.property("rejectPayload.unsorted-fields"));
            assertEquals("NONCANONICAL_ORDER", output.property("rejectPayload.duplicate-fields"));
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.enum-without-vocabulary"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("rejectPayload.enum-count"));
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.vocabulary-without-enum"));
            assertEquals("NONCANONICAL_ORDER", output.property("rejectPayload.unsorted-enum-names"));
            assertEquals("NONCANONICAL_ORDER", output.property("rejectPayload.duplicate-enum-names"));
            assertEquals("OUTSIDE_SCALAR_GRAMMAR", output.property("rejectPayload.non-scalar-type"));
            assertEquals("UNKNOWN_TAG", output.property("rejectPayload.unknown-type"));
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.adapter-presence"));
            assertEquals("INVALID_IDENTITY", output.property("rejectPayload.adapter-version-zero"));
            assertEquals("INVALID_TEXT", output.property("rejectPayload.invalid-text"));
            assertEquals("TRAILING_BYTES", output.property("rejectPayload.trailing"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("rejectPayload.truncated"));
        });

    }
}
