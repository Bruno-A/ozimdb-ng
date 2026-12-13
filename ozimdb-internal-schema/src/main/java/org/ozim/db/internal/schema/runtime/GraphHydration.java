package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Array;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.ozim.db.api.Oid;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;

/**
 * Hydrates a stored graph into fresh Java instances.
 *
 * <p>Hydration is two-phase per managed object: the shell is constructed and
 * registered in the identity map before its fields are filled, so shared
 * references resolve to one instance and POJO cycles close. Structural
 * containers are rebuilt as {@code ArrayList}, {@code LinkedHashSet}, and
 * {@code LinkedHashMap} in canonical stored order. Custom adapters decode
 * only after their durable identity matches the executable adapter exactly,
 * and the decoded value must re-encode to the stored IR value. Any failure
 * propagates without publishing a partial graph.</p>
 */
final class GraphHydration {

    private GraphHydration() {
    }

    static Object hydrateRoot(Oid root, SchemaRuntime.HydrationContext context) {
        return hydrateManaged(root, context, new HashMap<>());
    }

    private static Object hydrateManaged(
            Oid oid, SchemaRuntime.HydrationContext context, Map<Oid, Object> identity) {
        Object existing = identity.get(oid);
        if (existing != null) {
            return existing;
        }
        IRObject object = context.objectOf(oid);
        if (object == null) {
            throw new SchemaException(
                    ErrorCode.CORRUPTION_DETECTED,
                    SchemaRuntime.HYDRATE,
                    new SchemaException.Context(null, null),
                    "A stored graph references OID " + oid.value() + " which is not present",
                    null);
        }
        SchemaDescriptor descriptor = context.descriptorOf(object.classId(), object.schemaVersion());
        ClassBinding binding = context.bindingOf(object.classId());
        if (binding == null) {
            throw new SchemaException(
                    ErrorCode.CLASS_NOT_REGISTERED,
                    SchemaRuntime.HYDRATE,
                    new SchemaException.Context(null, object.classId()),
                    "No runtime binding is present for Class ID " + object.classId()
                            + "; register the class explicitly in this catalog generation",
                    null);
        }
        if (descriptor == null) {
            throw new SchemaException(
                    ErrorCode.CORRUPTION_DETECTED,
                    SchemaRuntime.HYDRATE,
                    new SchemaException.Context(null, object.classId()),
                    "A stored object names a descriptor that is not retained: "
                            + object.classId() + "/" + object.schemaVersion(),
                    null);
        }
        Object instance = SchemaRuntime.instantiate(binding.type(), object.classId());
        identity.put(oid, instance);
        for (FieldDescriptor field : descriptor.fields()) {
            FieldBinding fieldBinding = binding.fields().get(field.fieldId());
            if (fieldBinding == null) {
                throw SchemaRuntime.invalidDefinition(object.classId(), field.fieldId(),
                        "The runtime binding is missing the declared field " + field.name());
            }
            IRValue value = object.fields().get(field.fieldId());
            if (value == null) {
                throw new SchemaException(
                        ErrorCode.FIELD_ACCESS_FAILED,
                        SchemaRuntime.HYDRATE,
                        new SchemaException.Context(null, object.classId(), field.fieldId()),
                        "A decoded object is missing Field ID " + field.fieldId()
                                + " of Class ID " + object.classId(),
                        null);
            }
            Object javaValue;
            try {
                javaValue = fromIRValue(value, field, fieldBinding, object.classId(), context, identity);
            } catch (SchemaException exception) {
                throw exception;
            } catch (RuntimeException exception) {
                throw new SchemaException(
                        ErrorCode.FIELD_ACCESS_FAILED,
                        SchemaRuntime.HYDRATE,
                        new SchemaException.Context(null, object.classId(), field.fieldId()),
                        "The retained value of field " + field.name() + " cannot be hydrated: "
                                + exception.getMessage(),
                        exception);
            }
            SchemaRuntime.write(instance, fieldBinding.field(), javaValue, object.classId(), field.fieldId());
        }
        return instance;
    }

    private static Object fromIRValue(
            IRValue value,
            FieldDescriptor field,
            FieldBinding fieldBinding,
            ClassId owner,
            SchemaRuntime.HydrationContext context,
            Map<Oid, Object> identity) {
        if (value instanceof IRValue.NullValue) {
            if (fieldBinding.field().getType().isPrimitive()) {
                throw new SchemaException(
                        ErrorCode.FIELD_ACCESS_FAILED,
                        SchemaRuntime.HYDRATE,
                        new SchemaException.Context(null, owner, field.fieldId()),
                        "A primitive field " + field.name() + " cannot receive a null value",
                        null);
            }
            return null;
        }
        if (field.adapterId() != null) {
            return decodeWithAdapter(value, field, fieldBinding, owner);
        }
        return fromIRByType(value, field.type(), fieldBinding.field().getGenericType(), field, owner, context, identity);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object decodeWithAdapter(
            IRValue value, FieldDescriptor field, FieldBinding fieldBinding, ClassId owner) {
        TypeAdapter adapter = fieldBinding.adapter();
        if (adapter == null) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_UNAVAILABLE, owner, field,
                    "No executable adapter is registered for (" + field.adapterId().value()
                            + ", " + field.adapterVersion() + ")");
        }
        if (!adapter.id().equals(field.adapterId()) || adapter.version() != field.adapterVersion()) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_VERSION_MISMATCH, owner, field,
                    "The supplied adapter (" + adapter.id().value() + ", " + adapter.version()
                            + ") has no exact version match for the durable identity ("
                            + field.adapterId().value() + ", " + field.adapterVersion() + ")");
        }
        Object decoded;
        try {
            decoded = adapter.decode(value);
        } catch (RuntimeException exception) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name() + " failed to decode its value: "
                            + exception.getMessage(), exception);
        }
        if (decoded == null) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name() + " decoded its value to null");
        }
        IRValue roundTrip;
        try {
            roundTrip = (IRValue) adapter.encode(decoded);
        } catch (RuntimeException exception) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name() + " failed to re-encode its decoded value: "
                            + exception.getMessage(), exception);
        }
        if (!value.equals(roundTrip)) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name() + " does not round-trip canonically: "
                            + "encode(decode(ir)) differs from the stored ir value");
        }
        return decoded;
    }

    private static Object fromIRByType(
            IRValue value,
            SchemaType type,
            Type javaType,
            FieldDescriptor field,
            ClassId owner,
            SchemaRuntime.HydrationContext context,
            Map<Oid, Object> identity) {
        if (value instanceof IRValue.NullValue) {
            return null;
        }
        if (value instanceof IRValue.BooleanValue booleanValue) {
            return booleanValue.value();
        }
        if (value instanceof IRValue.IntegralValue integral) {
            return switch (integral.width()) {
                case BYTE -> (byte) integral.value();
                case SHORT -> (short) integral.value();
                case INT -> type == SchemaType.PrimitiveType.CHAR
                        || type == SchemaType.BoxedType.CHARACTER
                        ? (char) integral.value()
                        : (int) integral.value();
                case LONG -> integral.value();
                case CHAR -> (char) integral.value();
            };
        }
        if (value instanceof IRValue.FloatingValue floating) {
            return floating.width() == IRValue.FloatingWidth.FLOAT
                    ? (float) floating.value()
                    : floating.value();
        }
        if (value instanceof IRValue.DecimalValue decimal) {
            return decimal.value();
        }
        if (value instanceof IRValue.StringValue string) {
            return string.value();
        }
        if (value instanceof IRValue.EnumValue enumValue) {
            return enumConstant(rawClass(javaType), enumValue.value());
        }
        if (value instanceof IRValue.UuidValue uuid) {
            return uuid.value();
        }
        if (value instanceof IRValue.BytesValue bytes) {
            return bytes.value();
        }
        if (value instanceof IRValue.TemporalValue temporal) {
            return temporal.value();
        }
        if (value instanceof IRValue.OidReference reference) {
            Object hydrated = hydrateManaged(reference.oid(), context, identity);
            Class<?> declared = rawClass(javaType);
            if (!declared.isInstance(hydrated)) {
                throw new SchemaException(
                        ErrorCode.FIELD_ACCESS_FAILED,
                        SchemaRuntime.HYDRATE,
                        new SchemaException.Context(null, owner, field.fieldId()),
                        "The hydrated instance of " + hydrated.getClass().getTypeName()
                                + " is not assignable to the declared reference type "
                                + declared.getTypeName(),
                        null);
            }
            return hydrated;
        }
        if (value instanceof IRValue.ArrayValue array) {
            Type elementJavaType = componentTypeOf(javaType);
            Object javaArray = Array.newInstance(rawClass(elementJavaType), array.values().size());
            for (int index = 0; index < array.values().size(); index++) {
                SchemaType elementType = type instanceof SchemaType.ArrayType arrayType
                        ? arrayType.element()
                        : SchemaType.SimpleType.STRING;
                Object element = fromIRByType(
                        array.values().get(index), elementType, elementJavaType, field, owner, context, identity);
                Array.set(javaArray, index, element);
            }
            return javaArray;
        }
        if (value instanceof IRValue.ListValue list) {
            Type elementJavaType = typeArgument(javaType, 0);
            SchemaType elementType = type instanceof SchemaType.ListType listType
                    ? listType.element()
                    : SchemaType.SimpleType.STRING;
            List<Object> elements = new ArrayList<>(list.values().size());
            for (IRValue element : list.values()) {
                elements.add(fromIRByType(element, elementType, elementJavaType, field, owner, context, identity));
            }
            return elements;
        }
        if (value instanceof IRValue.SetValue set) {
            Type elementJavaType = typeArgument(javaType, 0);
            SchemaType elementType = type instanceof SchemaType.SetType setType
                    ? setType.element()
                    : SchemaType.SimpleType.STRING;
            Set<Object> elements = new LinkedHashSet<>();
            for (IRValue element : set.values()) {
                elements.add(fromIRByType(element, elementType, elementJavaType, field, owner, context, identity));
            }
            return elements;
        }
        if (value instanceof IRValue.MapValue map) {
            Type keyJavaType = typeArgument(javaType, 0);
            Type valueJavaType = typeArgument(javaType, 1);
            SchemaType keyType = type instanceof SchemaType.MapType mapType
                    ? mapType.key()
                    : SchemaType.SimpleType.STRING;
            SchemaType valueType = type instanceof SchemaType.MapType mapType
                    ? mapType.value()
                    : SchemaType.SimpleType.STRING;
            Map<Object, Object> entries = new LinkedHashMap<>();
            for (Map.Entry<IRValue, IRValue> entry : map.values().entrySet()) {
                entries.put(
                        fromIRByType(entry.getKey(), keyType, keyJavaType, field, owner, context, identity),
                        fromIRByType(entry.getValue(), valueType, valueJavaType, field, owner, context, identity));
            }
            return entries;
        }
        if (value instanceof IRValue.OptionalValue optional) {
            if (optional.value() instanceof IRValue.NullValue) {
                return Optional.empty();
            }
            SchemaType innerType = type instanceof SchemaType.OptionalType optionalType
                    ? optionalType.value()
                    : SchemaType.SimpleType.STRING;
            return Optional.ofNullable(fromIRByType(
                    optional.value(), innerType, typeArgument(javaType, 0), field, owner, context, identity));
        }
        if (value instanceof IRValue.OpaqueValue opaque) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_UNAVAILABLE, owner, field,
                    "No executable adapter is registered for (" + opaque.adapterId().value()
                            + ", " + opaque.adapterVersion() + ")");
        }
        throw new IllegalArgumentException("Unsupported IR value " + value.getClass().getSimpleName());
    }

    private static Type componentTypeOf(Type javaType) {
        if (javaType instanceof Class<?> clazz && clazz.isArray()) {
            return clazz.getComponentType();
        }
        if (javaType instanceof GenericArrayType genericArray) {
            return genericArray.getGenericComponentType();
        }
        return Object.class;
    }

    private static Type typeArgument(Type javaType, int index) {
        if (javaType instanceof ParameterizedType parameterized
                && parameterized.getActualTypeArguments().length > index) {
            return parameterized.getActualTypeArguments()[index];
        }
        return Object.class;
    }

    static Class<?> rawClass(Type javaType) {
        if (javaType instanceof Class<?> clazz) {
            return clazz;
        }
        if (javaType instanceof ParameterizedType parameterized) {
            return rawClass(parameterized.getRawType());
        }
        if (javaType instanceof GenericArrayType genericArray) {
            return Array.newInstance(rawClass(genericArray.getGenericComponentType()), 0).getClass();
        }
        if (javaType instanceof TypeVariable<?> variable) {
            Type[] bounds = variable.getBounds();
            return bounds.length == 0 ? Object.class : rawClass(bounds[0]);
        }
        if (javaType instanceof WildcardType wildcard) {
            Type[] bounds = wildcard.getUpperBounds();
            return bounds.length == 0 ? Object.class : rawClass(bounds[0]);
        }
        return Object.class;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object enumConstant(Class<?> declaredType, String name) {
        if (!declaredType.isEnum()) {
            throw new IllegalArgumentException(declaredType.getTypeName() + " is not an enum");
        }
        return Enum.valueOf((Class<? extends Enum>) declaredType.asSubclass(Enum.class), name);
    }

    private static SchemaException adapterFailure(
            ErrorCode code, ClassId owner, FieldDescriptor field, String message) {
        return adapterFailure(code, owner, field, message, null);
    }

    private static SchemaException adapterFailure(
            ErrorCode code, ClassId owner, FieldDescriptor field, String message, Throwable cause) {
        return SchemaRuntime.adapterFailure(
                SchemaRuntime.HYDRATE, code, owner, field.fieldId(), message, cause);
    }
}
