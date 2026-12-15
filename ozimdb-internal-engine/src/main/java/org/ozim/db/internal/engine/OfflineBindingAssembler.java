package org.ozim.db.internal.engine;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.ozim.db.api.Oid;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.exception.OfflineErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.HydrationOptions;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.api.internal.RawAccessorToken;
import org.ozim.db.api.internal.SchemaBindingAccess;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.internal.schema.accessor.AccessorNormalizer;
import org.ozim.db.internal.schema.accessor.AccessorToken;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.FieldBinding;

/**
 * Assembles the runtime bindings of offline materialization from the explicit
 * schema bindings, adapters, and upcasters of the hydration options: every
 * supplied binding is pinned to the target catalog, every reachable class is
 * bound, and every persisted field is mapped exactly once.
 */
final class OfflineBindingAssembler {

    private OfflineBindingAssembler() {
    }

    static Map<ClassId, Map<DurableMigrationStep, Upcaster>> upcasters(
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            HydrationOptions options) {
        Map<ClassId, Map<DurableMigrationStep, Upcaster>> byClass = new LinkedHashMap<>();
        for (Upcaster upcaster : ApiInternals.upcasters(options)) {
            if (upcaster.id() == null || upcaster.classId() == null) {
                throw OfflineMaterializer.failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                        null,
                        upcaster.classId(),
                        null,
                        null,
                        null,
                        null,
                        "A supplied upcaster returned a null ID or Class ID",
                        null);
            }
            DurableMigrationStep step;
            try {
                step = new DurableMigrationStep(
                        upcaster.id().value(), upcaster.fromVersion(), upcaster.toVersion());
            } catch (IllegalArgumentException invalid) {
                throw OfflineMaterializer.failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                        null,
                        upcaster.classId(),
                        null,
                        upcaster.fromVersion(),
                        upcaster.toVersion(),
                        upcaster.id(),
                        "A supplied upcaster declares invalid step versions: " + invalid.getMessage(),
                        invalid);
            }
            Map<DurableMigrationStep, Upcaster> byStep =
                    byClass.computeIfAbsent(upcaster.classId(), key -> new LinkedHashMap<>());
            Upcaster previous = byStep.putIfAbsent(step, upcaster);
            if (previous != null && previous != upcaster) {
                throw OfflineMaterializer.failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                        null,
                        upcaster.classId(),
                        null,
                        upcaster.fromVersion(),
                        upcaster.toVersion(),
                        upcaster.id(),
                        "The upcaster step " + upcaster.id().value() + " is supplied more than once",
                        null);
            }
        }
        return byClass;
    }

    static Map<ClassId, SchemaBindingAccess.Input> bindingInputs(
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            HydrationOptions options) {
        Map<ClassId, SchemaBindingAccess.Input> inputs = new LinkedHashMap<>();
        for (SchemaBindingAccess.Input input : SchemaBindingAccess.inputs(ApiInternals.schemaBindings(options))) {
            DurableCatalogBinding durable = result.catalogBindings().get(input.classId());
            if (durable == null) {
                throw OfflineMaterializer.failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                        null,
                        input.classId(),
                        null,
                        null,
                        input.targetVersion(),
                        null,
                        "The binding for " + input.type().getTypeName()
                                + " names Class ID " + input.classId()
                                + ", which is not retained at the selected target",
                        null);
            }
            if (inputs.putIfAbsent(input.classId(), input) != null) {
                throw OfflineMaterializer.failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                        null,
                        input.classId(),
                        null,
                        null,
                        input.targetVersion(),
                        null,
                        "Class ID " + input.classId() + " is bound by two Java types; "
                                + "one Class ID takes exactly one explicit binding",
                        null);
            }
            if (input.targetVersion() != durable.targetVersion()) {
                throw OfflineMaterializer.failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.SCHEMA_VERSION_CONFLICT,
                        null,
                        input.classId(),
                        null,
                        durable.targetVersion(),
                        input.targetVersion(),
                        null,
                        "The binding for Class ID " + input.classId() + " pins schema version "
                                + input.targetVersion() + " but the target catalog binds version "
                                + durable.targetVersion(),
                        null);
            }
        }
        return inputs;
    }

    static void requireReachableBound(
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            Map<ClassId, SchemaBindingAccess.Input> inputs) {
        Set<ClassId> reachable = new TreeSet<>();
        for (IRObject object : result.objects().values()) {
            reachable.add(object.classId());
            collectReferenceClasses(object, result, reachable);
        }
        for (Map.Entry<Oid, IRObject> entry : result.objects().entrySet()) {
            ClassId classId = entry.getValue().classId();
            if (reachable.contains(classId) && !inputs.containsKey(classId)) {
                throw OfflineMaterializer.failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.CLASS_UNAVAILABLE,
                        entry.getKey(),
                        classId,
                        null,
                        null,
                        null,
                        null,
                        "No explicit binding is supplied for retained Class ID " + classId
                                + "; materialization loads no class by name",
                        null);
            }
        }
    }

    static void collectReferenceClasses(
            IRObject object, OfflineReconstruction.Result result, Set<ClassId> reachable) {
        for (IRValue value : object.fields().values()) {
            collectReferenceClasses(value, result, reachable);
        }
    }

    static void collectReferenceClasses(
            IRValue value, OfflineReconstruction.Result result, Set<ClassId> reachable) {
        if (value instanceof IRValue.OidReference reference) {
            IRObject target = result.objects().get(reference.oid());
            if (target != null) {
                reachable.add(target.classId());
            }
        } else if (value instanceof IRValue.ArrayValue array) {
            array.values().forEach(element -> collectReferenceClasses(element, result, reachable));
        } else if (value instanceof IRValue.ListValue list) {
            list.values().forEach(element -> collectReferenceClasses(element, result, reachable));
        } else if (value instanceof IRValue.SetValue set) {
            set.values().forEach(element -> collectReferenceClasses(element, result, reachable));
        } else if (value instanceof IRValue.MapValue map) {
            map.values().forEach((key, entryValue) -> {
                collectReferenceClasses(key, result, reachable);
                collectReferenceClasses(entryValue, result, reachable);
            });
        } else if (value instanceof IRValue.OptionalValue optional) {
            collectReferenceClasses(optional.value(), result, reachable);
        }
    }


    static ClassBinding buildBinding(
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            SchemaBindingAccess.Input input,
            Map<AdapterId, TypeAdapter<?>> adapters) {
        Class<?> type = input.type();
        if (type.isInterface() || type.isArray() || type.isPrimitive() || type.isEnum()) {
            throw OfflineMaterializer.failure(
                    facade,
                    result,
                    target,
                    OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                    null,
                    input.classId(),
                    null,
                    null,
                    input.targetVersion(),
                    null,
                    "The bound type " + type.getTypeName() + " must be an ordinary class",
                    null);
        }
        DurableCatalogBinding durable = result.catalogBindings().get(input.classId());
        SchemaDescriptor descriptor = result.descriptors().get(input.classId()).get(durable.targetVersion());
        Set<FieldId> descriptorFields = new LinkedHashSet<>();
        Map<FieldId, FieldBinding> fields = new TreeMap<>();
        for (FieldDescriptor field : descriptor.fields()) {
            descriptorFields.add(field.fieldId());
            FieldAccessor<?, ?> accessor = input.fields().get(field.fieldId());
            if (accessor == null) {
                throw OfflineMaterializer.failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                        null,
                        input.classId(),
                        field.fieldId(),
                        null,
                        input.targetVersion(),
                        null,
                        "The binding for Class ID " + input.classId() + " does not map persisted field "
                                + field.fieldId() + " (" + field.name() + ")",
                        null);
            }
            ResolvedField resolved = resolveField(facade, result, target, input, field, accessor);
            if (!type.isRecord() && Modifier.isFinal(resolved.field().getModifiers())) {
                throw OfflineMaterializer.failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.FINAL_POJO_FIELD_UNSUPPORTED,
                        null,
                        input.classId(),
                        field.fieldId(),
                        null,
                        input.targetVersion(),
                        null,
                        "The persisted field " + resolved.field().getName() + " of " + type.getTypeName()
                                + " is final; a final POJO field cannot be materialized",
                        null);
            }
            TypeAdapter<?> adapter = field.adapterId() == null ? null : adapters.get(field.adapterId());
            fields.put(
                    field.fieldId(),
                    new FieldBinding(field.fieldId(), resolved.field(), accessor, adapter, resolved.method()));
        }
        for (FieldId given : input.fields().keySet()) {
            if (!descriptorFields.contains(given)) {
                throw OfflineMaterializer.failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                        null,
                        input.classId(),
                        given,
                        null,
                        input.targetVersion(),
                        null,
                        "The binding for Class ID " + input.classId() + " maps Field ID " + given
                                + ", which the target descriptor does not persist",
                        null);
            }
        }
        validateConstructorShape(facade, result, target, input);
        return new ClassBinding(type, fields);
    }

    private record ResolvedField(Field field, Method method) {
    }

    static ResolvedField resolveField(
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            SchemaBindingAccess.Input input,
            FieldDescriptor descriptorField,
            FieldAccessor<?, ?> accessor) {
        Class<?> type = input.type();
        try {
            AccessorToken token = captureToken(accessor);
            if (type.isRecord()) {
                RecordComponent component =
                        AccessorNormalizer.resolveRecordComponent(type, token, "materialize");
                Field field = declaredField(type, component.getName(), facade, result, target, input, descriptorField);
                return new ResolvedField(field, component.getAccessor());
            }
            Method method = AccessorNormalizer.resolveMethod(type, token, "materialize");
            Field field = backingField(facade, result, target, input, descriptorField, method);
            if (field == null) {
                throw OfflineMaterializer.failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                        null,
                        input.classId(),
                        descriptorField.fieldId(),
                        null,
                        input.targetVersion(),
                        null,
                        "No backing field of " + type.getTypeName() + " resolves from accessor "
                                + method.getName() + "; supply a direct method-reference accessor",
                        null);
            }
            return new ResolvedField(field, method);
        } catch (SchemaException schema) {
            throw OfflineMaterializer.mapSchema(facade, result, target, schema);
        }
    }

    static AccessorToken captureToken(FieldAccessor<?, ?> accessor) {
        RawAccessorToken raw = ApiInternals.captureAccessor(accessor, "materialize");
        return new AccessorToken(
                raw.implementationClass(),
                raw.methodName(),
                raw.methodSignature(),
                raw.instantiatedMethodType(),
                raw.invocationKind(),
                raw.capturedCount(),
                raw.capturingClass());
    }

    static Field declaredField(
            Class<?> type,
            String name,
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            SchemaBindingAccess.Input input,
            FieldDescriptor descriptorField) {
        try {
            return type.getDeclaredField(name);
        } catch (NoSuchFieldException exception) {
            throw OfflineMaterializer.failure(
                    facade,
                    result,
                    target,
                    OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                    null,
                    input.classId(),
                    descriptorField.fieldId(),
                    null,
                    input.targetVersion(),
                    null,
                    "The record component " + name + " of " + type.getTypeName() + " has no backing field",
                    exception);
        }
    }

    /** Recovers the POJO backing field an accessor method writes, or {@code null} when none exists. */
    static Field backingField(
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            SchemaBindingAccess.Input input,
            FieldDescriptor descriptorField,
            Method method) {
        Set<Field> found = new LinkedHashSet<>();
        for (String candidate : propertyNames(method.getName())) {
            collectFields(input.type(), candidate, found);
        }
        if (found.isEmpty()) {
            collectFields(input.type(), descriptorField.name(), found);
        }
        if (found.size() > 1) {
            throw OfflineMaterializer.failure(
                    facade,
                    result,
                    target,
                    OfflineErrorCode.AMBIGUOUS_FIELD_BINDING,
                    null,
                    input.classId(),
                    descriptorField.fieldId(),
                    null,
                    input.targetVersion(),
                    null,
                    "The accessor " + method.getName() + " of " + input.type().getTypeName()
                            + " resolves to more than one backing field for persisted field "
                            + descriptorField.fieldId(),
                    null);
        }
        return found.isEmpty() ? null : found.iterator().next();
    }

    static void collectFields(Class<?> type, String name, Set<Field> found) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                if (!Modifier.isStatic(field.getModifiers()) && !field.isSynthetic()) {
                    found.add(field);
                }
            } catch (NoSuchFieldException ignored) {
                // Continue up the hierarchy.
            }
        }
    }

    static List<String> propertyNames(String methodName) {
        List<String> names = new ArrayList<>();
        if (methodName.startsWith("get") && methodName.length() > 3) {
            names.add(decapitalize(methodName.substring(3)));
        } else if (methodName.startsWith("is") && methodName.length() > 2) {
            names.add(decapitalize(methodName.substring(2)));
        }
        if (!names.contains(methodName)) {
            names.add(methodName);
        }
        return names;
    }

    static String decapitalize(String name) {
        if (name.length() >= 2
                && Character.isUpperCase(name.charAt(0))
                && Character.isUpperCase(name.charAt(1))) {
            return name;
        }
        return Character.toLowerCase(name.charAt(0)) + name.substring(1);
    }

    static void validateConstructorShape(
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            SchemaBindingAccess.Input input) {
        Class<?> type = input.type();
        try {
            if (type.isRecord()) {
                RecordComponent[] components = type.getRecordComponents();
                Class<?>[] componentTypes = new Class<?>[components.length];
                for (int index = 0; index < components.length; index++) {
                    componentTypes[index] = components[index].getType();
                }
                type.getDeclaredConstructor(componentTypes);
            } else {
                type.getDeclaredConstructor();
            }
        } catch (NoSuchMethodException exception) {
            throw OfflineMaterializer.failure(
                    facade,
                    result,
                    target,
                    OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                    null,
                    input.classId(),
                    null,
                    null,
                    input.targetVersion(),
                    null,
                    "The bound type " + type.getTypeName() + " has no exact "
                            + (type.isRecord() ? "canonical" : "no-arg") + " constructor",
                    exception);
        }
    }
}
