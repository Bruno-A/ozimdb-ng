package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * Resolves a declared Java field type to its recursive durable
 * {@code SchemaType}.
 *
 * <p>Resolution is static: it reads generic signatures and class shapes
 * without constructing instances or executing adapters. A managed class
 * resolves to a {@link SchemaType.ReferenceType} against the registration
 * catalog; a field carrying enum leaves from two different enum classes is
 * rejected because one field carries exactly one shared vocabulary. Raw
 * collections, wildcards, type variables, and interface or abstract
 * reference declarations fail closed.</p>
 */
final class SchemaTypeResolver {

    /** Resolves a managed Java class to its stable Class ID during registration. */
    interface ClassIdLookup {
        /**
         * Returns the Class ID of one class, or {@code null} when unregistered.
         *
         * @param type the Java class
         * @return its Class ID, or {@code null}
         */
        ClassId classIdOf(Class<?> type);
    }

    /** One resolved field type with its shared enum vocabulary. */
    record Resolved(SchemaType type, List<String> enumNames) {
    }

    /** The validated static adapter contract of one field. */
    record AdapterContract(SchemaType declaredType, List<String> enumNames, AdapterId adapterId, int adapterVersion) {
    }

    private final ClassIdLookup lookup;
    private final ClassId ownerClassId;
    private final FieldId fieldId;
    private final Set<Class<?>> enumClasses = new LinkedHashSet<>();

    private SchemaTypeResolver(ClassIdLookup lookup, ClassId ownerClassId, FieldId fieldId) {
        this.lookup = lookup;
        this.ownerClassId = ownerClassId;
        this.fieldId = fieldId;
    }

    static Resolved resolve(Type javaType, ClassIdLookup lookup, ClassId ownerClassId, FieldId fieldId) {
        SchemaTypeResolver resolver = new SchemaTypeResolver(lookup, ownerClassId, fieldId);
        SchemaType type = resolver.resolveType(javaType);
        if (resolver.enumClasses.size() > 1) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "The field carries enum leaves from two different enum types "
                            + resolver.enumClasses + "; one field carries one shared enum vocabulary");
        }
        List<String> enumNames = List.of();
        if (resolver.enumClasses.size() == 1) {
            Class<?> enumClass = resolver.enumClasses.iterator().next();
            List<String> names = new ArrayList<>();
            for (Object constant : enumClass.getEnumConstants()) {
                names.add(((Enum<?>) constant).name());
            }
            enumNames = names;
        }
        return new Resolved(type, enumNames);
    }

    static AdapterContract validateAdapter(
            TypeAdapter<?> adapter, ClassId ownerClassId, FieldId fieldId) {
        AdapterId adapterId;
        int version;
        SchemaType declared;
        List<String> enumNames;
        try {
            adapterId = adapter.id();
            version = adapter.version();
            declared = adapter.schemaType();
            enumNames = adapter.enumNames();
        } catch (RuntimeException exception) {
            throw new SchemaException(
                    ErrorCode.INVALID_SCHEMA_DEFINITION,
                    SchemaRuntime.REGISTER,
                    new SchemaException.Context(null, ownerClassId, fieldId),
                    "The adapter's static declarations could not be read: " + exception.getMessage(),
                    exception);
        }
        if (adapterId == null) {
            throw invalidDefinition(ownerClassId, fieldId, "An adapter declares no Adapter ID");
        }
        if (version <= 0) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "Adapter " + adapterId.value() + " declares a non-positive version " + version);
        }
        if (declared == null) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "Adapter " + adapterId.value() + " declares no SchemaType");
        }
        if (enumNames == null) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "Adapter " + adapterId.value() + " declares no enum vocabulary");
        }
        if (containsReference(declared)) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "Adapter " + adapterId.value() + " declares a reference type; "
                            + "declared adapter types must be non-reference");
        }
        if (containsSimple(declared, SchemaType.SimpleType.OID_REFERENCE)) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "Adapter " + adapterId.value() + " declares the deprecated targetless "
                            + "OID-reference token, which durable descriptors never emit");
        }
        if (containsPrimitiveComponent(declared)) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "Adapter " + adapterId.value() + " declares a primitive collection component; "
                            + "List, Set, Map, and Optional components use wrapper or reference types");
        }
        if (containsNestedOpaque(declared, true)) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "Adapter " + adapterId.value() + " declares nested opaque leaves; "
                            + "OPAQUE is a top-level declared type only");
        }
        if (containsEnumLeaf(declared) != !enumNames.isEmpty()) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "Adapter " + adapterId.value() + " must declare one enum vocabulary exactly "
                            + "when its declared type contains an enum leaf");
        }
        return new AdapterContract(declared, List.copyOf(enumNames), adapterId, version);
    }

    static boolean containsEnumLeaf(SchemaType type) {
        if (type == SchemaType.SimpleType.ENUM) {
            return true;
        }
        if (type instanceof SchemaType.ArrayType array) {
            return containsEnumLeaf(array.element());
        }
        if (type instanceof SchemaType.ListType list) {
            return containsEnumLeaf(list.element());
        }
        if (type instanceof SchemaType.SetType set) {
            return containsEnumLeaf(set.element());
        }
        if (type instanceof SchemaType.MapType map) {
            return containsEnumLeaf(map.key()) || containsEnumLeaf(map.value());
        }
        if (type instanceof SchemaType.OptionalType optional) {
            return containsEnumLeaf(optional.value());
        }
        return false;
    }

    static boolean containsReference(SchemaType type) {
        if (type instanceof SchemaType.ReferenceType) {
            return true;
        }
        if (type instanceof SchemaType.ArrayType array) {
            return containsReference(array.element());
        }
        if (type instanceof SchemaType.ListType list) {
            return containsReference(list.element());
        }
        if (type instanceof SchemaType.SetType set) {
            return containsReference(set.element());
        }
        if (type instanceof SchemaType.MapType map) {
            return containsReference(map.key()) || containsReference(map.value());
        }
        if (type instanceof SchemaType.OptionalType optional) {
            return containsReference(optional.value());
        }
        return false;
    }

    private static boolean containsNestedOpaque(SchemaType type, boolean topLevel) {
        if (type instanceof SchemaType.SimpleType simple) {
            return simple == SchemaType.SimpleType.OPAQUE && !topLevel;
        }
        if (type instanceof SchemaType.ArrayType array) {
            return containsNestedOpaque(array.element(), false);
        }
        if (type instanceof SchemaType.ListType list) {
            return containsNestedOpaque(list.element(), false);
        }
        if (type instanceof SchemaType.SetType set) {
            return containsNestedOpaque(set.element(), false);
        }
        if (type instanceof SchemaType.MapType map) {
            return containsNestedOpaque(map.key(), false) || containsNestedOpaque(map.value(), false);
        }
        if (type instanceof SchemaType.OptionalType optional) {
            return containsNestedOpaque(optional.value(), false);
        }
        return false;
    }

    static IRValue.TemporalKind temporalKindOf(SchemaType.SimpleType simple) {
        return org.ozim.db.internal.schema.codec.SchemaValueCodec.temporalKindOf(simple);
    }

    private SchemaType resolveType(Type javaType) {
        if (javaType instanceof Class<?> clazz) {
            return resolveClass(clazz);
        }
        if (javaType instanceof ParameterizedType parameterized) {
            return resolveParameterized(parameterized);
        }
        if (javaType instanceof GenericArrayType genericArray) {
            return new SchemaType.ArrayType(resolveType(genericArray.getGenericComponentType()));
        }
        throw invalidDefinition(ownerClassId, fieldId,
                "The declared Java type " + javaType.getTypeName() + " is not a resolvable persisted type");
    }

    private SchemaType resolveClass(Class<?> clazz) {
        SchemaType leaf = leafTypeOf(clazz);
        if (leaf != null) {
            return leaf;
        }
        if (clazz.isArray()) {
            return new SchemaType.ArrayType(resolveType(clazz.getComponentType()));
        }
        if (clazz == List.class || clazz == Set.class || clazz == Map.class
                || clazz == java.util.Optional.class) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "The raw collection type " + clazz.getTypeName()
                            + " must declare its component types");
        }
        if (clazz.isInterface() || Modifier.isAbstract(clazz.getModifiers())) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "The reference type " + clazz.getTypeName()
                            + " must resolve to one concrete registered class");
        }
        ClassId target = lookup.classIdOf(clazz);
        if (target == null) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "The reference target " + clazz.getTypeName()
                            + " is not registered in the retained catalog or this registration");
        }
        return new SchemaType.ReferenceType(target);
    }

    private SchemaType leafTypeOf(Class<?> clazz) {
        if (clazz == boolean.class) {
            return SchemaType.PrimitiveType.BOOLEAN;
        }
        if (clazz == Boolean.class) {
            return SchemaType.BoxedType.BOOLEAN;
        }
        if (clazz == byte.class) {
            return SchemaType.PrimitiveType.BYTE;
        }
        if (clazz == Byte.class) {
            return SchemaType.BoxedType.BYTE;
        }
        if (clazz == short.class) {
            return SchemaType.PrimitiveType.SHORT;
        }
        if (clazz == Short.class) {
            return SchemaType.BoxedType.SHORT;
        }
        if (clazz == int.class) {
            return SchemaType.PrimitiveType.INT;
        }
        if (clazz == Integer.class) {
            return SchemaType.BoxedType.INT;
        }
        if (clazz == long.class) {
            return SchemaType.PrimitiveType.LONG;
        }
        if (clazz == Long.class) {
            return SchemaType.BoxedType.LONG;
        }
        if (clazz == float.class) {
            return SchemaType.PrimitiveType.FLOAT;
        }
        if (clazz == Float.class) {
            return SchemaType.BoxedType.FLOAT;
        }
        if (clazz == double.class) {
            return SchemaType.PrimitiveType.DOUBLE;
        }
        if (clazz == Double.class) {
            return SchemaType.BoxedType.DOUBLE;
        }
        if (clazz == char.class) {
            return SchemaType.PrimitiveType.CHAR;
        }
        if (clazz == Character.class) {
            return SchemaType.BoxedType.CHARACTER;
        }
        if (clazz == String.class) {
            return SchemaType.SimpleType.STRING;
        }
        if (clazz == BigDecimal.class) {
            return SchemaType.SimpleType.BIG_DECIMAL;
        }
        if (clazz == BigInteger.class) {
            return SchemaType.SimpleType.BIG_INTEGER;
        }
        if (clazz == UUID.class) {
            return SchemaType.SimpleType.UUID;
        }
        if (clazz == byte[].class) {
            return SchemaType.SimpleType.BYTE_ARRAY;
        }
        if (clazz == Instant.class) {
            return SchemaType.SimpleType.INSTANT;
        }
        if (clazz == Duration.class) {
            return SchemaType.SimpleType.DURATION;
        }
        if (clazz == Period.class) {
            return SchemaType.SimpleType.PERIOD;
        }
        if (clazz == LocalDate.class) {
            return SchemaType.SimpleType.LOCAL_DATE;
        }
        if (clazz == LocalDateTime.class) {
            return SchemaType.SimpleType.LOCAL_DATE_TIME;
        }
        if (clazz == LocalTime.class) {
            return SchemaType.SimpleType.LOCAL_TIME;
        }
        if (clazz == OffsetDateTime.class) {
            return SchemaType.SimpleType.OFFSET_DATE_TIME;
        }
        if (clazz == OffsetTime.class) {
            return SchemaType.SimpleType.OFFSET_TIME;
        }
        if (clazz == ZonedDateTime.class) {
            return SchemaType.SimpleType.ZONED_DATE_TIME;
        }
        if (clazz == ZoneId.class) {
            return SchemaType.SimpleType.ZONE_ID;
        }
        if (clazz == ZoneOffset.class) {
            return SchemaType.SimpleType.ZONE_OFFSET;
        }
        if (clazz.isEnum()) {
            enumClasses.add(clazz);
            return SchemaType.SimpleType.ENUM;
        }
        return null;
    }

    private SchemaType resolveParameterized(ParameterizedType parameterized) {
        if (!(parameterized.getRawType() instanceof Class<?> raw)) {
            throw invalidDefinition(ownerClassId, fieldId,
                    "The declared Java type " + parameterized.getTypeName() + " is not resolvable");
        }
        Type[] arguments = parameterized.getActualTypeArguments();
        for (Type argument : arguments) {
            if (argument instanceof WildcardType || argument instanceof TypeVariable<?>) {
                throw invalidDefinition(ownerClassId, fieldId,
                        "Wildcard and type-variable components are not resolvable persisted types: "
                                + parameterized.getTypeName());
            }
        }
        if (raw == List.class) {
            return new SchemaType.ListType(resolveType(arguments[0]));
        }
        if (raw == Set.class) {
            return new SchemaType.SetType(resolveType(arguments[0]));
        }
        if (raw == Map.class) {
            return new SchemaType.MapType(resolveType(arguments[0]), resolveType(arguments[1]));
        }
        if (raw == java.util.Optional.class) {
            return new SchemaType.OptionalType(resolveType(arguments[0]));
        }
        throw invalidDefinition(ownerClassId, fieldId,
                "The generic Java type " + parameterized.getTypeName() + " is not a supported container type");
    }

    private static SchemaException invalidDefinition(ClassId classId, FieldId fieldId, String message) {
        return SchemaRuntime.invalidDefinition(classId, fieldId, message);
    }

    private static boolean containsSimple(SchemaType type, SchemaType.SimpleType needle) {
        if (type == needle) {
            return true;
        }
        if (type instanceof SchemaType.ArrayType array) {
            return containsSimple(array.element(), needle);
        }
        if (type instanceof SchemaType.ListType list) {
            return containsSimple(list.element(), needle);
        }
        if (type instanceof SchemaType.SetType set) {
            return containsSimple(set.element(), needle);
        }
        if (type instanceof SchemaType.MapType map) {
            return containsSimple(map.key(), needle) || containsSimple(map.value(), needle);
        }
        if (type instanceof SchemaType.OptionalType optional) {
            return containsSimple(optional.value(), needle);
        }
        return false;
    }

    private static boolean containsPrimitiveComponent(SchemaType type) {
        if (type instanceof SchemaType.ListType list) {
            return list.element() instanceof SchemaType.PrimitiveType
                    || containsPrimitiveComponent(list.element());
        }
        if (type instanceof SchemaType.SetType set) {
            return set.element() instanceof SchemaType.PrimitiveType
                    || containsPrimitiveComponent(set.element());
        }
        if (type instanceof SchemaType.MapType map) {
            return map.key() instanceof SchemaType.PrimitiveType
                    || map.value() instanceof SchemaType.PrimitiveType
                    || containsPrimitiveComponent(map.key())
                    || containsPrimitiveComponent(map.value());
        }
        if (type instanceof SchemaType.OptionalType optional) {
            return optional.value() instanceof SchemaType.PrimitiveType
                    || containsPrimitiveComponent(optional.value());
        }
        if (type instanceof SchemaType.ArrayType array) {
            return containsPrimitiveComponent(array.element());
        }
        return false;
    }
}
