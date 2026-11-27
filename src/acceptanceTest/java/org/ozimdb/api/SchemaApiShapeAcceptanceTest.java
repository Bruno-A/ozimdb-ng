package org.ozimdb.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.MigrationPath;
import org.ozim.db.api.schema.SchemaCatalog;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaRegistration;
import org.ozim.db.api.schema.SchemaRegistry;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.api.schema.Transient;
import org.ozim.db.api.schema.Upcaster;

class SchemaApiShapeAcceptanceTest {

    @Test
    void schemaAndIrHierarchiesAreClosedOverTheExactVariants() {
        assertEquals(Set.of(
                SchemaType.PrimitiveType.class,
                SchemaType.BoxedType.class,
                SchemaType.SimpleType.class,
                SchemaType.ReferenceType.class,
                SchemaType.ArrayType.class,
                SchemaType.ListType.class,
                SchemaType.SetType.class,
                SchemaType.MapType.class,
                SchemaType.OptionalType.class), permittedSubclasses(SchemaType.class));

        assertEquals(Set.of(
                IRValue.NullValue.class,
                IRValue.BooleanValue.class,
                IRValue.IntegralValue.class,
                IRValue.FloatingValue.class,
                IRValue.DecimalValue.class,
                IRValue.StringValue.class,
                IRValue.EnumValue.class,
                IRValue.UuidValue.class,
                IRValue.BytesValue.class,
                IRValue.ArrayValue.class,
                IRValue.ListValue.class,
                IRValue.SetValue.class,
                IRValue.MapValue.class,
                IRValue.OptionalValue.class,
                IRValue.TemporalValue.class,
                IRValue.OidReference.class,
                IRValue.OpaqueValue.class), permittedSubclasses(IRValue.class));
        assertTrue(SchemaType.class.isSealed());
        assertTrue(IRValue.class.isSealed());
    }

    @Test
    void durableAndIrRecordsExposeTheExactComponents() {
        assertComponents(SchemaDescriptor.class, Map.of(
                "classId", ClassId.class,
                "schemaVersion", int.class,
                "superclassClassId", ClassId.class,
                "javaBinaryName", String.class,
                "fields", List.class));
        assertComponents(FieldDescriptor.class, Map.of(
                "fieldId", FieldId.class,
                "name", String.class,
                "type", SchemaType.class,
                "adapterId", AdapterId.class,
                "adapterVersion", int.class,
                "enumNames", List.class));
        assertComponents(IRObject.class, Map.of(
                "classId", ClassId.class,
                "schemaVersion", int.class,
                "fields", Map.class));

        assertComponents(IRValue.NullValue.class, Map.of());
        assertComponents(IRValue.BooleanValue.class, Map.of("value", boolean.class));
        assertComponents(IRValue.IntegralValue.class, Map.of(
                "width", IRValue.IntegralWidth.class, "value", long.class));
        assertComponents(IRValue.FloatingValue.class, Map.of(
                "width", IRValue.FloatingWidth.class, "value", double.class));
        assertComponents(IRValue.DecimalValue.class, Map.of(
                "kind", IRValue.DecimalKind.class, "value", Number.class));
        assertComponents(IRValue.StringValue.class, Map.of("value", String.class));
        assertComponents(IRValue.EnumValue.class, Map.of("value", String.class));
        assertComponents(IRValue.UuidValue.class, Map.of("value", java.util.UUID.class));
        assertComponents(IRValue.BytesValue.class, Map.of("value", byte[].class));
        assertComponents(IRValue.ArrayValue.class, Map.of("values", List.class));
        assertComponents(IRValue.ListValue.class, Map.of("values", List.class));
        assertComponents(IRValue.SetValue.class, Map.of("values", Set.class));
        assertComponents(IRValue.MapValue.class, Map.of("values", Map.class));
        assertComponents(IRValue.OptionalValue.class, Map.of("value", IRValue.class));
        assertComponents(IRValue.TemporalValue.class, Map.of(
                "kind", IRValue.TemporalKind.class, "value", Object.class));
        assertComponents(IRValue.OidReference.class, Map.of("oid", org.ozim.db.api.Oid.class));
        assertComponents(IRValue.OpaqueValue.class, Map.of(
                "adapterId", AdapterId.class, "adapterVersion", int.class, "value", byte[].class));

        assertComponents(SchemaType.ReferenceType.class, Map.of("targetClassId", ClassId.class));
        assertComponents(SchemaType.ArrayType.class, Map.of("element", SchemaType.class));
        assertComponents(SchemaType.ListType.class, Map.of("element", SchemaType.class));
        assertComponents(SchemaType.SetType.class, Map.of("element", SchemaType.class));
        assertComponents(SchemaType.MapType.class, Map.of("key", SchemaType.class, "value", SchemaType.class));
        assertComponents(SchemaType.OptionalType.class, Map.of("value", SchemaType.class));
    }

    @Test
    void nestedEnumsRetainTheContractNamesAndOrder() throws ReflectiveOperationException {
        assertEquals(List.of("BOOLEAN", "BYTE", "SHORT", "INT", "LONG", "FLOAT", "DOUBLE", "CHAR"),
                enumNames(SchemaType.PrimitiveType.class));
        assertEquals(List.of("BOOLEAN", "BYTE", "SHORT", "INT", "LONG", "FLOAT", "DOUBLE", "CHARACTER"),
                enumNames(SchemaType.BoxedType.class));
        assertEquals(List.of(
                "STRING", "BIG_DECIMAL", "BIG_INTEGER", "UUID", "BYTE_ARRAY", "ENUM", "OID_REFERENCE",
                "INSTANT", "DURATION", "PERIOD", "LOCAL_DATE", "LOCAL_DATE_TIME", "LOCAL_TIME",
                "OFFSET_DATE_TIME", "OFFSET_TIME", "ZONED_DATE_TIME", "ZONE_ID", "ZONE_OFFSET", "OPAQUE"),
                enumNames(SchemaType.SimpleType.class));
        assertTrue(SchemaType.SimpleType.class.getField("OID_REFERENCE").isAnnotationPresent(Deprecated.class));
        assertEquals(List.of("BYTE", "SHORT", "INT", "LONG", "CHAR"), enumNames(IRValue.IntegralWidth.class));
        assertEquals(List.of("FLOAT", "DOUBLE"), enumNames(IRValue.FloatingWidth.class));
        assertEquals(List.of("BIG_DECIMAL", "BIG_INTEGER"), enumNames(IRValue.DecimalKind.class));
        assertEquals(List.of(
                "INSTANT", "DURATION", "PERIOD", "LOCAL_DATE", "LOCAL_DATE_TIME", "LOCAL_TIME",
                "OFFSET_DATE_TIME", "OFFSET_TIME", "ZONED_DATE_TIME", "ZONE_ID", "ZONE_OFFSET"),
                enumNames(IRValue.TemporalKind.class));
    }

    @Test
    void transientMarkerHasTheRequiredRuntimeTargets() {
        assertTrue(Transient.class.isAnnotationPresent(java.lang.annotation.Documented.class));
        Retention retention = Transient.class.getAnnotation(Retention.class);
        assertNotNull(retention);
        assertEquals(RetentionPolicy.RUNTIME, retention.value());
        assertEquals(Set.of(ElementType.FIELD, ElementType.METHOD, ElementType.RECORD_COMPONENT),
                Arrays.stream(Transient.class.getAnnotation(java.lang.annotation.Target.class).value())
                        .collect(Collectors.toSet()));
    }

    @Test
    void catalogsAndRegistrationResultsHaveNoPublicConstructor() {
        assertEquals(0, SchemaCatalog.class.getConstructors().length);
        assertEquals(0, SchemaRegistration.class.getConstructors().length);
        assertEquals(Set.of("classId", "currentVersion", "descriptor", "classes"),
                publicDeclaredMethodNames(SchemaCatalog.class));
        assertEquals(Set.of("classId", "classes", "bindings"),
                publicDeclaredMethodNames(SchemaRegistration.class));
    }

    @Test
    void builderAndExtensionSignaturesStaySchemaOnly() {
        assertEquals(Set.of(
                "classId", "field", "transientField", "adapter", "rename", "migration", "build"),
                publicDeclaredMethodNames(SchemaDefinition.Builder.class));
        assertEquals(4L, Arrays.stream(SchemaDefinition.Builder.class.getDeclaredMethods())
                .filter(method -> method.getName().equals("field")).count());
        assertEquals(2L, Arrays.stream(SchemaDefinition.Builder.class.getDeclaredMethods())
                .filter(method -> method.getName().equals("transientField")).count());
        assertEquals(2L, Arrays.stream(SchemaDefinition.Builder.class.getDeclaredMethods())
                .filter(method -> method.getName().equals("rename")).count());
        assertEquals(Set.of("step", "build"), publicDeclaredMethodNames(MigrationPath.Builder.class));
        assertEquals(Set.of("bind", "field", "build"), publicDeclaredMethodNames(
                org.ozim.db.api.schema.SchemaBindings.Builder.class));
        assertEquals(Set.of("id", "classId", "fromVersion", "toVersion", "upgrade"),
                publicDeclaredMethodNames(Upcaster.class));
        assertEquals(Set.of("id", "version", "encode", "decode", "schemaType", "enumNames"),
                publicDeclaredMethodNames(TypeAdapter.class));

        Method register = Arrays.stream(SchemaRegistry.class.getDeclaredMethods()).findFirst().orElseThrow();
        assertTrue(register.isVarArgs());
    }

    @Test
    void typeAdapterDefaultsToOpaqueWithAnImmutableEmptyVocabulary() {
        TypeAdapter<String> adapter = new TypeAdapter<>() {
            @Override
            public AdapterId id() {
                return AdapterId.of("shape-adapter");
            }

            @Override
            public int version() {
                return 1;
            }

            @Override
            public IRValue encode(String value) {
                return new IRValue.StringValue(value);
            }

            @Override
            public String decode(IRValue value) {
                return ((IRValue.StringValue) value).value();
            }
        };

        assertEquals(SchemaType.SimpleType.OPAQUE, adapter.schemaType());
        assertEquals(List.of(), adapter.enumNames());
        assertThrows(UnsupportedOperationException.class, () -> adapter.enumNames().add("NAME"));
    }

    private static Set<Class<?>> permittedSubclasses(Class<?> sealedType) {
        return Arrays.stream(sealedType.getPermittedSubclasses()).collect(Collectors.toSet());
    }

    private static void assertComponents(Class<?> recordType, Map<String, Class<?>> expected) {
        assertTrue(recordType.isRecord(), recordType.getName() + " must be a record");
        Map<String, Class<?>> actual = Arrays.stream(recordType.getRecordComponents())
                .collect(Collectors.toMap(component -> component.getName(), component -> component.getType()));
        assertEquals(expected, actual, recordType.getName());
    }

    private static List<String> enumNames(Class<? extends Enum<?>> enumType) {
        return Arrays.stream(enumType.getEnumConstants()).map(Enum::name).toList();
    }

    private static Set<String> publicDeclaredMethodNames(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .map(Method::getName)
                .collect(Collectors.toSet());
    }

}
