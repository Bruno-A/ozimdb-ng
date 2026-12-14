package org.ozim.db.internal.schema.runtime;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.UUID;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * Converts scalar leaf values to their intermediate forms during capture.
 *
 * <p>Leaf conversion is fail-closed: a value whose runtime type does not
 * match the declared leaf type fails the capture with
 * {@code FIELD_ACCESS_FAILED} and stages nothing.</p>
 */
final class LeafCapture {

    private LeafCapture() {
    }

    static IRValue toLeafValue(Object value, SchemaType type, FieldDescriptor field, ClassId owner) {
        if (type == SchemaType.PrimitiveType.BOOLEAN || type == SchemaType.BoxedType.BOOLEAN) {
            return new IRValue.BooleanValue(require(value, Boolean.class, field, owner));
        }
        if (type == SchemaType.PrimitiveType.BYTE || type == SchemaType.BoxedType.BYTE) {
            return new IRValue.IntegralValue(
                    IRValue.IntegralWidth.BYTE, require(value, Byte.class, field, owner));
        }
        if (type == SchemaType.PrimitiveType.SHORT || type == SchemaType.BoxedType.SHORT) {
            return new IRValue.IntegralValue(
                    IRValue.IntegralWidth.SHORT, require(value, Short.class, field, owner));
        }
        if (type == SchemaType.PrimitiveType.INT || type == SchemaType.BoxedType.INT) {
            return new IRValue.IntegralValue(
                    IRValue.IntegralWidth.INT, require(value, Integer.class, field, owner));
        }
        if (type == SchemaType.PrimitiveType.LONG || type == SchemaType.BoxedType.LONG) {
            return new IRValue.IntegralValue(
                    IRValue.IntegralWidth.LONG, require(value, Long.class, field, owner));
        }
        if (type == SchemaType.PrimitiveType.FLOAT || type == SchemaType.BoxedType.FLOAT) {
            return new IRValue.FloatingValue(
                    IRValue.FloatingWidth.FLOAT, require(value, Float.class, field, owner));
        }
        if (type == SchemaType.PrimitiveType.DOUBLE || type == SchemaType.BoxedType.DOUBLE) {
            return new IRValue.FloatingValue(
                    IRValue.FloatingWidth.DOUBLE, require(value, Double.class, field, owner));
        }
        if (type == SchemaType.PrimitiveType.CHAR || type == SchemaType.BoxedType.CHARACTER) {
            return new IRValue.IntegralValue(
                    IRValue.IntegralWidth.CHAR, require(value, Character.class, field, owner));
        }
        if (type == SchemaType.SimpleType.STRING) {
            return new IRValue.StringValue(require(value, String.class, field, owner));
        }
        if (type == SchemaType.SimpleType.BIG_DECIMAL) {
            return new IRValue.DecimalValue(
                    IRValue.DecimalKind.BIG_DECIMAL, require(value, BigDecimal.class, field, owner));
        }
        if (type == SchemaType.SimpleType.BIG_INTEGER) {
            return new IRValue.DecimalValue(
                    IRValue.DecimalKind.BIG_INTEGER, require(value, BigInteger.class, field, owner));
        }
        if (type == SchemaType.SimpleType.UUID) {
            return new IRValue.UuidValue(require(value, UUID.class, field, owner));
        }
        if (type == SchemaType.SimpleType.BYTE_ARRAY) {
            return new IRValue.BytesValue(require(value, byte[].class, field, owner));
        }
        if (type == SchemaType.SimpleType.ENUM) {
            if (!(value instanceof Enum<?> enumValue)) {
                throw SchemaRuntime.accessFailed(owner, field, "the value is not an enum constant");
            }
            return new IRValue.EnumValue(enumValue.name());
        }
        if (type instanceof SchemaType.SimpleType simple) {
            IRValue.TemporalKind kind = SchemaTypeResolver.temporalKindOf(simple);
            if (kind != null) {
                return new IRValue.TemporalValue(kind, requireTemporal(value, kind, field, owner));
            }
        }
        throw SchemaRuntime.accessFailed(owner, field, "the declared type " + type + " is not a leaf type");
    }

    static Object requireTemporal(Object value, IRValue.TemporalKind kind, FieldDescriptor field, ClassId owner) {
        return require(value, expectedTemporalClass(kind), field, owner);
    }

    static <T> T require(Object value, Class<T> expected, FieldDescriptor field, ClassId owner) {
        if (!expected.isInstance(value)) {
            throw SchemaRuntime.accessFailed(owner, field,
                    "the value is a " + value.getClass().getTypeName()
                            + " but the descriptor declares " + field.type());
        }
        return expected.cast(value);
    }


    static Class<?> expectedTemporalClass(IRValue.TemporalKind kind) {
        return switch (kind) {
            case INSTANT -> java.time.Instant.class;
            case DURATION -> java.time.Duration.class;
            case PERIOD -> java.time.Period.class;
            case LOCAL_DATE -> java.time.LocalDate.class;
            case LOCAL_DATE_TIME -> java.time.LocalDateTime.class;
            case LOCAL_TIME -> java.time.LocalTime.class;
            case OFFSET_DATE_TIME -> java.time.OffsetDateTime.class;
            case OFFSET_TIME -> java.time.OffsetTime.class;
            case ZONED_DATE_TIME -> java.time.ZonedDateTime.class;
            case ZONE_ID -> java.time.ZoneId.class;
            case ZONE_OFFSET -> java.time.ZoneOffset.class;
        };
    }
}
