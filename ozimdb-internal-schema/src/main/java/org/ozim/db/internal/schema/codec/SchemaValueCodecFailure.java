package org.ozim.db.internal.schema.codec;

/**
 * The closed failure taxonomy of the schema and value codec.
 *
 * <p>Each constant names a definitive outcome. The engine maps a decode failure
 * to {@code CORRUPTION_DETECTED} and an encode failure to the schema or
 * configuration category that produced the value; the codec itself carries no
 * public error code.</p>
 */
public enum SchemaValueCodecFailure {

    /** The four-byte payload prefix is not exactly payload version 1.0. */
    INVALID_PAYLOAD_VERSION,

    /** A reserved field or reserved byte is non-zero. */
    RESERVED_BYTES_NONZERO,

    /** A tag or discriminator outside the version-1 tables was found. */
    UNKNOWN_TAG,

    /** Text is not strict BOM-free UTF-8, or contains an unpaired surrogate. */
    INVALID_TEXT,

    /** An integral or floating width byte is outside its accepted set. */
    INVALID_WIDTH,

    /** A value does not fit the width or canonical form it declares. */
    VALUE_OUT_OF_RANGE,

    /** A NaN payload is not the canonical positive quiet NaN. */
    NONCANONICAL_NAN,

    /** Decimal text is not the canonical plain form of its kind. */
    NONCANONICAL_DECIMAL,

    /** An identity or version is not positive or exceeds its representable range. */
    INVALID_IDENTITY,

    /** A count or length does not fit the payload that declares it. */
    LENGTH_OUT_OF_RANGE,

    /** Bytes remain after a structure that must consume its input exactly. */
    TRAILING_BYTES,

    /** A value tag or body does not match its declared {@code SchemaType}. */
    VALUE_TYPE_MISMATCH,

    /** An enum value names a constant outside the field's vocabulary. */
    ENUM_NAME_UNKNOWN,

    /** Fields, enum names, or entries are unsorted or duplicated. */
    NONCANONICAL_ORDER,

    /** SchemaType or IRValue recursion exceeds the hard nesting-depth limit of 256. */
    NESTING_TOO_DEEP,

    /** A descriptor body violates a descriptor rule. */
    INVALID_DESCRIPTOR,

    /** An object body does not agree with the descriptor it is decoded against. */
    DESCRIPTOR_MISMATCH
}
