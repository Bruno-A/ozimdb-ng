package org.ozim.db.internal.schema.codec;

import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * The scalar value families of the accepted version-1 tag tables.
 *
 * <p>The family answers two questions the codec asks everywhere: which tag body
 * a value may carry, and which integral width a declared {@code SchemaType}
 * fixes. Keeping both facts on one enum stops the tag table and the value table
 * from drifting apart.</p>
 */
enum ValueFamily {

    BOOLEAN,
    BYTE,
    SHORT,
    INT,
    LONG,
    FLOAT,
    DOUBLE,
    CHAR,
    STRING,
    BIG_DECIMAL,
    BIG_INTEGER,
    UUID,
    BYTE_ARRAY,
    ENUM;

    /**
     * Returns the family of a scalar {@code SchemaType}.
     *
     * @param type the type
     * @return the family, or {@code null} when the type is outside the scalar grammar
     */
    static ValueFamily of(SchemaType type) {
        if (type == SchemaType.PrimitiveType.BOOLEAN || type == SchemaType.BoxedType.BOOLEAN) {
            return BOOLEAN;
        }
        if (type == SchemaType.PrimitiveType.BYTE || type == SchemaType.BoxedType.BYTE) {
            return BYTE;
        }
        if (type == SchemaType.PrimitiveType.SHORT || type == SchemaType.BoxedType.SHORT) {
            return SHORT;
        }
        if (type == SchemaType.PrimitiveType.INT || type == SchemaType.BoxedType.INT) {
            return INT;
        }
        if (type == SchemaType.PrimitiveType.LONG || type == SchemaType.BoxedType.LONG) {
            return LONG;
        }
        if (type == SchemaType.PrimitiveType.FLOAT || type == SchemaType.BoxedType.FLOAT) {
            return FLOAT;
        }
        if (type == SchemaType.PrimitiveType.DOUBLE || type == SchemaType.BoxedType.DOUBLE) {
            return DOUBLE;
        }
        if (type == SchemaType.PrimitiveType.CHAR || type == SchemaType.BoxedType.CHARACTER) {
            return CHAR;
        }
        if (type == SchemaType.SimpleType.STRING) {
            return STRING;
        }
        if (type == SchemaType.SimpleType.BIG_DECIMAL) {
            return BIG_DECIMAL;
        }
        if (type == SchemaType.SimpleType.BIG_INTEGER) {
            return BIG_INTEGER;
        }
        if (type == SchemaType.SimpleType.UUID) {
            return UUID;
        }
        if (type == SchemaType.SimpleType.BYTE_ARRAY) {
            return BYTE_ARRAY;
        }
        if (type == SchemaType.SimpleType.ENUM) {
            return ENUM;
        }
        return null;
    }

    /**
     * Returns the integral width this family fixes.
     *
     * @return the integral width, or {@code null} when the family is not integral
     */
    IRValue.IntegralWidth integralWidth() {
        return switch (this) {
            case BYTE -> IRValue.IntegralWidth.BYTE;
            case SHORT -> IRValue.IntegralWidth.SHORT;
            case INT -> IRValue.IntegralWidth.INT;
            case LONG -> IRValue.IntegralWidth.LONG;
            case CHAR -> IRValue.IntegralWidth.CHAR;
            default -> null;
        };
    }
}
