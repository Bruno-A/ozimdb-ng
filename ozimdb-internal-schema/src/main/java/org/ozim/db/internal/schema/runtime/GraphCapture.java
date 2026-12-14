package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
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
 * Captures a managed Java graph into class-independent intermediate objects.
 *
 * <p>Traversal is descriptor-driven: every managed instance receives its OID
 * before its fields are captured, so shared instances keep one identity and
 * POJO cycles capture without recursion failure. Structural containers are
 * copied by value (aliasing between containers is not preserved), container
 * cycles with no managed shell fail during traversal, and the complete
 * captured graph (including already-attached objects it references) is
 * cycle-validated before the root is returned, so record-only and
 * container-only cycles fail atomically. Sets and maps are verified against
 * {@code LinkedHashSet}/{@code LinkedHashMap} semantics and canonicalized by
 * their encoded bytes. Adapters run exactly once per field value with their
 * output validated against the declared type, and any failure leaves the
 * caller's staging untouched because captured objects are published only
 * through the context.</p>
 */
final class GraphCapture {

    private GraphCapture() {
    }

    static final class CaptureState {
        private final IdentityHashMap<Object, Oid> inProgress = new IdentityHashMap<>();
        final Set<Object> activeContainers =
                Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        private final Map<Oid, IRObject> capturedObjects = new LinkedHashMap<>();
        private final Map<Oid, Boolean> recordByOid = new HashMap<>();
        private final Map<Oid, ClassId> classByOid = new HashMap<>();
    }

    static Oid captureRoot(Object root, Oid presetRootOid, SchemaRuntime.CaptureContext context) {
        CaptureState state = new CaptureState();
        Oid rootOid = captureManaged(root, context, state, presetRootOid);
        GraphCycleValidator.requireSupportedCycles(
                rootOid,
                SchemaRuntime.CAPTURE,
                oid -> capturedOrVisible(state, context, oid),
                oid -> isRecordOid(state, context, oid),
                state.classByOid::get);
        return rootOid;
    }

    private static IRObject capturedOrVisible(
            CaptureState state, SchemaRuntime.CaptureContext context, Oid oid) {
        IRObject captured = state.capturedObjects.get(oid);
        return captured != null ? captured : context.objectOf(oid);
    }

    private static boolean isRecordOid(
            CaptureState state, SchemaRuntime.CaptureContext context, Oid oid) {
        Boolean record = state.recordByOid.get(oid);
        if (record != null) {
            return record;
        }
        IRObject object = capturedOrVisible(state, context, oid);
        if (object == null) {
            return false;
        }
        ClassBinding binding = context.bindingOf(object.classId());
        return binding != null && binding.type().isRecord();
    }

    private static Oid captureManaged(
            Object instance, SchemaRuntime.CaptureContext context, CaptureState state) {
        return captureManaged(instance, context, state, null);
    }

    private static Oid captureManaged(
            Object instance,
            SchemaRuntime.CaptureContext context,
            CaptureState state,
            Oid forcedOid) {
        Oid pending = state.inProgress.get(instance);
        if (pending != null) {
            return pending;
        }
        if (forcedOid == null) {
            Oid attached = context.capturedOidOf(instance);
            if (attached != null) {
                return attached;
            }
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
        state.inProgress.put(instance, oid);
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
            values.put(field.fieldId(), toIRValue(raw, field, fieldBinding, classId, context, state));
        }
        IRObject captured = new IRObject(classId, descriptor.schemaVersion(), values);
        context.registerCaptured(instance, oid, captured);
        state.capturedObjects.put(oid, captured);
        state.recordByOid.put(oid, binding.type().isRecord());
        state.classByOid.put(oid, classId);
        return oid;
    }

    private static IRValue toIRValue(
            Object value,
            FieldDescriptor field,
            FieldBinding fieldBinding,
            ClassId owner,
            SchemaRuntime.CaptureContext context,
            CaptureState state) {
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
        return toIRByType(value, field.type(), field, owner, context, state);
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
            CaptureState state) {
        if (value == null) {
            if (type instanceof SchemaType.PrimitiveType) {
                throw SchemaRuntime.accessFailed(owner, field, "a primitive field cannot be null");
            }
            return IRValue.NullValue.INSTANCE;
        }
        if (isLeafType(type)) {
            return LeafCapture.toLeafValue(value, type, field, owner);
        }
        if (type instanceof SchemaType.ReferenceType reference) {
            requireAssignable(value, reference.targetClassId(), field, owner, context);
            Oid oid = captureManaged(value, context, state);
            return new IRValue.OidReference(oid);
        }
        if (type instanceof SchemaType.ArrayType array) {
            if (!value.getClass().isArray()) {
                throw SchemaRuntime.accessFailed(
                        owner, field, "the value is not an array but the descriptor declares an array");
            }
            ContainerCapture.requireArrayComponent(value.getClass().getComponentType(), array.element(), field, owner, context);
            ContainerCapture.enterContainer(state, value, owner, field);
            try {
                List<IRValue> elements = new ArrayList<>();
                int length = Array.getLength(value);
                for (int index = 0; index < length; index++) {
                    elements.add(toIRByType(Array.get(value, index), array.element(), field, owner, context, state));
                }
                return new IRValue.ArrayValue(elements);
            } finally {
                ContainerCapture.exitContainer(state, value);
            }
        }
        if (type instanceof SchemaType.ListType list) {
            if (!(value instanceof List<?> javaList)) {
                throw SchemaRuntime.accessFailed(
                        owner, field, "the value is not a List but the descriptor declares a list");
            }
            List<Object> raw = ContainerCapture.copyListElements(javaList, owner, field);
            ContainerCapture.enterContainer(state, value, owner, field);
            try {
                List<IRValue> elements = new ArrayList<>(raw.size());
                for (Object element : raw) {
                    elements.add(toIRByType(element, list.element(), field, owner, context, state));
                }
                return new IRValue.ListValue(elements);
            } finally {
                ContainerCapture.exitContainer(state, value);
            }
        }
        if (type instanceof SchemaType.SetType set) {
            if (!(value instanceof Set<?> javaSet)) {
                throw SchemaRuntime.accessFailed(
                        owner, field, "the value is not a Set but the descriptor declares a set");
            }
            List<Object> raw = ContainerCapture.copySetElements(javaSet, owner, field);
            ContainerCapture.enterContainer(state, value, owner, field);
            try {
                List<IRValue> elements = new ArrayList<>(raw.size());
                for (Object element : raw) {
                    elements.add(toIRByType(element, set.element(), field, owner, context, state));
                }
                return ContainerCapture.canonicalSet(elements, owner, field);
            } finally {
                ContainerCapture.exitContainer(state, value);
            }
        }
        if (type instanceof SchemaType.MapType map) {
            if (!(value instanceof Map<?, ?> javaMap)) {
                throw SchemaRuntime.accessFailed(
                        owner, field, "the value is not a Map but the descriptor declares a map");
            }
            List<Object[]> raw = ContainerCapture.copyMapEntries(javaMap, owner, field);
            ContainerCapture.enterContainer(state, value, owner, field);
            try {
                List<IRValue[]> entries = new ArrayList<>(raw.size());
                for (Object[] pair : raw) {
                    entries.add(new IRValue[] {
                        toIRByType(pair[0], map.key(), field, owner, context, state),
                        toIRByType(pair[1], map.value(), field, owner, context, state)
                    });
                }
                return ContainerCapture.canonicalMap(entries, owner, field);
            } finally {
                ContainerCapture.exitContainer(state, value);
            }
        }
        if (type instanceof SchemaType.OptionalType optional) {
            if (!(value instanceof Optional<?> javaOptional)) {
                throw SchemaRuntime.accessFailed(
                        owner, field, "the value is not an Optional but the descriptor declares one");
            }
            ContainerCapture.enterContainer(state, value, owner, field);
            try {
                if (javaOptional.isEmpty()) {
                    return new IRValue.OptionalValue(IRValue.NullValue.INSTANCE);
                }
                return new IRValue.OptionalValue(
                        toIRByType(javaOptional.get(), optional.value(), field, owner, context, state));
            } finally {
                ContainerCapture.exitContainer(state, value);
            }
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
