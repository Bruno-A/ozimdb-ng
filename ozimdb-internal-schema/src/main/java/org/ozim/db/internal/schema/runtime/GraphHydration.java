package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.InaccessibleObjectException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
 * <p>Hydration is graph-wide and three-phase: every reachable managed object
 * is discovered, the complete stored graph is validated (descriptor field
 * sets, intermediate value types, durable reference targets, and the cycle
 * policy against the current construction strategy) before any constructor
 * runs, all POJO shells are constructed and registered in the identity map,
 * POJO fields are filled in reverse discovery order (records referenced from
 * a POJO construct lazily during that fill, so POJO-broken cycles close),
 * and every remaining record is constructed through its exact canonical
 * constructor only after all shells are populated, so a record component
 * container keyed by value equality over POJO shells observes populated
 * instances instead of collapsing on their empty state. Shared
 * references resolve to one instance by OID and POJO cycles close; instances
 * the reading transaction already cached for an OID are reused and never
 * reconstructed. When the graph contains a freshly constructed record, the populated graph
 * is then fidelity-checked by {@code GraphReencoder} before anything is published. Structural
 * containers are rebuilt as {@code ArrayList},
 * {@code LinkedHashSet}, and {@code LinkedHashMap} in canonical stored order,
 * failing atomically when current Java equality would collapse them. Custom
 * adapters decode only after their durable identity matches the executable
 * adapter exactly, and the decoded value must re-encode to the stored IR
 * value. A cycle with no POJO shell to break it fails with
 * {@code UNSUPPORTED_GRAPH_CYCLE}. Any failure propagates without publishing
 * a partial graph.</p>
 */
final class GraphHydration {

    private GraphHydration() {
    }

    private static final class State {
        private final SchemaRuntime.HydrationContext context;
        private final Map<Oid, IRObject> objects = new LinkedHashMap<>();
        private final Map<Oid, SchemaDescriptor> descriptors = new HashMap<>();
        private final Map<Oid, ClassBinding> bindings = new HashMap<>();
        private final Map<Oid, Object> identity = new HashMap<>();
        private final Set<Oid> constructing = new HashSet<>();
        private final Set<Oid> preexisting = new HashSet<>();
        private final List<Oid> pojoOids = new ArrayList<>();
        private final List<Oid> recordOids = new ArrayList<>();

        private State(SchemaRuntime.HydrationContext context) {
            this.context = context;
        }
    }

    static HydratedGraph hydrateRoot(Oid root, SchemaRuntime.HydrationContext context) {
        State state = new State(context);
        discover(root, state);
        StoredGraphValidator.validate(root, state.objects, state.descriptors, state.bindings, context);
        for (Oid oid : state.pojoOids) {
            if (state.preexisting.contains(oid)) {
                continue;
            }
            IRObject object = state.objects.get(oid);
            state.identity.put(oid, SchemaRuntime.instantiate(
                    state.bindings.get(oid).type(), object.classId()));
        }
        // Fill POJOs before constructing the remaining records, in reverse
        // discovery order, so referenced shells are populated before a
        // referrer materializes sets or map keys around them; cycle
        // back-references still resolve because every shell already exists.
        // A record referenced from a POJO is constructed lazily during the
        // fill; records not reached that way are constructed afterwards,
        // with every shell already populated.
        for (int index = state.pojoOids.size() - 1; index >= 0; index--) {
            Oid oid = state.pojoOids.get(index);
            if (!state.preexisting.contains(oid)) {
                fillPojo(oid, state);
            }
        }
        for (Oid oid : state.recordOids) {
            constructRecord(oid, state);
        }
        if (state.recordOids.stream().anyMatch(oid -> !state.preexisting.contains(oid))) {
            GraphReencoder.verify(
                    state.objects, state.descriptors, state.bindings,
                    state.identity, state.preexisting);
        }
        return new HydratedGraph(state.identity.get(root), state.identity);
    }

    private static void discover(Oid oid, State state) {
        if (state.objects.containsKey(oid)) {
            return;
        }
        IRObject object = state.context.objectOf(oid);
        if (object == null) {
            throw new SchemaException(
                    ErrorCode.CORRUPTION_DETECTED,
                    SchemaRuntime.HYDRATE,
                    new SchemaException.Context(null, null),
                    "A stored graph references OID " + oid.value() + " which is not present",
                    null);
        }
        ClassBinding binding = state.context.bindingOf(object.classId());
        if (binding == null) {
            throw new SchemaException(
                    ErrorCode.CLASS_NOT_REGISTERED,
                    SchemaRuntime.HYDRATE,
                    new SchemaException.Context(null, object.classId()),
                    "No runtime binding is present for Class ID " + object.classId()
                            + "; register the class explicitly in this catalog generation",
                    null);
        }
        SchemaDescriptor descriptor =
                state.context.descriptorOf(object.classId(), object.schemaVersion());
        if (descriptor == null) {
            throw new SchemaException(
                    ErrorCode.CORRUPTION_DETECTED,
                    SchemaRuntime.HYDRATE,
                    new SchemaException.Context(null, object.classId()),
                    "A stored object names a descriptor that is not retained: "
                            + object.classId() + "/" + object.schemaVersion(),
                    null);
        }
        state.objects.put(oid, object);
        state.descriptors.put(oid, descriptor);
        state.bindings.put(oid, binding);
        Object cached = state.context.cachedInstance(oid);
        if (cached != null) {
            state.identity.put(oid, cached);
            state.preexisting.add(oid);
        }
        if (binding.type().isRecord()) {
            state.recordOids.add(oid);
        } else {
            state.pojoOids.add(oid);
        }
        for (FieldDescriptor field : descriptor.fields()) {
            IRValue value = object.fields().get(field.fieldId());
            if (value != null) {
                discoverReferences(value, state);
            }
        }
    }

    private static void discoverReferences(IRValue value, State state) {
        if (value instanceof IRValue.OidReference reference) {
            discover(reference.oid(), state);
        } else if (value instanceof IRValue.ArrayValue array) {
            for (IRValue element : array.values()) {
                discoverReferences(element, state);
            }
        } else if (value instanceof IRValue.ListValue list) {
            for (IRValue element : list.values()) {
                discoverReferences(element, state);
            }
        } else if (value instanceof IRValue.SetValue set) {
            for (IRValue element : set.values()) {
                discoverReferences(element, state);
            }
        } else if (value instanceof IRValue.MapValue map) {
            for (Map.Entry<IRValue, IRValue> entry : map.values().entrySet()) {
                discoverReferences(entry.getKey(), state);
                discoverReferences(entry.getValue(), state);
            }
        } else if (value instanceof IRValue.OptionalValue optional) {
            discoverReferences(optional.value(), state);
        }
    }

    private static Object constructRecord(Oid oid, State state) {
        Object existing = state.identity.get(oid);
        if (existing != null) {
            return existing;
        }
        IRObject object = state.objects.get(oid);
        SchemaDescriptor descriptor = state.descriptors.get(oid);
        ClassBinding binding = state.bindings.get(oid);
        Class<?> type = binding.type();
        if (!state.constructing.add(oid)) {
            throw new SchemaException(
                    ErrorCode.UNSUPPORTED_GRAPH_CYCLE,
                    SchemaRuntime.HYDRATE,
                    new SchemaException.Context(null, object.classId()),
                    "The record graph reachable from OID " + oid.value() + " contains a cycle "
                            + "with no POJO shell; record-only cycles cannot be constructed",
                    null);
        }
        try {
            RecordComponent[] components = type.getRecordComponents();
            Object[] arguments = new Object[components.length];
            Class<?>[] componentTypes = new Class<?>[components.length];
            Map<String, FieldBinding> byName = new HashMap<>();
            for (FieldBinding fieldBinding : binding.fields().values()) {
                byName.put(fieldBinding.field().getName(), fieldBinding);
            }
            Map<org.ozim.db.api.schema.FieldId, FieldDescriptor> descriptorById = new HashMap<>();
            for (FieldDescriptor field : descriptor.fields()) {
                descriptorById.put(field.fieldId(), field);
            }
            for (int index = 0; index < components.length; index++) {
                RecordComponent component = components[index];
                componentTypes[index] = component.getType();
                FieldBinding fieldBinding = byName.get(component.getName());
                if (fieldBinding == null) {
                    throw SchemaRuntime.invalidDefinition(object.classId(), null,
                            "The runtime binding is missing the record component "
                                    + component.getName());
                }
                FieldDescriptor field = descriptorById.get(fieldBinding.fieldId());
                arguments[index] = resolveFieldValue(object, field, fieldBinding, state);
            }
            Constructor<?> canonical;
            try {
                canonical = type.getDeclaredConstructor(componentTypes);
            } catch (NoSuchMethodException exception) {
                throw new SchemaException(
                        ErrorCode.CONSTRUCTOR_REJECTED,
                        SchemaRuntime.HYDRATE,
                        new SchemaException.Context(null, object.classId(), null),
                        "The record " + type.getTypeName() + " has no exact canonical constructor",
                        exception);
            }
            Object instance;
            try {
                canonical.setAccessible(true);
                instance = canonical.newInstance(arguments);
            } catch (InaccessibleObjectException exception) {
                throw SchemaRuntime.notOpen(
                        type, object.classId(), SchemaRuntime.HYDRATE, exception);
            } catch (InvocationTargetException exception) {
                throw new SchemaException(
                        ErrorCode.CONSTRUCTOR_REJECTED,
                        SchemaRuntime.HYDRATE,
                        new SchemaException.Context(null, object.classId(), null),
                        "The canonical constructor of " + type.getTypeName()
                                + " rejected the persisted values",
                        exception.getTargetException());
            } catch (ReflectiveOperationException exception) {
                throw new SchemaException(
                        ErrorCode.CONSTRUCTOR_REJECTED,
                        SchemaRuntime.HYDRATE,
                        new SchemaException.Context(null, object.classId(), null),
                        "The canonical constructor of " + type.getTypeName() + " could not be invoked",
                        exception);
            }
            state.identity.put(oid, instance);
            return instance;
        } finally {
            state.constructing.remove(oid);
        }
    }

    private static void fillPojo(Oid oid, State state) {
        IRObject object = state.objects.get(oid);
        SchemaDescriptor descriptor = state.descriptors.get(oid);
        ClassBinding binding = state.bindings.get(oid);
        Object instance = state.identity.get(oid);
        for (FieldDescriptor field : descriptor.fields()) {
            FieldBinding fieldBinding = binding.fields().get(field.fieldId());
            if (fieldBinding == null) {
                throw SchemaRuntime.invalidDefinition(object.classId(), field.fieldId(),
                        "The runtime binding is missing the declared field " + field.name());
            }
            Object javaValue = resolveFieldValue(object, field, fieldBinding, state);
            SchemaRuntime.write(instance, fieldBinding.field(), javaValue,
                    object.classId(), field.fieldId());
        }
    }

    private static Object resolveFieldValue(
            IRObject object, FieldDescriptor field, FieldBinding fieldBinding, State state) {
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
        try {
            return fromIRValue(value, field, fieldBinding, object.classId(), state);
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
    }

    private static Object managedInstance(Oid oid, State state) {
        Object existing = state.identity.get(oid);
        if (existing != null) {
            return existing;
        }
        ClassBinding binding = state.bindings.get(oid);
        if (binding != null && binding.type().isRecord()) {
            return constructRecord(oid, state);
        }
        throw new SchemaException(
                ErrorCode.CORRUPTION_DETECTED,
                SchemaRuntime.HYDRATE,
                new SchemaException.Context(null, null),
                "A stored graph references OID " + oid.value() + " which was not discovered",
                null);
    }

    private static Object fromIRValue(
            IRValue value,
            FieldDescriptor field,
            FieldBinding fieldBinding,
            ClassId owner,
            State state) {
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
        return fromIRByType(value, field.type(), fieldBinding.field().getGenericType(), field, owner, state);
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
            State state) {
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
            Object hydrated = managedInstance(reference.oid(), state);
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
                        array.values().get(index), elementType, elementJavaType, field, owner, state);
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
                elements.add(fromIRByType(element, elementType, elementJavaType, field, owner, state));
            }
            return elements;
        }
        if (value instanceof IRValue.SetValue set) {
            Type elementJavaType = typeArgument(javaType, 0);
            SchemaType elementType = type instanceof SchemaType.SetType setType
                    ? setType.element()
                    : SchemaType.SimpleType.STRING;
            Set<Object> elements = new LinkedHashSet<>();
            try {
                for (IRValue element : set.values()) {
                    elements.add(fromIRByType(element, elementType, elementJavaType, field, owner, state));
                }
            } catch (RuntimeException exception) {
                if (exception instanceof SchemaException schema) {
                    throw schema;
                }
                throw containerCollapse(owner, field, exception);
            }
            if (elements.size() != set.values().size()) {
                throw containerCollapse(owner, field, null);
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
            try {
                for (Map.Entry<IRValue, IRValue> entry : map.values().entrySet()) {
                    entries.put(
                            fromIRByType(entry.getKey(), keyType, keyJavaType, field, owner, state),
                            fromIRByType(entry.getValue(), valueType, valueJavaType, field, owner, state));
                }
            } catch (RuntimeException exception) {
                if (exception instanceof SchemaException schema) {
                    throw schema;
                }
                throw containerCollapse(owner, field, exception);
            }
            if (entries.size() != map.values().size()) {
                throw containerCollapse(owner, field, null);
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
                    optional.value(), innerType, typeArgument(javaType, 0), field, owner, state));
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

    private static SchemaException containerCollapse(
            ClassId owner, FieldDescriptor field, Throwable cause) {
        return new SchemaException(
                ErrorCode.UNSUPPORTED_CONTAINER_VALUE,
                SchemaRuntime.HYDRATE,
                new SchemaException.Context(null, owner, field.fieldId()),
                "The stored container of field " + field.name()
                        + " cannot be materialized without losing entries under current "
                        + "Java equality semantics",
                cause);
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
