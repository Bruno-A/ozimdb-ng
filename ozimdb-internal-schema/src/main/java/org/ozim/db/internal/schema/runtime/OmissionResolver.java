package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.Transient;

/**
 * Resolves member omission for one registration before any descriptor is built.
 *
 * <p>Omission is fail-closed and evaluated per exact concrete binding: the exact backing
 * {@link Field} contributes its static, synthetic, Java-{@code transient}, and annotation
 * markers, and the exact resolved accessor method contributes its own {@code @Transient}
 * marker, which is local to that method and never inherited across overrides. Explicit
 * persistence, rename-equivalent, or adapter configuration that contradicts an omission
 * marker fails the whole registration atomically with every conflict named; consistent
 * repeated markers simply omit. Resolver execution is reflection-metadata only: no accessor,
 * constructor, or adapter code runs.</p>
 */
final class OmissionResolver {

    private OmissionResolver() {
    }

    static void resolve(
            Class<?> type,
            ClassId classId,
            List<FieldSelection> selections,
            List<TransientSelection> transients,
            List<AdapterBinding> adapters) {
        requireSupportedTransients(type, classId, transients);
        List<String> conflicts = new ArrayList<>();
        FieldId firstFieldId = null;
        for (FieldSelection selection : selections) {
            List<String> sources = omissionSources(selection.field(), selection.accessorMethod());
            if (!sources.isEmpty()) {
                conflicts.add("The persisted field " + describe(type, selection.field())
                        + " is omitted (" + String.join(", ", sources) + ")");
                if (firstFieldId == null) {
                    firstFieldId = selection.fieldId();
                }
            }
            if (matchesTransient(selection, transients)) {
                conflicts.add("The field " + describe(type, selection.field())
                        + " is both persisted and declared transient");
                if (firstFieldId == null) {
                    firstFieldId = selection.fieldId();
                }
            }
        }
        for (AdapterBinding adapter : adapters) {
            TransientSelection omitted = matchingTransient(adapter, transients);
            if (omitted != null) {
                conflicts.add("An adapter is declared for the omitted field "
                        + describe(type, omitted.field()));
            }
        }
        if (!conflicts.isEmpty()) {
            throw new SchemaException(
                    ErrorCode.INVALID_SCHEMA_DEFINITION,
                    SchemaRuntime.REGISTER,
                    new SchemaException.Context(null, classId, firstFieldId),
                    String.join("; ", conflicts),
                    null);
        }
        requireEveryRecordComponentPersisted(type, classId, selections, transients);
        requireNoPersistedFinalPojoFields(type, classId, selections);
        List<String> incompatible = new ArrayList<>();
        FieldId firstIncompatibleId = null;
        for (FieldSelection selection : selections) {
            String problem = pairingProblem(type, classId, selection);
            if (problem != null) {
                incompatible.add(problem);
                if (firstIncompatibleId == null) {
                    firstIncompatibleId = selection.fieldId();
                }
            }
        }
        if (!incompatible.isEmpty()) {
            throw new SchemaException(
                    ErrorCode.INCOMPATIBLE_FIELD_TYPE,
                    SchemaRuntime.REGISTER,
                    new SchemaException.Context(null, classId, firstIncompatibleId),
                    String.join("; ", incompatible),
                    null);
        }
    }

    private static void requireEveryRecordComponentPersisted(
            Class<?> type,
            ClassId classId,
            List<FieldSelection> selections,
            List<TransientSelection> transients) {
        if (!type.isRecord()) {
            return;
        }
        RecordComponent[] components = type.getRecordComponents();
        List<String> omitted = new ArrayList<>();
        for (int index = 0; index < components.length; index++) {
            RecordComponent component = components[index];
            Field componentField;
            try {
                componentField = type.getDeclaredField(component.getName());
            } catch (NoSuchFieldException exception) {
                continue;
            }
            List<String> reasons = new ArrayList<>();
            boolean selected = false;
            for (FieldSelection selection : selections) {
                if (selection.field().equals(componentField)
                        || component.getAccessor().equals(selection.accessorMethod())) {
                    selected = true;
                    break;
                }
            }
            boolean transientDeclared = false;
            for (TransientSelection candidate : transients) {
                if (candidate.field().equals(componentField)
                        || component.getAccessor().equals(candidate.accessorMethod())) {
                    transientDeclared = true;
                    break;
                }
            }
            List<String> sources = omissionSources(componentField, component.getAccessor());
            if (component.isAnnotationPresent(Transient.class)) {
                sources.add("@Transient on record component");
            }
            if (!selected) {
                reasons.add("not persisted");
            }
            if (!sources.isEmpty()) {
                reasons.add(String.join(", ", sources));
            }
            if (transientDeclared) {
                reasons.add("declared transientField");
            }
            if (!reasons.isEmpty()) {
                omitted.add(component.getName() + " (index " + index + "): "
                        + String.join(", ", reasons));
            }
        }
        if (!omitted.isEmpty()) {
            throw new SchemaException(
                    ErrorCode.INVALID_SCHEMA_DEFINITION,
                    SchemaRuntime.REGISTER,
                    new SchemaException.Context(null, classId),
                    "Every current record component must be persisted; the record "
                            + type.getTypeName() + " omits record component(s): "
                            + String.join("; ", omitted),
                    null);
        }
    }

    private static void requireNoPersistedFinalPojoFields(
            Class<?> type, ClassId classId, List<FieldSelection> selections) {
        if (type.isRecord()) {
            return;
        }
        List<FieldSelection> finals = new ArrayList<>();
        for (FieldSelection selection : selections) {
            if (Modifier.isFinal(selection.field().getModifiers())) {
                finals.add(selection);
            }
        }
        if (finals.isEmpty()) {
            return;
        }
        List<String> descriptions = new ArrayList<>();
        List<String> finalFields = new ArrayList<>();
        for (FieldSelection selection : finals) {
            descriptions.add(describe(type, selection.field()));
            finalFields.add(selection.field().getDeclaringClass().getName()
                    + "#" + selection.field().getName());
        }
        // Canonical Context components in declaration order, ending in finalFields.
        throw new SchemaException(
                ErrorCode.FINAL_POJO_FIELD_UNSUPPORTED,
                SchemaRuntime.REGISTER,
                new SchemaException.Context(
                        null, classId, null, null, null, null, null, null, null,
                        finals.get(0).fieldId(), null, null, null, null, null, null, null, null,
                        null, null, null, finalFields),
                "Persisted final POJO fields are unsupported; hydration cannot write them: "
                        + String.join(", ", descriptions),
                null);
    }

    static boolean declaredInHierarchy(Class<?> type, Field field) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if (field.getDeclaringClass() == current) {
                return true;
            }
        }
        return false;
    }

    private static void requireSupportedTransients(
            Class<?> type, ClassId classId, List<TransientSelection> transients) {
        for (TransientSelection transientSelection : transients) {
            Field field = transientSelection.field();
            if (!declaredInHierarchy(type, field)) {
                throw SchemaRuntime.invalidDefinition(classId, null,
                        "The transient field " + field.getName() + " is not declared by "
                                + type.getTypeName() + " or one of its superclasses");
            }
            if (type.isRecord() && !ConstructionValidator.isRecordComponent(type, field)) {
                throw SchemaRuntime.invalidDefinition(classId, null,
                        "The transient field " + field.getName() + " is not a record component of "
                                + type.getTypeName());
            }
        }
    }

    private static boolean matchesTransient(
            FieldSelection selection, List<TransientSelection> transients) {
        for (TransientSelection candidate : transients) {
            if (candidate.field().equals(selection.field())
                    || candidate.accessor() == selection.accessor()
                    || (candidate.accessorMethod() != null
                            && candidate.accessorMethod().equals(selection.accessorMethod()))) {
                return true;
            }
        }
        return false;
    }

    private static TransientSelection matchingTransient(
            AdapterBinding adapter, List<TransientSelection> transients) {
        for (TransientSelection candidate : transients) {
            if (candidate.accessor() == adapter.accessor()
                    || (candidate.accessorMethod() != null
                            && candidate.accessorMethod().equals(adapter.accessorMethod()))) {
                return candidate;
            }
        }
        return null;
    }

    private static String pairingProblem(
            Class<?> type, ClassId classId, FieldSelection selection) {
        Method method = selection.accessorMethod();
        if (method == null) {
            return null;
        }
        if (type.isRecord()) {
            requireRecordPairing(type, classId, selection, method);
        }
        Class<?> fieldType = boxed(selection.field().getType());
        Class<?> returnType = boxed(method.getReturnType());
        if (method.getReturnType() == void.class || !fieldType.isAssignableFrom(returnType)) {
            return "The accessor " + method.getName() + " of " + type.getTypeName() + " returns "
                    + method.getReturnType().getTypeName() + " which is incompatible with "
                    + "the backing field " + describe(type, selection.field()) + " of type "
                    + selection.field().getType().getTypeName();
        }
        return null;
    }

    private static void requireRecordPairing(
            Class<?> type, ClassId classId, FieldSelection selection, Method method) {
        for (RecordComponent component : type.getRecordComponents()) {
            if (component.getName().equals(selection.field().getName())
                    && selection.field().getDeclaringClass() == type) {
                if (!component.getAccessor().equals(method)) {
                    throw new SchemaException(
                            ErrorCode.INVALID_SCHEMA_DEFINITION,
                            SchemaRuntime.REGISTER,
                            new SchemaException.Context(null, classId, selection.fieldId()),
                            "The record field " + selection.field().getName() + " of "
                                    + type.getTypeName() + " must be paired with its exact "
                                    + "component accessor " + component.getAccessor().getName()
                                    + ", not " + method.getName(),
                            null);
                }
                return;
            }
        }
    }

    static List<String> omissionSources(Field field, Method accessorMethod) {
        List<String> sources = new ArrayList<>();
        int modifiers = field.getModifiers();
        if (Modifier.isStatic(modifiers)) {
            sources.add("static field");
        }
        if (field.isSynthetic()) {
            sources.add("synthetic field");
        }
        if (Modifier.isTransient(modifiers)) {
            sources.add("Java transient field");
        }
        if (field.isAnnotationPresent(Transient.class)) {
            sources.add("@Transient on field");
        }
        if (accessorMethod != null && accessorMethod.isAnnotationPresent(Transient.class)) {
            sources.add("@Transient on accessor " + accessorMethod.getName());
        }
        return sources;
    }

    static String describe(Class<?> type, Field field) {
        if (field.getDeclaringClass() == type) {
            return field.getName() + " declared by " + type.getTypeName();
        }
        return field.getName() + " declared by " + field.getDeclaringClass().getTypeName()
                + " and inherited by " + type.getTypeName();
    }

    private static Class<?> boxed(Class<?> type) {
        if (!type.isPrimitive()) {
            return type;
        }
        if (type == boolean.class) {
            return Boolean.class;
        }
        if (type == byte.class) {
            return Byte.class;
        }
        if (type == short.class) {
            return Short.class;
        }
        if (type == int.class) {
            return Integer.class;
        }
        if (type == long.class) {
            return Long.class;
        }
        if (type == float.class) {
            return Float.class;
        }
        if (type == double.class) {
            return Double.class;
        }
        if (type == char.class) {
            return Character.class;
        }
        return type;
    }
}
