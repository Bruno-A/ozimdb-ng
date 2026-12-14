package org.ozim.db.internal.schema.runtime;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.ozim.db.api.Oid;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;

/**
 * The pre-construction validation of one stored graph.
 *
 * <p>Every reachable object is checked against its retained (stored-version)
 * descriptor (exact field set and intermediate values that match the declared
 * schema types); references under fields that survive into the snapshot's
 * current descriptor are checked against their durable {@code ReferenceType}
 * target and the concrete runtime binding hierarchy, and the evolved graph is
 * cycle-validated against the current record/POJO strategy. Validation runs
 * before any POJO shell is allocated or any record constructor is invoked, so
 * an unsupported stored cycle returns no partial graph and executes no domain
 * constructor.</p>
 */
final class StoredGraphValidator {

    private StoredGraphValidator() {
    }

    static void validate(
            Oid root,
            Map<Oid, IRObject> storedObjects,
            Map<Oid, SchemaDescriptor> storedDescriptors,
            Map<Oid, IRObject> evolvedObjects,
            Map<Oid, SchemaDescriptor> targetDescriptors,
            Map<Oid, ClassBinding> bindings,
            SchemaRuntime.HydrationContext context) {
        Map<ClassId, SchemaDescriptor> descriptorByClass = new HashMap<>();
        for (Map.Entry<Oid, SchemaDescriptor> entry : storedDescriptors.entrySet()) {
            descriptorByClass.putIfAbsent(entry.getValue().classId(), entry.getValue());
        }
        for (Oid oid : new TreeSet<>(storedObjects.keySet())) {
            IRObject object = storedObjects.get(oid);
            SchemaDescriptor descriptor = storedDescriptors.get(oid);
            SchemaDescriptor targetDescriptor = targetDescriptors.get(oid);
            Set<FieldId> surviving = new TreeSet<>();
            if (targetDescriptor != null) {
                for (FieldDescriptor targetField : targetDescriptor.fields()) {
                    surviving.add(targetField.fieldId());
                }
            }
            Set<FieldId> expected = new TreeSet<>();
            for (FieldDescriptor field : descriptor.fields()) {
                expected.add(field.fieldId());
            }
            if (!object.fields().keySet().equals(expected)) {
                throw new SchemaException(
                        ErrorCode.FIELD_ACCESS_FAILED,
                        SchemaRuntime.HYDRATE,
                        new SchemaException.Context(oid, object.classId()),
                        "A stored object of Class ID " + object.classId()
                                + " does not carry exactly the fields of its retained descriptor",
                        null);
            }
            for (FieldDescriptor field : descriptor.fields()) {
                IRValue value = object.fields().get(field.fieldId());
                if (!GraphCapture.irMatchesType(value, field.type(), field)) {
                    throw new SchemaException(
                            ErrorCode.FIELD_ACCESS_FAILED,
                            SchemaRuntime.HYDRATE,
                            new SchemaException.Context(oid, object.classId(), field.fieldId()),
                            "A stored value of field " + field.name() + " does not match its "
                                    + "retained SchemaType " + field.type(),
                            null);
                }
                // References under a removed field are not part of the current
                // materialization; only surviving fields are reference-checked.
                if (surviving.contains(field.fieldId())) {
                    validateReferences(
                            value, field.type(), object, field, evolvedObjects, bindings,
                            descriptorByClass, context);
                }
            }
        }
        GraphCycleValidator.requireSupportedCycles(
                root,
                SchemaRuntime.HYDRATE,
                evolvedObjects::get,
                oid -> {
                    ClassBinding binding = bindings.get(oid);
                    return binding != null && binding.type().isRecord();
                },
                oid -> {
                    IRObject object = evolvedObjects.get(oid);
                    return object == null ? null : object.classId();
                });
    }

    private static void validateReferences(
            IRValue value,
            SchemaType type,
            IRObject owner,
            FieldDescriptor field,
            Map<Oid, IRObject> objects,
            Map<Oid, ClassBinding> bindings,
            Map<ClassId, SchemaDescriptor> descriptorByClass,
            SchemaRuntime.HydrationContext context) {
        if (value instanceof IRValue.NullValue) {
            return;
        }
        if (value instanceof IRValue.OidReference reference) {
            if (!(type instanceof SchemaType.ReferenceType referenceType)) {
                throw typeMismatch(owner, field);
            }
            IRObject target = objects.get(reference.oid());
            if (target == null) {
                throw new SchemaException(
                        ErrorCode.CORRUPTION_DETECTED,
                        SchemaRuntime.HYDRATE,
                        new SchemaException.Context(reference.oid(), referenceType.targetClassId()),
                        "A stored graph references OID " + reference.oid().value()
                                + " which is not present",
                        null);
            }
            if (!assignable(target, referenceType.targetClassId(), bindings.get(reference.oid()),
                    descriptorByClass, context)) {
                throw new SchemaException(
                        ErrorCode.CORRUPTION_DETECTED,
                        SchemaRuntime.HYDRATE,
                        new SchemaException.Context(
                                reference.oid(), target.classId(), null, null, null, null, null, null,
                                null, field.fieldId(), null, field.type(), null,
                                referenceType.targetClassId(), target.classId(), null, null, null,
                                null, null, null, null),
                        "A stored reference of field " + field.name() + " targets Class ID "
                                + target.classId() + " which is not assignable to the declared "
                                + "reference target " + referenceType.targetClassId(),
                        null);
            }
            return;
        }
        if (value instanceof IRValue.ArrayValue array && type instanceof SchemaType.ArrayType arrayType) {
            for (IRValue element : array.values()) {
                validateReferences(element, arrayType.element(), owner, field, objects, bindings,
                        descriptorByClass, context);
            }
        } else if (value instanceof IRValue.ListValue list && type instanceof SchemaType.ListType listType) {
            for (IRValue element : list.values()) {
                validateReferences(element, listType.element(), owner, field, objects, bindings,
                        descriptorByClass, context);
            }
        } else if (value instanceof IRValue.SetValue set && type instanceof SchemaType.SetType setType) {
            for (IRValue element : set.values()) {
                validateReferences(element, setType.element(), owner, field, objects, bindings,
                        descriptorByClass, context);
            }
        } else if (value instanceof IRValue.MapValue map && type instanceof SchemaType.MapType mapType) {
            for (Map.Entry<IRValue, IRValue> entry : map.values().entrySet()) {
                validateReferences(entry.getKey(), mapType.key(), owner, field, objects, bindings,
                        descriptorByClass, context);
                validateReferences(entry.getValue(), mapType.value(), owner, field, objects, bindings,
                        descriptorByClass, context);
            }
        } else if (value instanceof IRValue.OptionalValue optional
                && type instanceof SchemaType.OptionalType optionalType) {
            validateReferences(optional.value(), optionalType.value(), owner, field, objects, bindings,
                    descriptorByClass, context);
        }
    }

    private static SchemaException typeMismatch(IRObject owner, FieldDescriptor field) {
        return new SchemaException(
                ErrorCode.FIELD_ACCESS_FAILED,
                SchemaRuntime.HYDRATE,
                new SchemaException.Context(null, owner.classId(), field.fieldId()),
                "A stored OID reference does not appear at a reference-typed position of field "
                        + field.name(),
                null);
    }

    private static boolean assignable(
            IRObject target,
            ClassId expectedTarget,
            ClassBinding targetBinding,
            Map<ClassId, SchemaDescriptor> descriptorByClass,
            SchemaRuntime.HydrationContext context) {
        if (target.classId().equals(expectedTarget)) {
            return true;
        }
        ClassBinding expectedBinding = context.bindingOf(expectedTarget);
        if (expectedBinding != null && targetBinding != null) {
            return expectedBinding.type().isAssignableFrom(targetBinding.type());
        }
        for (ClassId current = target.classId(); current != null;) {
            if (current.equals(expectedTarget)) {
                return true;
            }
            SchemaDescriptor descriptor = descriptorByClass.get(current);
            current = descriptor == null ? null : descriptor.superclassClassId();
        }
        return false;
    }
}
