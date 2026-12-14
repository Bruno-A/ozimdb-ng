package org.ozim.db.internal.engine;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * The fixed persisted equality and ordering semantics of the Index Key Type and Comparator
 * Contract, applied to intermediate values.
 *
 * <p>Comparators are derived from the pinned field's persisted {@link SchemaType}; codec
 * canonical bytes and Java {@code Comparable} implementations are never consulted. Range and
 * sort operations require an ordered-eligible type; every other type keeps exact structural
 * persisted equality.</p>
 */
final class PersistedComparators {

    private PersistedComparators() {
    }

    /** Returns whether the type has a fixed comparator and may be ranged or sorted. */
    static boolean isOrderedEligible(SchemaType type) {
        if (type instanceof SchemaType.PrimitiveType || type instanceof SchemaType.BoxedType) {
            return true;
        }
        if (type instanceof SchemaType.SimpleType simple) {
            return switch (simple) {
                case STRING, BIG_DECIMAL, BIG_INTEGER, UUID, BYTE_ARRAY, ENUM, INSTANT, DURATION,
                        LOCAL_DATE, LOCAL_DATE_TIME, LOCAL_TIME, OFFSET_DATE_TIME, OFFSET_TIME,
                        ZONE_OFFSET -> true;
                default -> false;
            };
        }
        return false;
    }

    /**
     * Compares two non-null persisted values of one ordered-eligible type.
     *
     * @throws IllegalArgumentException when the type is not ordered-eligible or a value does
     *     not have the persisted shape of the type
     */
    static int compare(SchemaType type, IRValue left, IRValue right) {
        Objects.requireNonNull(left, "left value");
        Objects.requireNonNull(right, "right value");
        if (type instanceof SchemaType.PrimitiveType primitive) {
            return comparePrimitive(primitive.name(), left, right);
        }
        if (type instanceof SchemaType.BoxedType boxed) {
            return comparePrimitive(boxed.name(), left, right);
        }
        if (type instanceof SchemaType.SimpleType simple) {
            return switch (simple) {
                case STRING -> compareCodePoints(string(left), string(right));
                case BIG_DECIMAL -> decimal(left).compareTo(decimal(right));
                case BIG_INTEGER -> bigInteger(left).compareTo(bigInteger(right));
                case UUID -> compareUuid(uuid(left), uuid(right));
                case BYTE_ARRAY -> compareUnsignedBytes(bytes(left), bytes(right));
                case ENUM -> compareUnsignedBytes(
                        enumName(left).getBytes(StandardCharsets.UTF_8),
                        enumName(right).getBytes(StandardCharsets.UTF_8));
                case INSTANT -> instant(left).compareTo(instant(right));
                case DURATION -> duration(left).compareTo(duration(right));
                case LOCAL_DATE -> localDate(left).compareTo(localDate(right));
                case LOCAL_DATE_TIME -> localDateTime(left).compareTo(localDateTime(right));
                case LOCAL_TIME -> localTime(left).compareTo(localTime(right));
                case OFFSET_DATE_TIME -> offsetDateTime(left).toInstant()
                        .compareTo(offsetDateTime(right).toInstant());
                case OFFSET_TIME -> compareOffsetTime(offsetTime(left), offsetTime(right));
                case ZONE_OFFSET -> Integer.compare(
                        zoneOffset(left).getTotalSeconds(), zoneOffset(right).getTotalSeconds());
                default -> throw new IllegalArgumentException(
                        "Schema type " + type + " has no ordered comparator");
            };
        }
        throw new IllegalArgumentException("Schema type " + type + " has no ordered comparator");
    }

    /**
     * Returns whether two non-null persisted values are equal under the persisted semantics
     * of their type: comparator equality for ordered types, exact structural equality
     * (canonical intermediate form, scale and signed zero included) for the rest.
     */
    static boolean persistedEquals(SchemaType type, IRValue left, IRValue right) {
        if (isOrderedEligible(type)) {
            return compare(type, left, right) == 0;
        }
        return left.equals(right);
    }

    private static int comparePrimitive(String kind, IRValue left, IRValue right) {
        return switch (kind) {
            case "BOOLEAN" -> Boolean.compare(booleanValue(left), booleanValue(right));
            case "BYTE", "SHORT", "INT", "LONG", "CHAR", "CHARACTER" -> Long.compare(integral(left), integral(right));
            case "FLOAT" -> compareFloating(left, right, true);
            case "DOUBLE" -> compareFloating(left, right, false);
            default -> throw new IllegalArgumentException("Unknown primitive kind " + kind);
        };
    }

    private static int compareFloating(IRValue left, IRValue right, boolean asFloat) {
        IRValue.FloatingValue a = floating(left);
        IRValue.FloatingValue b = floating(right);
        if (asFloat || a.width() == IRValue.FloatingWidth.FLOAT || b.width() == IRValue.FloatingWidth.FLOAT) {
            return Float.compare((float) a.value(), (float) b.value());
        }
        return Double.compare(a.value(), b.value());
    }

    private static int compareCodePoints(String left, String right) {
        int[] a = left.codePoints().toArray();
        int[] b = right.codePoints().toArray();
        int common = Math.min(a.length, b.length);
        for (int index = 0; index < common; index++) {
            int comparison = Integer.compare(a[index], b[index]);
            if (comparison != 0) {
                return comparison;
            }
        }
        return Integer.compare(a.length, b.length);
    }

    private static int compareUuid(UUID left, UUID right) {
        int byMost = Long.compareUnsigned(left.getMostSignificantBits(), right.getMostSignificantBits());
        if (byMost != 0) {
            return byMost;
        }
        return Long.compareUnsigned(left.getLeastSignificantBits(), right.getLeastSignificantBits());
    }

    private static int compareUnsignedBytes(byte[] left, byte[] right) {
        int common = Math.min(left.length, right.length);
        for (int index = 0; index < common; index++) {
            int comparison = Byte.compareUnsigned(left[index], right[index]);
            if (comparison != 0) {
                return comparison;
            }
        }
        return Integer.compare(left.length, right.length);
    }

    private static int compareOffsetTime(OffsetTime left, OffsetTime right) {
        int byTime = left.toLocalTime().compareTo(right.toLocalTime());
        if (byTime != 0) {
            return byTime;
        }
        return Integer.compare(left.getOffset().getTotalSeconds(), right.getOffset().getTotalSeconds());
    }

    private static boolean booleanValue(IRValue value) {
        if (value instanceof IRValue.BooleanValue bool) {
            return bool.value();
        }
        throw shapeMismatch(value, "BOOLEAN");
    }

    private static long integral(IRValue value) {
        if (value instanceof IRValue.IntegralValue integral) {
            return integral.value();
        }
        throw shapeMismatch(value, "integral");
    }

    private static IRValue.FloatingValue floating(IRValue value) {
        if (value instanceof IRValue.FloatingValue floating) {
            return floating;
        }
        throw shapeMismatch(value, "floating");
    }

    private static String string(IRValue value) {
        if (value instanceof IRValue.StringValue string) {
            return string.value();
        }
        throw shapeMismatch(value, "STRING");
    }

    private static BigDecimal decimal(IRValue value) {
        if (value instanceof IRValue.DecimalValue decimal
                && decimal.kind() == IRValue.DecimalKind.BIG_DECIMAL) {
            return (BigDecimal) decimal.value();
        }
        throw shapeMismatch(value, "BIG_DECIMAL");
    }

    private static BigInteger bigInteger(IRValue value) {
        if (value instanceof IRValue.DecimalValue decimal
                && decimal.kind() == IRValue.DecimalKind.BIG_INTEGER) {
            return (BigInteger) decimal.value();
        }
        throw shapeMismatch(value, "BIG_INTEGER");
    }

    private static UUID uuid(IRValue value) {
        if (value instanceof IRValue.UuidValue uuid) {
            return uuid.value();
        }
        throw shapeMismatch(value, "UUID");
    }

    private static byte[] bytes(IRValue value) {
        if (value instanceof IRValue.BytesValue bytes) {
            return bytes.value();
        }
        throw shapeMismatch(value, "BYTE_ARRAY");
    }

    private static String enumName(IRValue value) {
        if (value instanceof IRValue.EnumValue enumValue) {
            return enumValue.value();
        }
        throw shapeMismatch(value, "ENUM");
    }

    private static Instant instant(IRValue value) {
        return temporal(value, Instant.class, "INSTANT");
    }

    private static Duration duration(IRValue value) {
        return temporal(value, Duration.class, "DURATION");
    }

    private static LocalDate localDate(IRValue value) {
        return temporal(value, LocalDate.class, "LOCAL_DATE");
    }

    private static LocalDateTime localDateTime(IRValue value) {
        return temporal(value, LocalDateTime.class, "LOCAL_DATE_TIME");
    }

    private static LocalTime localTime(IRValue value) {
        return temporal(value, LocalTime.class, "LOCAL_TIME");
    }

    private static OffsetDateTime offsetDateTime(IRValue value) {
        return temporal(value, OffsetDateTime.class, "OFFSET_DATE_TIME");
    }

    private static OffsetTime offsetTime(IRValue value) {
        return temporal(value, OffsetTime.class, "OFFSET_TIME");
    }

    private static ZoneOffset zoneOffset(IRValue value) {
        return temporal(value, ZoneOffset.class, "ZONE_OFFSET");
    }

    private static <T> T temporal(IRValue value, Class<T> expected, String kind) {
        if (value instanceof IRValue.TemporalValue temporal && expected.isInstance(temporal.value())) {
            return expected.cast(temporal.value());
        }
        throw shapeMismatch(value, kind);
    }

    private static IllegalArgumentException shapeMismatch(IRValue value, String kind) {
        return new IllegalArgumentException(
                "Persisted value " + Arrays.toString(new Object[] {value}) + " is not a " + kind + " value");
    }
}
