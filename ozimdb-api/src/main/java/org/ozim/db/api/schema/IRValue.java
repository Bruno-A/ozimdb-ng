package org.ozim.db.api.schema;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.ozim.db.api.Oid;
import org.ozim.db.api.adapter.AdapterId;

/**
 * Closed immutable value grammar for schema export, migration, and hydration.
 *
 * <p>Java {@code null} is represented by {@link NullValue#INSTANCE}. Collection
 * members and map keys/values therefore contain IR values rather than Java nulls.
 * Byte arrays are copied on input and output and use array-value equality.</p>
 */
public sealed interface IRValue permits
        IRValue.NullValue,
        IRValue.BooleanValue,
        IRValue.IntegralValue,
        IRValue.FloatingValue,
        IRValue.DecimalValue,
        IRValue.StringValue,
        IRValue.EnumValue,
        IRValue.UuidValue,
        IRValue.BytesValue,
        IRValue.ArrayValue,
        IRValue.ListValue,
        IRValue.SetValue,
        IRValue.MapValue,
        IRValue.OptionalValue,
        IRValue.TemporalValue,
        IRValue.OidReference,
        IRValue.OpaqueValue {

    record NullValue() implements IRValue {
        public static final NullValue INSTANCE = new NullValue();
    }

    record BooleanValue(boolean value) implements IRValue {}

    enum IntegralWidth { BYTE, SHORT, INT, LONG, CHAR }
    enum FloatingWidth { FLOAT, DOUBLE }
    enum DecimalKind { BIG_DECIMAL, BIG_INTEGER }
    enum TemporalKind {
        INSTANT, DURATION, PERIOD, LOCAL_DATE, LOCAL_DATE_TIME, LOCAL_TIME,
        OFFSET_DATE_TIME, OFFSET_TIME, ZONED_DATE_TIME, ZONE_ID, ZONE_OFFSET
    }

    record IntegralValue(IntegralWidth width, long value) implements IRValue {
        public IntegralValue {
            if (width == null) {
                throw new IllegalArgumentException("Integral width cannot be null");
            }
        }
    }

    record FloatingValue(FloatingWidth width, double value) implements IRValue {
        public FloatingValue {
            if (width == null) {
                throw new IllegalArgumentException("Floating width cannot be null");
            }
        }
    }

    record DecimalValue(DecimalKind kind, Number value) implements IRValue {
        public DecimalValue {
            if (kind == null) {
                throw new IllegalArgumentException("Decimal kind cannot be null");
            }
            Class<?> expected = kind == DecimalKind.BIG_DECIMAL ? BigDecimal.class : BigInteger.class;
            if (value == null || value.getClass() != expected) {
                throw new IllegalArgumentException(
                        "Decimal value must be exactly " + expected.getSimpleName() + " for " + kind);
            }
        }
    }

    record StringValue(String value) implements IRValue {
        public StringValue {
            if (value == null) {
                throw new IllegalArgumentException("String value cannot be null; use NullValue.INSTANCE");
            }
        }
    }

    record EnumValue(String value) implements IRValue {
        public EnumValue {
            if (value == null) {
                throw new IllegalArgumentException("Enum value cannot be null; use NullValue.INSTANCE");
            }
        }
    }

    record UuidValue(UUID value) implements IRValue {
        public UuidValue {
            if (value == null) {
                throw new IllegalArgumentException("UUID value cannot be null; use NullValue.INSTANCE");
            }
        }
    }

    record BytesValue(byte[] value) implements IRValue {
        public BytesValue {
            value = copyBytes(value);
        }

        @Override
        public byte[] value() {
            return value.clone();
        }

        @Override
        public boolean equals(Object other) {
            return this == other || other instanceof BytesValue bytes && Arrays.equals(value, bytes.value);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(value);
        }

        private static byte[] copyBytes(byte[] source) {
            if (source == null) {
                throw new IllegalArgumentException("Byte value cannot be null; use NullValue.INSTANCE");
            }
            return source.clone();
        }
    }

    record ArrayValue(List<IRValue> values) implements IRValue {
        public ArrayValue {
            values = IRValue.copyList(values, "Array values");
        }
    }

    record ListValue(List<IRValue> values) implements IRValue {
        public ListValue {
            values = IRValue.copyList(values, "List values");
        }
    }

    record SetValue(Set<IRValue> values) implements IRValue {
        public SetValue {
            values = IRValue.copySet(values);
        }
    }

    record MapValue(Map<IRValue, IRValue> values) implements IRValue {
        public MapValue {
            values = IRValue.copyMap(values);
        }
    }

    record OptionalValue(IRValue value) implements IRValue {
        public OptionalValue {
            if (value == null) {
                throw new IllegalArgumentException(
                        "Optional cannot be Java null; use NullValue.INSTANCE for empty");
            }
        }
    }

    record TemporalValue(TemporalKind kind, Object value) implements IRValue {
        public TemporalValue {
            if (kind == null) {
                throw new IllegalArgumentException("Temporal kind cannot be null");
            }
            Class<?> expected = expectedTemporalType(kind);
            if (value == null || !expected.isInstance(value)) {
                throw new IllegalArgumentException(
                        "Temporal value must be a " + expected.getSimpleName() + " for " + kind);
            }
        }

        private static Class<?> expectedTemporalType(TemporalKind kind) {
            return switch (kind) {
                case INSTANT -> Instant.class;
                case DURATION -> Duration.class;
                case PERIOD -> Period.class;
                case LOCAL_DATE -> LocalDate.class;
                case LOCAL_DATE_TIME -> LocalDateTime.class;
                case LOCAL_TIME -> LocalTime.class;
                case OFFSET_DATE_TIME -> OffsetDateTime.class;
                case OFFSET_TIME -> OffsetTime.class;
                case ZONED_DATE_TIME -> ZonedDateTime.class;
                case ZONE_ID -> ZoneId.class;
                case ZONE_OFFSET -> ZoneOffset.class;
            };
        }
    }

    record OidReference(Oid oid) implements IRValue {
        public OidReference {
            if (oid == null) {
                throw new IllegalArgumentException("OID reference cannot be null; use NullValue.INSTANCE");
            }
        }
    }

    record OpaqueValue(AdapterId adapterId, int adapterVersion, byte[] value) implements IRValue {
        public OpaqueValue {
            if (adapterId == null) {
                throw new IllegalArgumentException("Opaque adapter ID cannot be null");
            }
            if (adapterVersion <= 0) {
                throw new IllegalArgumentException("Opaque adapter version must be positive");
            }
            value = copyBytes(value);
        }

        @Override
        public byte[] value() {
            return value.clone();
        }

        @Override
        public boolean equals(Object other) {
            return this == other || other instanceof OpaqueValue opaque
                    && adapterVersion == opaque.adapterVersion
                    && adapterId.equals(opaque.adapterId)
                    && Arrays.equals(value, opaque.value);
        }

        @Override
        public int hashCode() {
            int result = adapterId.hashCode();
            result = 31 * result + adapterVersion;
            return 31 * result + Arrays.hashCode(value);
        }

        private static byte[] copyBytes(byte[] source) {
            if (source == null) {
                throw new IllegalArgumentException("Opaque bytes cannot be null; use NullValue.INSTANCE");
            }
            return source.clone();
        }
    }

    private static List<IRValue> copyList(List<IRValue> source, String label) {
        if (source == null) {
            throw new IllegalArgumentException(label + " cannot be null");
        }
        for (IRValue value : source) {
            if (value == null) {
                throw new IllegalArgumentException(label + " cannot contain Java null; use NullValue.INSTANCE");
            }
        }
        return List.copyOf(source);
    }

    private static Set<IRValue> copySet(Set<IRValue> source) {
        if (source == null) {
            throw new IllegalArgumentException("Set values cannot be null");
        }
        Set<IRValue> copy = new LinkedHashSet<>();
        for (IRValue value : source) {
            if (value == null) {
                throw new IllegalArgumentException("Set values cannot contain Java null; use NullValue.INSTANCE");
            }
            copy.add(value);
        }
        return Collections.unmodifiableSet(copy);
    }

    private static Map<IRValue, IRValue> copyMap(Map<IRValue, IRValue> source) {
        if (source == null) {
            throw new IllegalArgumentException("Map values cannot be null");
        }
        Map<IRValue, IRValue> copy = new LinkedHashMap<>();
        for (Map.Entry<IRValue, IRValue> entry : source.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                throw new IllegalArgumentException(
                        "Map keys and values cannot be Java null; use NullValue.INSTANCE");
            }
            copy.put(entry.getKey(), entry.getValue());
        }
        return Collections.unmodifiableMap(copy);
    }
}
