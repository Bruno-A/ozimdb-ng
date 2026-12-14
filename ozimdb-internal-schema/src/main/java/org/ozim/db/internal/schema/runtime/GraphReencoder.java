package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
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
import org.ozim.db.internal.schema.codec.SchemaValueCodec;

/**
 * Post-construction fidelity verification for hydrated graphs containing records.
 *
 * <p>After the complete graph has been populated, every freshly constructed object is
 * re-encoded through its registered accessors - exactly as capture reads persisted values, so
 * public records in exported-but-closed packages need no deep opening - and compared, by
 * canonical encoded bytes, against the stored post-migration IR. Managed references compare
 * by OID through the hydration identity
 * map, so a record constructor that substitutes, drops, or retargets a reference, mutates a
 * child POJO, or transforms a component value is detected; a constructor-created instance that
 * is not part of the stored graph cannot be encoded and fails the same way. Adapter fidelity
 * is not re-attributed here: the decode-time round-trip baseline has already established that
 * the adapter itself is canonical before any divergence is blamed on construction. Instances
 * reused from the reading transaction cache were not constructed during this load and are
 * skipped. POJO-only graphs never reach this check: their fields are written directly after
 * the no-arg constructor, so no normalization can occur after population.</p>
 */
final class GraphReencoder {

    private GraphReencoder() {
    }

    private static final class Signal extends RuntimeException {
        private Signal(String message, Throwable cause) {
            super(message, cause);
        }
    }

    static void verify(
            Map<Oid, IRObject> expectedObjects,
            Map<Oid, SchemaDescriptor> descriptors,
            Map<Oid, ClassBinding> bindings,
            Map<Oid, Object> identity,
            Set<Oid> preexisting) {
        Map<Object, Oid> oidByInstance = new IdentityHashMap<>();
        identity.forEach((oid, instance) -> oidByInstance.put(instance, oid));
        Set<Object> activeContainers = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (Map.Entry<Oid, IRObject> entry : expectedObjects.entrySet()) {
            Oid oid = entry.getKey();
            if (preexisting.contains(oid)) {
                continue;
            }
            Object instance = identity.get(oid);
            SchemaDescriptor descriptor = descriptors.get(oid);
            ClassBinding binding = bindings.get(oid);
            if (instance == null || descriptor == null || binding == null) {
                throw new SchemaException(
                        ErrorCode.CORRUPTION_DETECTED,
                        SchemaRuntime.HYDRATE,
                        new SchemaException.Context(oid, entry.getValue().classId()),
                        "The hydrated graph is missing construction evidence for OID " + oid.value(),
                        null);
            }
            IRObject expectedObject = entry.getValue();
            for (FieldDescriptor field : descriptor.fields()) {
                FieldBinding fieldBinding = binding.fields().get(field.fieldId());
                if (fieldBinding == null) {
                    throw normalization(oid, descriptor.classId(), field,
                            "the runtime binding is missing the declared field", null);
                }
                IRValue actual;
                try {
                    Object javaValue = read(fieldBinding, instance);
                    actual = encode(javaValue, field, fieldBinding, descriptor.classId(),
                            oidByInstance, activeContainers);
                } catch (RuntimeException failure) {
                    throw normalization(oid, descriptor.classId(), field,
                            "the materialized value cannot be re-encoded to the stored IR", failure);
                }
                IRValue expected = expectedObject.fields().get(field.fieldId());
                byte[] actualBytes;
                byte[] expectedBytes;
                try {
                    actualBytes = SchemaValueCodec.encodeValue(actual);
                    expectedBytes = SchemaValueCodec.encodeValue(expected);
                } catch (RuntimeException failure) {
                    throw normalization(oid, descriptor.classId(), field,
                            "the materialized value has no canonical encoding", failure);
                }
                if (!Arrays.equals(actualBytes, expectedBytes)) {
                    throw normalization(oid, descriptor.classId(), field,
                            "the re-encoded IR differs from the stored IR", null);
                }
            }
        }
    }

    private static Object read(FieldBinding fieldBinding, Object instance) {
        try {
            return SchemaRuntime.apply(fieldBinding.accessor(), instance);
        } catch (RuntimeException failure) {
            throw new Signal("the registered accessor cannot read the materialized value", failure);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static IRValue encode(
            Object value,
            FieldDescriptor field,
            FieldBinding fieldBinding,
            ClassId owner,
            Map<Object, Oid> oidByInstance,
            Set<Object> activeContainers) {
        if (value == null) {
            if (field.type() instanceof SchemaType.PrimitiveType) {
                throw new Signal("a primitive field became null", null);
            }
            return IRValue.NullValue.INSTANCE;
        }
        if (field.adapterId() != null) {
            TypeAdapter adapter = fieldBinding.adapter();
            if (adapter == null) {
                throw new Signal("no executable adapter is bound for the field", null);
            }
            Object encoded;
            try {
                encoded = adapter.encode(value);
            } catch (RuntimeException failure) {
                throw new Signal("the adapter cannot encode the materialized value", failure);
            }
            if (!(encoded instanceof IRValue ir)) {
                throw new Signal("the adapter returned no IR value", null);
            }
            return ir;
        }
        return encodeByType(value, field.type(), field, owner, oidByInstance, activeContainers);
    }

    private static IRValue encodeByType(
            Object value,
            SchemaType type,
            FieldDescriptor field,
            ClassId owner,
            Map<Object, Oid> oidByInstance,
            Set<Object> activeContainers) {
        if (value == null) {
            if (type instanceof SchemaType.PrimitiveType) {
                throw new Signal("a primitive element became null", null);
            }
            return IRValue.NullValue.INSTANCE;
        }
        if (isLeafType(type)) {
            return LeafCapture.toLeafValue(value, type, field, owner);
        }
        if (type instanceof SchemaType.ReferenceType) {
            Oid oid = oidByInstance.get(value);
            if (oid == null) {
                throw new Signal("the materialized reference is not part of the stored graph", null);
            }
            return new IRValue.OidReference(oid);
        }
        if (type instanceof SchemaType.ArrayType arrayType) {
            if (!value.getClass().isArray()) {
                throw new Signal("the materialized value is not an array", null);
            }
            enter(activeContainers, value);
            try {
                List<IRValue> elements = new ArrayList<>();
                int length = Array.getLength(value);
                for (int index = 0; index < length; index++) {
                    elements.add(encodeByType(Array.get(value, index), arrayType.element(),
                            field, owner, oidByInstance, activeContainers));
                }
                return new IRValue.ArrayValue(elements);
            } finally {
                activeContainers.remove(value);
            }
        }
        if (type instanceof SchemaType.ListType listType) {
            if (!(value instanceof List<?> list)) {
                throw new Signal("the materialized value is not a list", null);
            }
            enter(activeContainers, value);
            try {
                List<IRValue> elements = new ArrayList<>(list.size());
                for (Object element : new ArrayList<>(list)) {
                    elements.add(encodeByType(element, listType.element(),
                            field, owner, oidByInstance, activeContainers));
                }
                return new IRValue.ListValue(elements);
            } finally {
                activeContainers.remove(value);
            }
        }
        if (type instanceof SchemaType.SetType setType) {
            if (!(value instanceof Set<?> set)) {
                throw new Signal("the materialized value is not a set", null);
            }
            enter(activeContainers, value);
            try {
                List<IRValue> elements = new ArrayList<>(set.size());
                for (Object element : new ArrayList<>(set)) {
                    elements.add(encodeByType(element, setType.element(),
                            field, owner, oidByInstance, activeContainers));
                }
                return ContainerCapture.canonicalSet(elements, owner, field);
            } finally {
                activeContainers.remove(value);
            }
        }
        if (type instanceof SchemaType.MapType mapType) {
            if (!(value instanceof Map<?, ?> map)) {
                throw new Signal("the materialized value is not a map", null);
            }
            enter(activeContainers, value);
            try {
                List<IRValue[]> entries = new ArrayList<>(map.size());
                for (Map.Entry<?, ?> entry : new ArrayList<>(map.entrySet())) {
                    entries.add(new IRValue[] {
                        encodeByType(entry.getKey(), mapType.key(), field, owner, oidByInstance, activeContainers),
                        encodeByType(entry.getValue(), mapType.value(), field, owner, oidByInstance, activeContainers)
                    });
                }
                return ContainerCapture.canonicalMap(entries, owner, field);
            } finally {
                activeContainers.remove(value);
            }
        }
        if (type instanceof SchemaType.OptionalType optionalType) {
            if (!(value instanceof Optional<?> optional)) {
                throw new Signal("the materialized value is not an Optional", null);
            }
            enter(activeContainers, value);
            try {
                if (optional.isEmpty()) {
                    return new IRValue.OptionalValue(IRValue.NullValue.INSTANCE);
                }
                return new IRValue.OptionalValue(encodeByType(optional.get(), optionalType.value(),
                        field, owner, oidByInstance, activeContainers));
            } finally {
                activeContainers.remove(value);
            }
        }
        throw new Signal("the declared type " + type + " has no built-in re-encoding", null);
    }

    private static void enter(Set<Object> activeContainers, Object container) {
        if (!activeContainers.add(container)) {
            throw new Signal("the materialized container contains itself", null);
        }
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

    private static SchemaException normalization(
            Oid oid, ClassId owner, FieldDescriptor field, String detail, Throwable cause) {
        return new SchemaException(
                ErrorCode.CONSTRUCTOR_NORMALIZATION_UNSUPPORTED,
                SchemaRuntime.HYDRATE,
                new SchemaException.Context(oid, owner, field.fieldId()),
                "Constructor normalization is unsupported: field " + field.name() + " of class "
                        + owner + " at OID " + oid.value() + " diverged during hydration; " + detail,
                cause);
    }
}
