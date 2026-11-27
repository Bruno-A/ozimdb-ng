package org.ozimdb.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.ozim.db.api.Oid;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.api.schema.UpcasterId;

class SchemaValueImmutabilityAcceptanceTest {

    @Test
    void schemaIdentifiersRejectNullBlankSignedAndOverflowingValues() {
        for (String invalid : new String[] {null, "", " ", "-1", "+1", " 1", "1 ", "1.0", "x",
                "9223372036854775808"}) {
            assertThrows(IllegalArgumentException.class, () -> ClassId.parse(invalid));
            assertThrows(IllegalArgumentException.class, () -> FieldId.parse(invalid));
        }
        assertThrows(IllegalArgumentException.class, () -> ClassId.of(0));
        assertThrows(IllegalArgumentException.class, () -> FieldId.of(-1));
        for (String invalid : new String[] {null, "", " ", "\t\n"}) {
            assertThrows(IllegalArgumentException.class, () -> UpcasterId.of(invalid));
            assertThrows(IllegalArgumentException.class, () -> AdapterId.of(invalid));
        }
        assertEquals("  id  ", AdapterId.of("  id  ").value());
    }

    @Test
    void fieldDescriptorsCopyAndCanonicalizeEnumVocabulary() {
        FieldId fieldId = FieldId.of(7);
        AdapterId adapterId = AdapterId.of("enum-adapter");
        String supplementary = new String(Character.toChars(0x10000));
        List<String> names = new ArrayList<>(List.of(supplementary, "\uE000", "a"));
        FieldDescriptor descriptor = new FieldDescriptor(
                fieldId, "state", SchemaType.SimpleType.ENUM, adapterId, 3, names);
        names.clear();

        assertEquals(List.of("a", "\uE000", supplementary), descriptor.enumNames());
        assertThrows(UnsupportedOperationException.class, () -> descriptor.enumNames().add("b"));
        assertEquals(adapterId, descriptor.adapterId());
        assertEquals(3, descriptor.adapterVersion());
    }

    @Test
    void fieldDescriptorsEnforceAdapterNullVersionAndVocabularyRules() {
        FieldId fieldId = FieldId.of(1);
        assertThrows(IllegalArgumentException.class,
                () -> new FieldDescriptor(fieldId, "x", SchemaType.SimpleType.STRING, null, -1, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new FieldDescriptor(fieldId, "x", SchemaType.SimpleType.STRING, AdapterId.of("a"), 0, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new FieldDescriptor(fieldId, "x", SchemaType.SimpleType.STRING, null, 1, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new FieldDescriptor(fieldId, "x", SchemaType.SimpleType.ENUM, null, 0, null));
        assertThrows(IllegalArgumentException.class,
                () -> new FieldDescriptor(fieldId, "x", SchemaType.SimpleType.ENUM, null, 0, List.of("A", "A")));
        assertThrows(IllegalArgumentException.class,
                () -> new FieldDescriptor(fieldId, "x", SchemaType.SimpleType.ENUM, null, 0, Arrays.asList("A", null)));
        assertThrows(IllegalArgumentException.class,
                () -> new FieldDescriptor(fieldId, "x", SchemaType.SimpleType.ENUM, null, 0, List.of("\uD800")));
        assertThrows(IllegalArgumentException.class,
                () -> new FieldDescriptor(null, "x", SchemaType.SimpleType.STRING, null, 0, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new FieldDescriptor(fieldId, null, SchemaType.SimpleType.STRING, null, 0, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new FieldDescriptor(fieldId, "x", null, null, 0, List.of()));
    }

    @Test
    void schemaDescriptorsCopySortAndRejectDuplicateFields() {
        FieldDescriptor first = field(1, "first");
        FieldDescriptor third = field(3, "third");
        List<FieldDescriptor> source = new ArrayList<>(List.of(third, first));
        SchemaDescriptor descriptor = new SchemaDescriptor(ClassId.of(9), 2, null, null, source);
        source.clear();

        assertEquals(List.of(first, third), descriptor.fields());
        assertThrows(UnsupportedOperationException.class, () -> descriptor.fields().add(first));
        assertThrows(IllegalArgumentException.class,
                () -> new SchemaDescriptor(ClassId.of(9), 2, null, null, List.of(first, first)));
        assertThrows(IllegalArgumentException.class,
                () -> new SchemaDescriptor(ClassId.of(9), 0, null, null, List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new SchemaDescriptor(ClassId.of(9), 1, null, null, null));
    }

    @Test
    void schemaTypeComponentsRejectNullButRemainContextFree() {
        assertThrows(IllegalArgumentException.class, () -> new SchemaType.ReferenceType(null));
        assertThrows(IllegalArgumentException.class, () -> new SchemaType.ArrayType(null));
        assertThrows(IllegalArgumentException.class, () -> new SchemaType.ListType(null));
        assertThrows(IllegalArgumentException.class, () -> new SchemaType.SetType(null));
        assertThrows(IllegalArgumentException.class, () -> new SchemaType.MapType(null, SchemaType.SimpleType.STRING));
        assertThrows(IllegalArgumentException.class, () -> new SchemaType.MapType(SchemaType.SimpleType.STRING, null));
        assertThrows(IllegalArgumentException.class, () -> new SchemaType.OptionalType(null));
    }

    @Test
    void irObjectsCopyAndOrderFieldsByNumericId() {
        FieldId first = FieldId.of(1);
        FieldId tenth = FieldId.of(10);
        Map<FieldId, IRValue> source = new LinkedHashMap<>();
        source.put(tenth, new IRValue.StringValue("ten"));
        source.put(first, IRValue.NullValue.INSTANCE);
        IRObject object = new IRObject(ClassId.of(4), 1, source);
        source.clear();

        assertEquals(List.of(first, tenth), new ArrayList<>(object.fields().keySet()));
        assertEquals(IRValue.NullValue.INSTANCE, object.fields().get(first));
        assertThrows(UnsupportedOperationException.class, () -> object.fields().clear());
        assertThrows(IllegalArgumentException.class, () -> new IRObject(ClassId.of(4), 0, Map.of()));
        assertThrows(IllegalArgumentException.class, () -> new IRObject(ClassId.of(4), 1, null));

        Map<FieldId, IRValue> nullEntry = new HashMap<>();
        nullEntry.put(first, null);
        assertThrows(IllegalArgumentException.class, () -> new IRObject(ClassId.of(4), 1, nullEntry));
        Map<FieldId, IRValue> nullKey = new HashMap<>();
        nullKey.put(null, IRValue.NullValue.INSTANCE);
        assertThrows(IllegalArgumentException.class, () -> new IRObject(ClassId.of(4), 1, nullKey));
    }

    @Test
    void byteBackedValuesCopyInputsAndOutputsAndUseArrayEquality() {
        byte[] source = {1, 2, 3};
        IRValue.BytesValue bytes = new IRValue.BytesValue(source);
        source[0] = 9;
        byte[] exposed = bytes.value();
        exposed[1] = 9;

        assertEquals(new IRValue.BytesValue(new byte[] {1, 2, 3}), bytes);
        assertEquals(new IRValue.BytesValue(new byte[] {1, 2, 3}).hashCode(), bytes.hashCode());
        assertNotSame(bytes.value(), bytes.value());
        assertThrows(IllegalArgumentException.class, () -> new IRValue.BytesValue(null));

        byte[] opaqueSource = {4, 5};
        IRValue.OpaqueValue opaque = new IRValue.OpaqueValue(AdapterId.of("bytes"), 2, opaqueSource);
        opaqueSource[0] = 8;
        byte[] opaqueExposed = opaque.value();
        opaqueExposed[0] = 8;
        assertEquals(new IRValue.OpaqueValue(AdapterId.of("bytes"), 2, new byte[] {4, 5}), opaque);
        assertEquals(
                new IRValue.OpaqueValue(AdapterId.of("bytes"), 2, new byte[] {4, 5}).hashCode(),
                opaque.hashCode());
        assertNotSame(opaque.value(), opaque.value());
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.OpaqueValue(AdapterId.of("bytes"), 0, new byte[0]));
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.OpaqueValue(null, 1, new byte[0]));
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.OpaqueValue(AdapterId.of("bytes"), 1, null));
    }

    @Test
    void collectionValuesAreNullFreeSnapshotsAndAllowLogicalNulls() {
        List<IRValue> listSource = new ArrayList<>(List.of(IRValue.NullValue.INSTANCE, new IRValue.StringValue("x")));
        IRValue.ArrayValue array = new IRValue.ArrayValue(listSource);
        IRValue.ListValue list = new IRValue.ListValue(listSource);
        listSource.clear();
        assertEquals(2, array.values().size());
        assertEquals(IRValue.NullValue.INSTANCE, array.values().get(0));
        assertEquals(array.values(), list.values());
        assertThrows(UnsupportedOperationException.class, () -> array.values().clear());
        assertThrows(UnsupportedOperationException.class, () -> list.values().add(IRValue.NullValue.INSTANCE));
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.ArrayValue(Arrays.asList((IRValue) null)));
        assertThrows(IllegalArgumentException.class, () -> new IRValue.ListValue(null));

        Set<IRValue> setSource = new LinkedHashSet<>(List.of(IRValue.NullValue.INSTANCE, new IRValue.StringValue("x")));
        IRValue.SetValue set = new IRValue.SetValue(setSource);
        setSource.clear();
        assertEquals(2, set.values().size());
        assertThrows(UnsupportedOperationException.class, () -> set.values().clear());
        assertThrows(IllegalArgumentException.class, () -> new IRValue.SetValue(null));

        Map<IRValue, IRValue> mapSource = new LinkedHashMap<>();
        mapSource.put(IRValue.NullValue.INSTANCE, new IRValue.StringValue("null-key"));
        mapSource.put(new IRValue.StringValue("null-value"), IRValue.NullValue.INSTANCE);
        IRValue.MapValue map = new IRValue.MapValue(mapSource);
        mapSource.clear();
        assertEquals(2, map.values().size());
        assertEquals(new IRValue.StringValue("null-key"), map.values().get(IRValue.NullValue.INSTANCE));
        assertThrows(UnsupportedOperationException.class, () -> map.values().clear());

        Map<IRValue, IRValue> nullKey = new HashMap<>();
        nullKey.put(null, IRValue.NullValue.INSTANCE);
        assertThrows(IllegalArgumentException.class, () -> new IRValue.MapValue(nullKey));
        Map<IRValue, IRValue> nullValue = new HashMap<>();
        nullValue.put(IRValue.NullValue.INSTANCE, null);
        assertThrows(IllegalArgumentException.class, () -> new IRValue.MapValue(nullValue));
        assertThrows(IllegalArgumentException.class, () -> new IRValue.MapValue(null));
    }

    @Test
    void optionalUsesTheNullSingletonForEmptyAndRejectsJavaNull() {
        assertEquals(IRValue.NullValue.INSTANCE, new IRValue.NullValue());
        assertEquals(new IRValue.NullValue(), IRValue.NullValue.INSTANCE);
        assertThrows(IllegalArgumentException.class, () -> new IRValue.OptionalValue(null));
        assertEquals(IRValue.NullValue.INSTANCE,
                new IRValue.OptionalValue(IRValue.NullValue.INSTANCE).value());
        assertEquals(new IRValue.StringValue("present"),
                new IRValue.OptionalValue(new IRValue.StringValue("present")).value());
    }

    @Test
    void decimalValuesRequireTheExactNumberImplementation() {
        BigDecimal decimal = new BigDecimal("1.2300");
        BigInteger integer = BigInteger.TEN;
        assertEquals(decimal, new IRValue.DecimalValue(IRValue.DecimalKind.BIG_DECIMAL, decimal).value());
        assertEquals(integer, new IRValue.DecimalValue(IRValue.DecimalKind.BIG_INTEGER, integer).value());
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.DecimalValue(IRValue.DecimalKind.BIG_DECIMAL, integer));
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.DecimalValue(IRValue.DecimalKind.BIG_INTEGER, decimal));
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.DecimalValue(null, decimal));
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.DecimalValue(IRValue.DecimalKind.BIG_DECIMAL, null));
    }

    @Test
    void temporalValuesRequireTheMatchingJavaTimeType() {
        Map<IRValue.TemporalKind, Object> values = Map.ofEntries(
                Map.entry(IRValue.TemporalKind.INSTANT, Instant.EPOCH),
                Map.entry(IRValue.TemporalKind.DURATION, Duration.ofSeconds(1)),
                Map.entry(IRValue.TemporalKind.PERIOD, Period.ofDays(1)),
                Map.entry(IRValue.TemporalKind.LOCAL_DATE, LocalDate.of(2026, 11, 27)),
                Map.entry(IRValue.TemporalKind.LOCAL_DATE_TIME, LocalDateTime.of(2026, 11, 27, 12, 0)),
                Map.entry(IRValue.TemporalKind.LOCAL_TIME, LocalTime.NOON),
                Map.entry(IRValue.TemporalKind.OFFSET_DATE_TIME, OffsetDateTime.parse("2026-11-27T12:00+01:00")),
                Map.entry(IRValue.TemporalKind.OFFSET_TIME, OffsetTime.parse("12:00+01:00")),
                Map.entry(IRValue.TemporalKind.ZONED_DATE_TIME,
                        ZonedDateTime.parse("2026-11-27T12:00+01:00[Europe/Paris]")),
                Map.entry(IRValue.TemporalKind.ZONE_ID, ZoneId.of("Europe/Paris")),
                Map.entry(IRValue.TemporalKind.ZONE_OFFSET, ZoneOffset.ofHours(1)));
        values.forEach((kind, value) -> assertEquals(value, new IRValue.TemporalValue(kind, value).value()));
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.TemporalValue(IRValue.TemporalKind.INSTANT, LocalDate.EPOCH));
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.TemporalValue(IRValue.TemporalKind.DURATION, null));
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.TemporalValue(null, Instant.EPOCH));
    }

    @Test
    void remainingScalarVariantsRejectJavaNull() {
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.IntegralValue(null, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new IRValue.FloatingValue(null, 1.0));
        assertThrows(IllegalArgumentException.class, () -> new IRValue.StringValue(null));
        assertThrows(IllegalArgumentException.class, () -> new IRValue.EnumValue(null));
        assertThrows(IllegalArgumentException.class, () -> new IRValue.UuidValue(null));
        assertThrows(IllegalArgumentException.class, () -> new IRValue.OidReference(null));
        assertEquals(Oid.of(3), new IRValue.OidReference(Oid.of(3)).oid());
        assertEquals(UUID.fromString("123e4567-e89b-12d3-a456-426614174000"),
                new IRValue.UuidValue(UUID.fromString("123e4567-e89b-12d3-a456-426614174000")).value());
    }

    private static FieldDescriptor field(long id, String name) {
        return new FieldDescriptor(FieldId.of(id), name, SchemaType.SimpleType.STRING, null, 0, List.of());
    }
}
