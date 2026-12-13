package org.ozim.db.internal.schema.codec;

/**
 * The constructors of the codec's closed failure vocabulary.
 *
 * <p>Keeping every failure construction in one place means the taxonomy has one
 * home: a collaborator names the outcome, and the diagnostic shape cannot drift
 * between the value and payload halves of the codec.</p>
 */
final class CodecFailures {

    private CodecFailures() {
    }

    static SchemaValueCodecException failure(
            SchemaValueCodecFailure failure,
            String message,
            Long offset,
            String expected,
            String actual,
            Throwable cause) {
        return new SchemaValueCodecException(
                failure, message, new SchemaValueCodecDetail(offset, expected, actual), cause);
    }

    static SchemaValueCodecException unknownTag(int tag, String description, Long offset) {
        return failure(
                SchemaValueCodecFailure.UNKNOWN_TAG,
                "Unknown tag 0x" + twoHex(tag) + ": " + description + " is not an accepted version-1 tag",
                offset,
                "an accepted version-1 tag",
                "0x" + twoHex(tag),
                null);
    }

    static SchemaValueCodecException trailingBytes(long offset, String structure) {
        return failure(
                SchemaValueCodecFailure.TRAILING_BYTES,
                "Trailing bytes follow " + structure + "; a typed payload must be consumed exactly",
                offset,
                "the exact payload",
                null,
                null);
    }

    static SchemaValueCodecException lengthOutOfRange(String message, long offset) {
        return failure(
                SchemaValueCodecFailure.LENGTH_OUT_OF_RANGE,
                message,
                offset,
                "a length within the enclosing payload",
                null,
                null);
    }

    static SchemaValueCodecException mismatch(String message, Long offset) {
        return failure(
                SchemaValueCodecFailure.VALUE_TYPE_MISMATCH,
                message,
                offset,
                "a value that matches its SchemaType",
                null,
                null);
    }

    static SchemaValueCodecException invalidWidth(int width, long offset) {
        return failure(
                SchemaValueCodecFailure.INVALID_WIDTH,
                "The width byte is not an accepted integral or floating width",
                offset,
                "1, 2, 4, or 8",
                Integer.toString(width),
                null);
    }

    static SchemaValueCodecException outOfRange(String message, Long offset) {
        return failure(
                SchemaValueCodecFailure.VALUE_OUT_OF_RANGE,
                message,
                offset,
                "a value representable in its declared form",
                null,
                null);
    }

    static SchemaValueCodecException noncanonicalNan(String expected, String actual, long offset) {
        return failure(
                SchemaValueCodecFailure.NONCANONICAL_NAN,
                "A NaN payload is not the canonical positive quiet NaN",
                offset,
                expected,
                actual,
                null);
    }

    static SchemaValueCodecException noncanonicalDecimal(
            String expected, String actual, long offset, Throwable cause) {
        return failure(
                SchemaValueCodecFailure.NONCANONICAL_DECIMAL,
                "Decimal text is not the canonical form of its kind",
                offset,
                expected,
                actual,
                cause);
    }

    static SchemaValueCodecException invalidText(String message, Throwable cause) {
        return failure(
                SchemaValueCodecFailure.INVALID_TEXT,
                message,
                null,
                "strict UTF-8 text without a byte-order mark",
                null,
                cause);
    }

    static SchemaValueCodecException invalidDescriptor(String message, Long offset, Throwable cause) {
        return failure(
                SchemaValueCodecFailure.INVALID_DESCRIPTOR,
                message,
                offset,
                "a valid descriptor body",
                null,
                cause);
    }

    static SchemaValueCodecException invalidIdentity(String label, long offset, String actual) {
        return failure(
                SchemaValueCodecFailure.INVALID_IDENTITY,
                "The " + label + " must be positive and within its representable range",
                offset,
                "a positive " + label,
                actual,
                null);
    }

    static SchemaValueCodecException noncanonicalOrder(String message, long offset) {
        return noncanonicalOrder(message, Long.valueOf(offset));
    }

    static SchemaValueCodecException noncanonicalOrder(String message, Long offset) {
        return failure(
                SchemaValueCodecFailure.NONCANONICAL_ORDER,
                message,
                offset,
                "canonically ordered and unique entries",
                null,
                null);
    }

    static SchemaValueCodecException descriptorMismatch(String message, Long offset) {
        return failure(
                SchemaValueCodecFailure.DESCRIPTOR_MISMATCH,
                message,
                offset,
                "an object that matches its descriptor",
                null,
                null);
    }

    static SchemaValueCodecException enumNameUnknown(String name, Long offset) {
        return failure(
                SchemaValueCodecFailure.ENUM_NAME_UNKNOWN,
                "The enum value is not in the field's vocabulary",
                offset,
                "a declared enum name",
                name,
                null);
    }

    static SchemaValueCodecException tooDeep(Long offset) {
        return failure(
                SchemaValueCodecFailure.NESTING_TOO_DEEP,
                "SchemaType or IRValue recursion exceeds the hard nesting-depth limit of 256",
                offset,
                "a nesting depth of at most 256",
                "a nesting depth above 256",
                null);
    }

    static String twoHex(int value) {
        String digits = Integer.toHexString(value & 0xFF);
        return digits.length() == 1 ? "0" + digits : digits;
    }
}
