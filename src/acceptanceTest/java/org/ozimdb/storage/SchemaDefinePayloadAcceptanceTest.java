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
    void theFullGrammarDescriptorPinsRecursiveTypesAdapterAndNestedVocabulary() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals(CodecVectors.FULL_GRAMMAR_SCHEMA_DEFINE, output.property("payload.fullgrammar"));
            assertEquals("9", output.property("decode.fullgrammar.classId"));
            assertEquals("636f6d2e6578616d706c652e4e6f6465", output.property("decode.fullgrammar.javaName"));
            assertEquals("4", output.property("decode.fullgrammar.fields"));
            assertEquals("1:63726561746564:27:-:0:", output.property("decode.fullgrammar.field0"));
            assertEquals("2:74616773:5126:-:0:41,42", output.property("decode.fullgrammar.field1"));
            assertEquals("3:6c696e6b73:5421400000000000000009:-:0:",
                    output.property("decode.fullgrammar.field2"));
            assertEquals("4:746f6b656e:32:62696e2d746f6b656e:3:",
                    output.property("decode.fullgrammar.field3"));
            assertEquals(
                    CodecVectors.FULL_GRAMMAR_SCHEMA_DEFINE.substring(CodecVectors.SCHEMA_DEFINE_BODY_OFFSET),
                    output.property("decode.fullgrammar.body"));
        });
    }

    @Test
    void descriptorsThatViolateTheRecursiveTypeRulesAreRejectedOnEncode() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("INVALID_DESCRIPTOR", output.property("encodeRejectDefine.primitive-component"));
            assertEquals("INVALID_DESCRIPTOR", output.property("encodeRejectDefine.nested-opaque"));
            assertEquals("INVALID_DESCRIPTOR", output.property("encodeRejectDefine.nested-enum-no-vocabulary"));
            assertEquals("INVALID_DESCRIPTOR", output.property("encodeRejectDefine.vocabulary-without-enum"));
            assertEquals("INVALID_DESCRIPTOR", output.property("encodeRejectDefine.opaque-no-adapter"));
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.opaque-no-adapter"));
        });
    }

    @Test
    void bindingAndMigrationPathChangesRideTheSamePayloadGrammar() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals(CodecVectors.BINDING_ONLY_SCHEMA_DEFINE, output.property("payload.bindingonly"));
            assertEquals("false", output.property("decode.bindingonly.descriptor.present"));
            assertEquals("true", output.property("decode.bindingonly.binding.present"));
            assertEquals("3", output.property("decode.bindingonly.binding.classId"));
            assertEquals("1", output.property("decode.bindingonly.binding.targetVersion"));
            assertEquals("636f6d2e6578616d706c652e52656e616d6564",
                    output.property("decode.bindingonly.binding.javaName"));
            assertEquals("0", output.property("decode.bindingonly.paths"));
            assertEquals(CodecVectors.DESCRIPTOR_BINDING_PATHS_SCHEMA_DEFINE,
                    output.property("payload.descriptorbindingpaths"));
            assertEquals("true", output.property("decode.descriptorbindingpaths.descriptor.present"));
            assertEquals("true", output.property("decode.descriptorbindingpaths.binding.present"));
            assertEquals("absent", output.property("decode.descriptorbindingpaths.binding.javaName"));
            assertEquals("2", output.property("decode.descriptorbindingpaths.paths"));
            assertEquals("1->2:", output.property("decode.descriptorbindingpaths.path0"));
            assertEquals("2->4:up-one:2->3,up-two:3->4",
                    output.property("decode.descriptorbindingpaths.path1"));
            assertEquals(
                    CodecVectors.DESCRIPTOR_BINDING_PATHS_SCHEMA_DEFINE.substring(
                            CodecVectors.SCHEMA_DEFINE_BODY_OFFSET),
                    output.property("decode.descriptorbindingpaths.body"));
        });
    }

    @Test
    void checkpointMigrationPathEntriesUseKindThree() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("03" + "0000000000000003" + "00000002" + "00000004" + "00000002"
                            + "00000006" + "75702d6f6e65" + "00000002" + "00000003"
                            + "00000006" + "75702d74776f" + "00000003" + "00000004",
                    output.property("checkpoint.path.entry"));
            assertEquals("true", output.property("checkpoint.path.decoded.present"));
            assertEquals("3", output.property("checkpoint.path.decoded.classId"));
            assertEquals("2", output.property("checkpoint.path.decoded.from"));
            assertEquals("4", output.property("checkpoint.path.decoded.to"));
            assertEquals("2", output.property("checkpoint.path.decoded.steps"));
        });
    }

    @Test
    void pathsThatAreUnsortedOrDisjointAreRejectedOnEncode() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("NONCANONICAL_ORDER", output.property("encodeRejectDefine.paths-unsorted"));
            assertEquals("INVALID_DESCRIPTOR", output.property("encodeRejectDefine.paths-steps-not-adjacent"));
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
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.flags-unknown"));
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.paths-only-anchor"));
            assertEquals("NONCANONICAL_ORDER", output.property("rejectPayload.paths-unsorted"));
            assertEquals("NONCANONICAL_ORDER", output.property("rejectPayload.paths-duplicate"));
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
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.nested-primitive-component"));
            assertEquals("UNKNOWN_TAG", output.property("rejectPayload.unknown-type"));
            assertEquals("INVALID_DESCRIPTOR", output.property("rejectPayload.adapter-presence"));
            assertEquals("INVALID_IDENTITY", output.property("rejectPayload.adapter-version-zero"));
            assertEquals("INVALID_TEXT", output.property("rejectPayload.invalid-text"));
            assertEquals("TRAILING_BYTES", output.property("rejectPayload.trailing"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("rejectPayload.truncated"));
        });
    }
}
