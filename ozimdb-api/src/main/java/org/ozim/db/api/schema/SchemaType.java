package org.ozim.db.api.schema;

/**
 * Closed durable type model for persisted schema fields.
 *
 * <p>Component types are immutable and non-null. Contextual rules, such as
 * reference registration and top-level opaque adapter placement, are validated
 * by the schema registration milestone.</p>
 */
public sealed interface SchemaType permits
        SchemaType.PrimitiveType,
        SchemaType.BoxedType,
        SchemaType.SimpleType,
        SchemaType.ReferenceType,
        SchemaType.ArrayType,
        SchemaType.ListType,
        SchemaType.SetType,
        SchemaType.MapType,
        SchemaType.OptionalType {

    enum PrimitiveType implements SchemaType { BOOLEAN, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, CHAR }
    enum BoxedType implements SchemaType { BOOLEAN, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, CHARACTER }
    enum SimpleType implements SchemaType {
        STRING, BIG_DECIMAL, BIG_INTEGER, UUID, BYTE_ARRAY, ENUM,
        @Deprecated OID_REFERENCE,
        INSTANT, DURATION, PERIOD, LOCAL_DATE, LOCAL_DATE_TIME, LOCAL_TIME,
        OFFSET_DATE_TIME, OFFSET_TIME, ZONED_DATE_TIME, ZONE_ID, ZONE_OFFSET, OPAQUE
    }

    record ReferenceType(ClassId targetClassId) implements SchemaType {
        public ReferenceType {
            if (targetClassId == null) {
                throw new IllegalArgumentException("Reference target Class ID cannot be null");
            }
        }
    }

    record ArrayType(SchemaType element) implements SchemaType {
        public ArrayType {
            if (element == null) {
                throw new IllegalArgumentException("Array element type cannot be null");
            }
        }
    }

    record ListType(SchemaType element) implements SchemaType {
        public ListType {
            if (element == null) {
                throw new IllegalArgumentException("List element type cannot be null");
            }
        }
    }

    record SetType(SchemaType element) implements SchemaType {
        public SetType {
            if (element == null) {
                throw new IllegalArgumentException("Set element type cannot be null");
            }
        }
    }

    record MapType(SchemaType key, SchemaType value) implements SchemaType {
        public MapType {
            if (key == null || value == null) {
                throw new IllegalArgumentException("Map key and value types cannot be null");
            }
        }
    }

    record OptionalType(SchemaType value) implements SchemaType {
        public OptionalType {
            if (value == null) {
                throw new IllegalArgumentException("Optional value type cannot be null");
            }
        }
    }
}
