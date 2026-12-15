package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves every {@code IRValue} tag, width, and canonical form of the version-1
 * codec, scalar vectors of ticket 12a re-covered byte-identically alongside the
 * temporal, container, Optional, OID-reference, and opaque grammar of ticket 12.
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
            new Vector("decimal.big-decimal.negative-scale-thousand", "04010000000431452b33", "decimal:BIG_DECIMAL:1E+3"),
            new Vector("decimal.big-decimal.negative-scale-zero", "04010000000430452b33", "decimal:BIG_DECIMAL:0E+3"),
            new Vector("decimal.big-decimal.positive-scale-tiny", "040100000009302e30303030303031", "decimal:BIG_DECIMAL:1E-7"),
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
            assertEquals("INVALID_TEXT", output.property("encodeReject.string.unpaired-surrogate"));
            assertEquals("INVALID_TEXT", output.property("encodeReject.string.bom"));
        });
    }

    @Test
    void everyFullGrammarVectorEncodesItsGoldenBytes() {
        IntegrityModes.each(result, (mode, output) -> {
            for (Vector vector : FULL_VECTORS) {
                assertEquals(vector.hex(), output.property("value." + vector.key()),
                        "Encoded bytes of " + vector.key());
                assertEquals(vector.hex(), output.property("roundtrip." + vector.key()),
                        "Re-encoded bytes of " + vector.key());
            }
        });
    }

    @Test
    void fullGrammarVectorsDecodeToTheirValues() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("temporal:INSTANT:1970-01-01T00:00:00Z", output.property("decoded.temporal.instant.epoch"));
            assertEquals("temporal:LOCAL_DATE:2024-02-29", output.property("decoded.temporal.local-date"));
            assertEquals("temporal:ZONE_OFFSET:-05:00", output.property("decoded.temporal.zone-offset"));
            assertEquals("temporal:ZONE_ID:UTC", output.property("decoded.temporal.zone-id"));
            assertEquals("oid-reference:1", output.property("decoded.oid.reference"));
            assertEquals("opaque:example-tokens:3:cafe", output.property("decoded.opaque.example"));
            assertEquals("optional:empty", output.property("decoded.optional.empty"));
            assertEquals("optional:string:78", output.property("decoded.optional.present-string"));
            assertEquals("set:{integral:INT:1,integral:INT:2}", output.property("decoded.set.int"));
            assertEquals("map:{string:61=integral:INT:1,string:62=integral:INT:2}",
                    output.property("decoded.map.string-int"));
        });
    }

    @Test
    void nonScalarTagsAgainstScalarTypesAreTypeMismatchesOnDecode() {
        IntegrityModes.each(result, (mode, output) -> {
            for (String key : List.of(
                    "array", "list", "set", "map", "present-optional", "empty-optional",
                    "oid-reference", "opaque", "temporal")) {
                assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject." + key),
                        "Decode rejection of " + key);
            }
        });
    }

    @Test
    void malformedFullGrammarValuesAreRejectedOnDecode() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.array-for-list"));
            assertEquals("LENGTH_OUT_OF_RANGE", output.property("decodeReject.array-count-overflow"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.array-null-primitive-element"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.array-element-tag-mismatch"));
            assertEquals("TRAILING_BYTES", output.property("decodeReject.array-trailing"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.present-optional-null"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.empty-optional-for-string"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.oid-for-int"));
            assertEquals("INVALID_IDENTITY", output.property("decodeReject.oid-zero"));
            assertEquals("NONCANONICAL_ORDER", output.property("decodeReject.set-unsorted"));
            assertEquals("NONCANONICAL_ORDER", output.property("decodeReject.set-duplicate"));
            assertEquals("NONCANONICAL_ORDER", output.property("decodeReject.map-unsorted"));
            assertEquals("NONCANONICAL_ORDER", output.property("decodeReject.map-duplicate-key"));
            assertEquals("UNKNOWN_TAG", output.property("decodeReject.temporal-unknown-kind"));
            assertEquals("VALUE_TYPE_MISMATCH", output.property("decodeReject.temporal-kind-mismatch"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("decodeReject.instant-nano-overflow"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("decodeReject.local-date-february-30"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("decodeReject.local-time-hour-24"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("decodeReject.offset-overflow"));
            assertEquals("VALUE_OUT_OF_RANGE", output.property("decodeReject.zone-id-unknown"));
            assertEquals("INVALID_IDENTITY", output.property("decodeReject.opaque-version-zero"));
            assertEquals("INVALID_IDENTITY", output.property("decodeReject.opaque-blank-id"));
            assertEquals("NESTING_TOO_DEEP", output.property("decodeReject.deep-nesting"));
            assertEquals("NESTING_TOO_DEEP", output.property("encodeReject.deep-nesting"));
        });
    }

    @Test
    void setCanonicalOrderingIsEncodedByteOrderNotNumericOrder() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("0b" + "00000002" + "02017f" + "02028000", output.property("order.set.bytes"),
                    "The BYTE width sorts before SHORT by encoded bytes, against numeric order");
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
            assertEquals("NONCANONICAL_DECIMAL", output.property("decodeReject.decimal-exponent-noncanonical"));
            assertEquals("NONCANONICAL_DECIMAL", output.property("decodeReject.decimal-exponent-missing-plus"));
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

    private static final List<Vector> FULL_VECTORS = List.of(
            new Vector("temporal.instant.epoch",
                    "1101" + "0000000000000000" + "00000000", ""),
            new Vector("temporal.instant.sample",
                    "1101" + "0000000000000001" + "00000001", ""),
            new Vector("temporal.duration.minus-half-second",
                    "1102" + "ffffffffffffffff" + "1dcd6500", ""),
            new Vector("temporal.period.sample",
                    "1103" + "00000001" + "fffffffe" + "0000001e", ""),
            new Vector("temporal.local-date",
                    "1104" + "000007e8" + "02" + "1d", ""),
            new Vector("temporal.local-time",
                    "1106" + "17" + "3b" + "3a" + "075bcd15", ""),
            new Vector("temporal.local-date-time",
                    "1105" + "000007e8" + "02" + "1d" + "17" + "3b" + "3a" + "075bcd15", ""),
            new Vector("temporal.zone-offset", "110b" + "ffffb9b0", ""),
            new Vector("temporal.offset-time",
                    "1108" + "0c" + "00" + "00" + "00000000" + "00001c20", ""),
            new Vector("temporal.zone-id", "110a" + "00000003" + "555443", ""),
            new Vector("temporal.zoned-date-time",
                    "1109" + "000007e8" + "01" + "01" + "0c" + "00" + "00" + "00000000"
                            + "00000e10" + "0000000c" + "4575726f70652f5061726973", ""),
            new Vector("array.int",
                    "09" + "00000002" + "020400000001" + "0204fffffffe", ""),
            new Vector("array.byte-array",
                    "09" + "00000001" + "08" + "00000002" + "00ff", ""),
            new Vector("array.null-boxed-element",
                    "09" + "00000002" + "00" + "020400000005", ""),
            new Vector("list.string",
                    "0a" + "00000002" + "050000000161" + "050000000162", ""),
            new Vector("set.int",
                    "0b" + "00000002" + "020400000001" + "020400000002", ""),
            new Vector("map.string-int",
                    "0c" + "00000002" + "050000000161" + "020400000001"
                            + "050000000162" + "020400000002", ""),
            new Vector("map.null-value",
                    "0c" + "00000001" + "050000000161" + "00", ""),
            new Vector("optional.present-string", "0d" + "050000000178", ""),
            new Vector("optional.empty", "0e", ""),
            new Vector("optional.null", "00", ""),
            new Vector("oid.reference", "0f" + "0000000000000001", ""),
            new Vector("opaque.example",
                    "10" + "0000000e" + "6578616d706c652d746f6b656e73" + "00000003"
                            + "00000002" + "cafe", ""),
            new Vector("nested.array-list-optional",
                    "09" + "00000002" + "0a" + "00000002" + "0d" + "020400000007" + "0e"
                            + "0a" + "00000000", ""));

    private record Vector(String key, String hex, String decoded) {
    }
}
