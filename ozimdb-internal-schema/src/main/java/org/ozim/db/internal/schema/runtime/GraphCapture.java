package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Array;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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
 * Captures a managed Java graph into class-independent intermediate objects.
 *
 * <p>Traversal is descriptor-driven: every managed instance receives its OID
 * before its fields are captured, so shared instances keep one identity and
 * POJO cycles capture without recursion failure. Structural containers are
 * copied by value (aliasing between containers is not preserved), adapters
 * run exactly once per field value with their output validated against the
 * declared type, and any failure leaves the caller's staging untouched
 * because captured objects are published only through the context.</p>
 */
final class GraphCapture {

    private GraphCapture() {
    }

    static Oid captureRoot(Object root, Oid presetRootOid, SchemaRuntime.CaptureContext context) {
        IdentityHashMap<Object, Oid> inProgress = new IdentityHashMap<>();
        return captureManaged(root, context, inProgress, presetRootOid);
    }

    private static Oid captureManaged(
            Object instance, SchemaRuntime.CaptureContext context, IdentityHashMap<Object, Oid> inProgress) {
        return captureManaged(instance, context, inProgress, null);
    }

    private static Oid captureManaged(
            Object instance,
            SchemaRuntime.CaptureContext context,
            IdentityHashMap<Object, Oid> inProgress,
            Oid forcedOid) {
        Oid attached = context.capturedOidOf(instance);
        if (attached != null) {
            return attached;
        }
        Oid pending = inProgress.get(instance);
        if (pending != null) {
            return pending;
        }
        Class<?> type = instance.getClass();
        ClassId classId = context.classIdOf(type);
        if (classId == null) {
            throw new SchemaException(
                    ErrorCode.CLASS_NOT_REGISTERED,
                    SchemaRuntime.CAPTURE,
                    new SchemaException.Context(null, null),
                    "The class " + type.getTypeName() + " is not registered; register it explicitly",
                    null);
        }
        ClassBinding binding = context.bindingOf(classId);
        SchemaDescriptor descriptor = context.descriptorOf(classId);
        if (binding == null || descriptor == null) {
            throw new SchemaException(
                    ErrorCode.CLASS_NOT_REGISTERED,
                    SchemaRuntime.CAPTURE,
                    new SchemaException.Context(null, classId),
                    "No runtime binding is present for " + type.getTypeName()
                            + "; register the class explicitly in this catalog generation",
                    null);
        }
        Oid oid = forcedOid != null ? forcedOid : context.allocateOid();
        inProgress.put(instance, oid);
        Map<org.ozim.db.api.schema.FieldId, IRValue> values = new LinkedHashMap<>();
        for (FieldDescriptor field : descriptor.fields()) {
            FieldBinding fieldBinding = binding.fields().get(field.fieldId());
            if (fieldBinding == null) {
                throw SchemaRuntime.invalidDefinition(classId, field.fieldId(),
                        "The runtime binding is missing the declared field " + field.name());
            }
            Object raw;
            try {
                raw = SchemaRuntime.apply(fieldBinding.accessor(), instance);
            } catch (RuntimeException exception) {
                throw new SchemaException(
                        ErrorCode.FIELD_ACCESS_FAILED,
                        SchemaRuntime.CAPTURE,
                        new SchemaException.Context(null, classId, field.fieldId()),
                        "The accessor of field " + field.name() + " failed: " + exception.getMessage(),
                        exception);
            }
            values.put(field.fieldId(), toIRValue(raw, field, fieldBinding, classId, context, inProgress));
        }
        context.registerCaptured(
                instance, oid, new IRObject(classId, descriptor.schemaVersion(), values));
        return oid;
    }

    private static IRValue toIRValue(
            Object value,
            FieldDescriptor field,
            FieldBinding fieldBinding,
            ClassId owner,
            SchemaRuntime.CaptureContext context,
            IdentityHashMap<Object, Oid> inProgress) {
        if (value == null) {
            if (field.type() instanceof SchemaType.PrimitiveType) {
                throw SchemaRuntime.accessFailed(owner, field, "a primitive field cannot be null");
            }
            return IRValue.NullValue.INSTANCE;
        }
        if (field.adapterId() != null) {
            TypeAdapter<?> adapter = fieldBinding.adapter();
            if (adapter == null) {
                throw adapterFailure(
                        ErrorCode.ADAPTER_UNAVAILABLE, owner, field,
                        "No executable adapter is registered for (" + field.adapterId().value()
                                + ", " + field.adapterVersion() + ")");
            }
            return encodeWithAdapter(value, field, adapter, owner);
        }
        return toIRByType(value, field.type(), field, owner, context, inProgress);
    }

    private static IRValue encodeWithAdapter(Object value, FieldDescriptor field, TypeAdapter<?> adapter, ClassId owner) {
        IRValue encoded;
        try {
            encoded = adapterEncode(adapter, value);
        } catch (RuntimeException exception) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name() + " failed to encode its value: "
                            + exception.getMessage(), exception);
        }
        if (encoded == null) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name() + " returned no value");
        }
        if (containsOidReference(encoded)) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name()
                            + " hid an OID reference in its output; adapters cannot emit graph edges");
        }
        if (!irMatchesType(encoded, field.type(), field)) {
            throw adapterFailure(
                    ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                    "The adapter of field " + field.name() + " produced "
                            + encoded.getClass().getSimpleName() + " which does not match its declared "
                            + "type " + field.type());
        }
        if (field.type() == SchemaType.SimpleType.OPAQUE) {
            IRValue.OpaqueValue opaque = (IRValue.OpaqueValue) encoded;
            if (!opaque.adapterId().equals(field.adapterId())
                    || opaque.adapterVersion() != field.adapterVersion()) {
                throw adapterFailure(
                        ErrorCode.ADAPTER_ROUNDTRIP_MISMATCH, owner, field,
                        "The adapter of field " + field.name() + " produced opaque identity ("
                                + opaque.adapterId().value() + ", " + opaque.adapterVersion()
                                + ") but its descriptor declares (" + field.adapterId().value()
                                + ", " + field.adapterVersion() + ")");
            }
        }
        return encoded;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static IRValue adapterEncode(TypeAdapter adapter, Object value) {
        return (IRValue) adapter.encode(value);
    }

    private static IRValue toIRByType(
            Object value,
            SchemaType type,
            FieldDescriptor field,
            ClassId owner,
            SchemaRuntime.CaptureContext context,
            IdentityHashMap<Object, Oid> inProgress) {
        if (value == null) {
            if (type instanceof SchemaType.PrimitiveType) {
                throw SchemaRuntime.accessFailed(owner, field, "a primitive field cannot be null");
            }
            return IRValue.NullValue.INSTANCE;
        }
        if (isLeafType(type)) {
            return toLeafValue(value, type, field, owner);
        }
        if (type instanceof SchemaType.ReferenceType reference) {
            Oid oid = captureManaged(value, context, inProgress);
            requireAssignable(value, reference.targetClassId(), field, owner, context);
            return new IRValue.OidReference(oid);
        }
        if (type instanceof SchemaType.ArrayType array) {
            if (!value.getClass().isArray()) {
                throw SchemaRuntime.accessFailed(
                        owner, field, "the value is not an array but the descriptor declares an array");
            }
            List<IRValue> elements = new java.util.ArrayList<>();
            int length = Array.getLength(value);
            for (int index = 0; index < length; index++) {
                elements.add(toIRByType(Array.get(value, index), array.element(), field, owner, context, inProgress));
            }
            return new IRValue.ArrayValue(elements);
        }
        if (type instanceof SchemaType.ListType list) {
            if (!(value instanceof List<?> javaList)) {
                throw SchemaRuntime.accessFailed(
                        owner, field, "the value is not a List but the descriptor declares a list");
            }
            List<IRValue> elements = new java.util.ArrayList<>();
            for (Object element : javaList) {
                elements.add(toIRByType(element, list.element(), field, owner, context, inProgress));
            }
            return new IRValue.ListValue(elements);
        }
        if (type instanceof SchemaType.SetType set) {
            if (!(value instanceof Set<?> javaSet)) {
                throw SchemaRuntime.accessFailed(
                        owner, field, "the value is not a Set but the descriptor declares a set");
            }
            Set<IRValue> elements = new LinkedHashSet<>();
            for (Object element : javaSet) {
                elements.add(toIRByType(element, set.element(), field, owner, context, inProgress));
            }
            return new IRValue.SetValue(elements);
        }
        if (type instanceof SchemaType.MapType map) {
            if (!(value instanceof Map<?, ?> javaMap)) {
                throw SchemaRuntime.accessFailed(
                        owner, field, "the value is not a Map but the descriptor declares a map");
            }
            Map<IRValue, IRValue> entries = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : javaMap.entrySet()) {
                entries.put(
                        toIRByType(entry.getKey(), map.key(), field, owner, context, inProgress),
                        toIRByType(entry.getValue(), map.value(), field, owner, context, inProgress));
            }
            return new IRValue.MapValue(entries);
        }
        if (type instanceof SchemaType.OptionalType optional) {
            if (!(value instanceof Optional<?> javaOptional)) {
                throw SchemaRuntime.accessFailed(
                        owner, field, "the value is not an Optional but the descriptor declares one");
            }
            if (javaOptional.isEmpty()) {
                return new IRValue.OptionalValue(IRValue.NullValue.INSTANCE);
            }
            return new IRValue.OptionalValue(
                    toIRByType(javaOptional.get(), optional.value(), field, owner, context, inProgress));
        }
        throw SchemaRuntime.accessFailed(
                owner, field, "the declared type " + type + " has no built-in capture mapping");
    }

    private static boolean isLeafType(SchemaType type) {
        if (type instanceof SchemaType.PrimitiveType || type instanceof SchemaType.BoxedType) {
            return true;
        }
        if (type instanceof SchemaType.SimpleType simple) {
            return SchemaTypeResolver.temporalKindOf(simple) != null
                    || simple != SchemaType.SimpleType.OPAQUE;
        }
        return false;
    }

    private static IRValue toLeafValue(Object value, SchemaType type, FieldDescriptor field, ClassId owner) {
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

    private static Object requireTemporal(Object value, IRValue.TemporalKind kind, FieldDescriptor field, ClassId owner) {
        Class<?> expected = switch (kind) {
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
        return require(value, expected, field, owner);
    }

    private static <T> T require(Object value, Class<T> expected, FieldDescriptor field, ClassId owner) {
        if (!expected.isInstance(value)) {
            throw SchemaRuntime.accessFailed(owner, field,
                    "the value is a " + value.getClass().getTypeName()
                            + " but the descriptor declares " + field.type());
        }
        return expected.cast(value);
    }

    private static void requireAssignable(
            Object value,
            ClassId targetClassId,
            FieldDescriptor field,
            ClassId owner,
            SchemaRuntime.CaptureContext context) {
        ClassId actual = context.classIdOf(value.getClass());
        for (ClassId current = actual; current != null;) {
            if (current.equals(targetClassId)) {
                return;
            }
            SchemaDescriptor descriptor = context.descriptorOf(current);
            current = descriptor == null ? null : descriptor.superclassClassId();
        }
        throw SchemaRuntime.accessFailed(owner, field,
                "the instance of " + value.getClass().getTypeName()
                        + " is not assignable to the declared reference target " + targetClassId);
    }

    static boolean containsOidReference(IRValue value) {
        if (value instanceof IRValue.OidReference) {
            return true;
        }
        if (value instanceof IRValue.ArrayValue array) {
            return array.values().stream().anyMatch(GraphCapture::containsOidReference);
        }
        if (value instanceof IRValue.ListValue list) {
            return list.values().stream().anyMatch(GraphCapture::containsOidReference);
        }
        if (value instanceof IRValue.SetValue set) {
            return set.values().stream().anyMatch(GraphCapture::containsOidReference);
        }
        if (value instanceof IRValue.MapValue map) {
            return map.values().entrySet().stream().anyMatch(entry ->
                    containsOidReference(entry.getKey()) || containsOidReference(entry.getValue()));
        }
        if (value instanceof IRValue.OptionalValue optional) {
            return containsOidReference(optional.value());
        }
        return false;
    }

    static boolean irMatchesType(IRValue ir, SchemaType type, FieldDescriptor field) {
        if (ir instanceof IRValue.NullValue) {
            return !(type instanceof SchemaType.PrimitiveType);
        }
        if (ir instanceof IRValue.BooleanValue) {
            return type == SchemaType.PrimitiveType.BOOLEAN || type == SchemaType.BoxedType.BOOLEAN;
        }
        if (ir instanceof IRValue.IntegralValue integral) {
            return integralWidthOf(type) == integral.width();
        }
        if (ir instanceof IRValue.FloatingValue floating) {
            return floatingWidthOf(type) == floating.width();
        }
        if (ir instanceof IRValue.DecimalValue decimal) {
            return (decimal.kind() == IRValue.DecimalKind.BIG_DECIMAL
                            && type == SchemaType.SimpleType.BIG_DECIMAL)
                    || (decimal.kind() == IRValue.DecimalKind.BIG_INTEGER
                            && type == SchemaType.SimpleType.BIG_INTEGER);
        }
        if (ir instanceof IRValue.StringValue) {
            return type == SchemaType.SimpleType.STRING;
        }
        if (ir instanceof IRValue.EnumValue enumValue) {
            return type == SchemaType.SimpleType.ENUM
                    && (field == null || field.enumNames().contains(enumValue.value()));
        }
        if (ir instanceof IRValue.UuidValue) {
            return type == SchemaType.SimpleType.UUID;
        }
        if (ir instanceof IRValue.BytesValue) {
            return type == SchemaType.SimpleType.BYTE_ARRAY;
        }
        if (ir instanceof IRValue.TemporalValue temporal) {
            return type instanceof SchemaType.SimpleType simple
                    && SchemaTypeResolver.temporalKindOf(simple) == temporal.kind();
        }
        if (ir instanceof IRValue.OidReference) {
            return type instanceof SchemaType.ReferenceType;
        }
        if (ir instanceof IRValue.OpaqueValue) {
            return type == SchemaType.SimpleType.OPAQUE;
        }
        if (ir instanceof IRValue.ArrayValue array) {
            return type instanceof SchemaType.ArrayType arrayType
                    && array.values().stream().allMatch(
                            element -> irMatchesType(element, arrayType.element(), field));
        }
        if (ir instanceof IRValue.ListValue list) {
            return type instanceof SchemaType.ListType listType
                    && list.values().stream().allMatch(
                            element -> irMatchesType(element, listType.element(), field));
        }
        if (ir instanceof IRValue.SetValue set) {
            return type instanceof SchemaType.SetType setType
                    && set.values().stream().allMatch(
                            element -> irMatchesType(element, setType.element(), field));
        }
        if (ir instanceof IRValue.MapValue map) {
            return type instanceof SchemaType.MapType mapType
                    && map.values().entrySet().stream().allMatch(entry ->
                            irMatchesType(entry.getKey(), mapType.key(), field)
                                    && irMatchesType(entry.getValue(), mapType.value(), field));
        }
        if (ir instanceof IRValue.OptionalValue optional) {
            return type instanceof SchemaType.OptionalType optionalType
                    && (optional.value() instanceof IRValue.NullValue
                            || irMatchesType(optional.value(), optionalType.value(), field));
        }
        return false;
    }

    private static IRValue.IntegralWidth integralWidthOf(SchemaType type) {
        if (type == SchemaType.PrimitiveType.BYTE || type == SchemaType.BoxedType.BYTE) {
            return IRValue.IntegralWidth.BYTE;
        }
        if (type == SchemaType.PrimitiveType.SHORT || type == SchemaType.BoxedType.SHORT) {
            return IRValue.IntegralWidth.SHORT;
        }
        if (type == SchemaType.PrimitiveType.INT || type == SchemaType.BoxedType.INT) {
            return IRValue.IntegralWidth.INT;
        }
        if (type == SchemaType.PrimitiveType.LONG || type == SchemaType.BoxedType.LONG) {
            return IRValue.IntegralWidth.LONG;
        }
        if (type == SchemaType.PrimitiveType.CHAR || type == SchemaType.BoxedType.CHARACTER) {
            return IRValue.IntegralWidth.CHAR;
        }
        return null;
    }

    private static IRValue.FloatingWidth floatingWidthOf(SchemaType type) {
        if (type == SchemaType.PrimitiveType.FLOAT || type == SchemaType.BoxedType.FLOAT) {
            return IRValue.FloatingWidth.FLOAT;
        }
        if (type == SchemaType.PrimitiveType.DOUBLE || type == SchemaType.BoxedType.DOUBLE) {
            return IRValue.FloatingWidth.DOUBLE;
        }
        return null;
    }

    private static SchemaException adapterFailure(
            ErrorCode code, ClassId owner, FieldDescriptor field, String message) {
        return adapterFailure(code, owner, field, message, null);
    }

    private static SchemaException adapterFailure(
            ErrorCode code, ClassId owner, FieldDescriptor field, String message, Throwable cause) {
        return SchemaRuntime.adapterFailure(
                SchemaRuntime.CAPTURE, code, owner, field.fieldId(), message, cause);
    }
}
