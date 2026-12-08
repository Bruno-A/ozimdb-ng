package org.ozimdb.storage;

/**
 * The golden payload literals of the version-1 scalar codec.
 *
 * <p>Every value comes from the accepted Schema Value Binary Codec contract, not
 * from the production encoder. The acceptance suites share this one catalogue so
 * ticket 12 can assert byte identity against the same literals instead of
 * re-deriving them.</p>
 */
final class CodecVectors {

    /** A descriptor without superclass, Java name, adapter, or vocabulary. */
    static final String SIMPLE_SCHEMA_DEFINE =
            "01000000" // PV1
                    + "0000000000000003" // class ID 3
                    + "00000001" // schema version 1
                    + "0001" // change flags: descriptor present
                    + "0000" // reserved after the flags
                    + "00" // superclass Class ID absent
                    + "00" // Java binary name absent
                    + "00000002" // field count
                    + "0000000000000007" + "00000004" + "6e616d65" + "21" + "00" + "00000000"
                    + "0000000000000009" + "00000006" + "616374697665" + "01" + "00" + "00000000";

    /** A descriptor with superclass, Java name, adapter, and enum vocabulary. */
    static final String FULL_SCHEMA_DEFINE =
            "01000000" // PV1
                    + "0000000000000005" // class ID 5
                    + "00000002" // schema version 2
                    + "0001" // change flags: descriptor present
                    + "0000" // reserved after the flags
                    + "01" + "0000000000000001" // superclass Class ID 1
                    + "01" + "00000013" + "636f6d2e6578616d706c652e4163636f756e74" // Java binary name
                    + "00000002" // field count
                    + "000000000000000b" + "00000004" + "74696572" + "26" + "00"
                    + "00000002" + "00000004" + "474f4c44" + "00000006" + "53494c564552"
                    + "000000000000000c" + "00000005" + "73636f7265" + "22" + "01"
                    + "0000000c" + "646563696d616c2d74657874" + "00000002" + "00000000";

    /** OID 1 of the simple descriptor: a string and a boolean. */
    static final String SIMPLE_OBJECT_PUT =
            "01000000" // PV1
                    + "0000000000000001" // OID 1
                    + "0000000000000003" // Class ID 3
                    + "00000001" // schema version 1
                    + "00000002" // field count
                    + "0000000000000007" + "050000000178" // Field 7: StringValue "x"
                    + "0000000000000009" + "0101"; // Field 9: BooleanValue true

    /** OID 2 of the full descriptor: an enum and a decimal. */
    static final String FULL_OBJECT_PUT =
            "01000000" // PV1
                    + "0000000000000002" // OID 2
                    + "0000000000000005" // Class ID 5
                    + "00000002" // schema version 2
                    + "00000002" // field count
                    + "000000000000000b" + "060000000653494c564552" // Field 11: EnumValue "SILVER"
                    + "000000000000000c" + "040100000004392e3530"; // Field 12: BigDecimal 9.50

    /** The deletion of OID 1 at its last schema version. */
    static final String OBJECT_DELETE =
            "01000000" // PV1
                    + "0000000000000001" // OID 1
                    + "0000000000000003" // Class ID 3
                    + "00000001"; // last schema version 1

    /** Hex length of the PV1, Class ID, and schema-version prefix before a SCHEMA_DEFINE body. */
    static final int SCHEMA_DEFINE_BODY_OFFSET = (4 + 8 + 4) * 2;

    /** Hex length of the PV1, OID, Class ID, schema version, and field-count prefix of an OBJECT_PUT. */
    static final int OBJECT_PUT_BODY_OFFSET = (4 + 8 + 8 + 4 + 4) * 2;

    private CodecVectors() {
    }
}
