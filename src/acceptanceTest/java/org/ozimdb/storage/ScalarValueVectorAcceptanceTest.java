package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves every scalar {@code IRValue} tag, width, and canonical form of the
 * version-1 codec.
 *
 * <p>Golden bytes come from the contract's tag table and canonical-form table,
 * not from the production encoder. Each vector is pinned three ways: the encoded
 * bytes, the decoded variant and value, and the re-encoded bytes after a decode,
 * so a decoder that accepts the input but reconstructs a different value fails
 * here rather than in ticket 06.</p>
 */
class ScalarValueVectorAcceptanceTest {

    private static final List<Vector> VECTORS = List.of(
            new Vector("null", "00", "null"),
            new Vector("boolean.true", "0101", "boolean:true"),
            new Vector("boolean.false", "0100", "boolean:false"),
            new Vector("integral.byte.min", "020180", "integral:BYTE:-128"),
            new Vector("integral.byte.max", "02017f", "integral:BYTE:127"),
            new Vector("integral.byte.minus-one", "0201ff", "integral:BYTE:-1"),
            new Vector("integral.short.min", "02028000", "integral:SHORT:-32768"),
            new Vector("integral.short.max", "02027fff", "integral:SHORT:32767"),
            new Vector("integral.short.minus-two", "0202fffe", "integral:SHORT:-2"),
            new Vector("integral.int.min", "020480000000", "integral:INT:-2147483648"),
            new Vector("integral.int.max", "02047fffffff", "integral:INT:2147483647"),
            new Vector("integral.int.minus-three", "0204fffffffd", "integral:INT:-3"),
            new Vector("integral.long.min", "02088000000000000000", "integral:LONG:-9223372036854775808"),
            new Vector("integral.long.max", "02087fffffffffffffff", "integral:LONG:9223372036854775807"),
            new Vector("integral.long.minus-four", "0208fffffffffffffffc", "integral:LONG:-4"),
            new Vector("integral.char.letter", "020400000041", "integral:CHAR:65"),
            new Vector("integral.char.emoji", "02040001f600", "integral:CHAR:128512"),
            new Vector("integral.char.max", "02040010ffff", "integral:CHAR:1114111"),
            new Vector("floating.float.one-and-half", "03043fc00000", "floating:FLOAT:3fc00000"),
            new Vector("floating.float.positive-zero", "030400000000", "floating:FLOAT:00000000"),
            new Vector("floating.float.negative-zero", "030480000000", "floating:FLOAT:80000000"),
            new Vector("floating.float.positive-infinity", "03047f800000", "floating:FLOAT:7f800000"),
            new Vector("floating.float.negative-infinity", "0304ff800000", "floating:FLOAT:ff800000"),
            new Vector("floating.float.nan", "03047fc00000", "floating:FLOAT:7fc00000"),
            new Vector("floating.double.one-and-half", "03083ff8000000000000", "floating:DOUBLE:3ff8000000000000"),
            new Vector("floating.double.positive-zero", "03080000000000000000", "floating:DOUBLE:0000000000000000"),
            new Vector("floating.double.negative-zero", "03088000000000000000", "floating:DOUBLE:8000000000000000"),
            new Vector("floating.double.positive-infinity", "03087ff0000000000000", "floating:DOUBLE:7ff0000000000000"),
            new Vector("floating.double.negative-infinity", "0308fff0000000000000", "floating:DOUBLE:fff0000000000000"),
            new Vector("floating.double.nan", "03087ff8000000000000", "floating:DOUBLE:7ff8000000000000"),
            new Vector("floating.double.nan-payload", "03087ff8000000000000", "floating:DOUBLE:7ff8000000000000"),
            new Vector("decimal.big-decimal.one-point-one-zero", "040100000004312e3130", "decimal:BIG_DECIMAL:1.10"),
            new Vector("decimal.big-decimal.zero", "04010000000130", "decimal:BIG_DECIMAL:0"),
            new Vector("decimal.big-decimal.negative-thousandth", "0401000000062d302e303031", "decimal:BIG_DECIMAL:-0.001"),
            new Vector("decimal.big-integer.minus-forty-two", "0402000000032d3432", "decimal:BIG_INTEGER:-42"),
            new Vector("decimal.big-integer.zero", "04020000000130", "decimal:BIG_INTEGER:0"),
            new Vector("string.empty", "0500000000", "string:"),
            new Vector("string.hello-e-acute", "050000000668c3a96c6c6f", "string:68c3a96c6c6f"),
            new Vector("string.emoji", "0500000004f09f9880", "string:f09f9880"),
            new Vector("string.embedded-bom", "050000000561efbbbf62", "string:61efbbbf62"),
            new Vector("enum.green", "0600000005475245454e", "enum:475245454e"),
            new Vector("uuid.sample", "07123e4567e89b12d3a456426614174000", "uuid:123e4567-e89b-12d3-a456-426614174000"),
            new Vector("uuid.zero", "0700000000000000000000000000000000", "uuid:00000000-0000-0000-0000-000000000000"),
            new Vector("bytes.empty", "0800000000", "bytes:"),
            new Vector("bytes.two", "080000000200ff", "bytes:00ff"),
            new Vector("bytes.three", "0800000003010203", "bytes:010203"));

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("codec-values", directory);
    }

    @Test
    void everyScalarValueTagEncodesItsGoldenBytes() {
        IntegrityModes.each(result, (mode, output) -> {
            for (Vector vector : VECTORS) {
                assertEquals(vector.hex(), output.property("value." + vector.key()),
                        "Encoded bytes of " + vector.key());
            }
        });

    }

    @Test
    void everyGoldenVectorDecodesBackToItsValue() {
        IntegrityModes.each(result, (mode, output) -> {
            for (Vector vector : VECTORS) {
                assertEquals(vector.decoded(), output.property("decoded." + vector.key()),
                        "Decoded value of " + vector.key());
            }
        });

    }

    @Test
    void everyGoldenVectorReEncodesUnchanged() {
        IntegrityModes.each(result, (mode, output) -> {
            for (Vector vector : VECTORS) {
                assertEquals(vector.hex(), output.property("roundtrip." + vector.key()),
                        "Re-encoded bytes of " + vector.key());
            }
        });

    }

    @Test
    void valuesThatCannotBeRepresentedInTheirCanonicalFormAreRejectedOnEncode() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("VALUE_OUT_OF_RANGE", output.property("encodeReject.integral.byte.out-of-range"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("encodeReject.integral.short.out-of-range"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("encodeReject.integral.int.out-of-range"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("encodeReject.integral.char.surrogate"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("encodeReject.integral.char.out-of-range"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("encodeReject.floating.float.inexact"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("encodeReject.decimal.big-decimal.negative-scale"));
            assertEquals("INVALID_TEXT", output.property("encodeReject.string.unpaired-surrogate"));
            assertEquals("INVALID_TEXT", output.property("encodeReject.string.bom"));
        });

    }

    @Test
    void everyValueKindOutsideTheScalarGrammarIsRejectedOnEncode() {
        IntegrityModes.each(result, (mode, output) -> {
            for (String key : List.of("array", "list", "set", "map", "optional", "oid-reference", "opaque", "temporal")) {
                assertEquals("OUTSIDE_SCALAR_GRAMMAR", output.property("encodeReject." + key),
                        "Encode rejection of " + key);
            }
        });

    }

    @Test
    void everyValueKindOutsideTheScalarGrammarIsRejectedOnDecode() {
        IntegrityModes.each(result, (mode, output) -> {
            for (String key : List.of(
                    "array", "list", "set", "map", "present-optional", "empty-optional",
                    "oid-reference", "opaque", "temporal")) {
                assertEquals("OUTSIDE_SCALAR_GRAMMAR", output.property("decodeReject." + key),
                        "Decode rejection of " + key);
            }
        });

    }

    @Test
    void malformedScalarValuesAreRejectedOnDecode() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("UNKNOWN_TAG", output.property("decodeReject.unknown-tag-12"));
            assertEquals("UNKNOWN_TAG", output.property("decodeReject.unknown-tag-ff"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("decodeReject.boolean-not-zero-or-one"));
            assertEquals("INVALID_WIDTH", output.property("decodeReject.integral-width-three"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.integral-width-mismatch"));
            assertEquals("INVALID_WIDTH", output.property("decodeReject.floating-width-three"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.floating-width-mismatch"));
            assertEquals("NONCANONICAL_NAN", output.property("decodeReject.nan-payload-float"));
            assertEquals("NONCANONICAL_NAN", output.property("decodeReject.nan-payload-double"));
            assertEquals("NONCANONICAL_NAN", output.property("decodeReject.nan-negative-float"));
            assertEquals("NONCANONICAL_DECIMAL", output.property("decodeReject.decimal-exponent"));
            assertEquals("NONCANONICAL_DECIMAL", output.property("decodeReject.decimal-leading-zero"));
            assertEquals("NONCANONICAL_DECIMAL", output.property("decodeReject.big-integer-leading-zero"));
            assertEquals("NONCANONICAL_DECIMAL", output.property("decodeReject.big-integer-minus-zero"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.decimal-kind-mismatch"));
            assertEquals("UNKNOWN_TAG", output.property("decodeReject.decimal-unknown-kind"));
            assertEquals("NONCANONICAL_DECIMAL", output.property("decodeReject.decimal-invalid-text"));
            assertEquals("INVALID_TEXT", output.property("decodeReject.text-invalid-utf8"));
            assertEquals("INVALID_TEXT", output.property("decodeReject.text-bom"));
            assertEquals("INVALID_TEXT", output.property("decodeReject.text-unpaired-surrogate"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("decodeReject.text-length-beyond-payload"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("decodeReject.text-length-overflow"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("decodeReject.blob-length-overflow"));
            assertEquals("TRAILING_BYTES", output.property("decodeReject.trailing-byte"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.null-for-primitive"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("decodeReject.char-surrogate"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("decodeReject.char-out-of-range"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.string-tag-for-int"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("decodeReject.truncated-integral"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("decodeReject.empty"));
        });

    }

    private record Vector(String key, String hex, String decoded) {
    }
}
