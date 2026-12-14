package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;

/**
 * Field-plan construction for schema registration: flattens inherited fields,
 * places explicit and allocated Field IDs, and resolves adapters into durable
 * field descriptors plus runtime bindings.
 *
 * <p>Allocation reproduces the current descriptor's Field ID for a field that
 * keeps its name, so an unchanged declaration rebinds exactly; a genuinely new
 * field allocates fresh above every retained Field ID and never resurrects a
 * retired one. Identity change (a rename) is never inferred here: it needs an
 * explicit Field ID.</p>
 */
final class SchemaPlans {

    private SchemaPlans() {
    }

    record FieldPlan(
            FieldDescriptor descriptor,
            Field field,
            org.ozim.db.api.query.FieldAccessor<?, ?> accessor,
            TypeAdapter<?> adapter,
            java.lang.reflect.Method accessorMethod) {
    }

    /**
     * The allocation inputs of one candidate build: the current descriptor's
     * Field IDs by field name (reproduction) and every retained Field ID of
     * the class (fresh allocation never resurrects one).
     *
     * @param currentFieldIdsByName Field IDs of the current descriptor by Java field name
     * @param retainedFieldIds every Field ID retained by any version of the class
     */
    record Allocation(Map<String, FieldId> currentFieldIdsByName, Set<FieldId> retainedFieldIds) {
    }

    static java.util.List<FieldPlan> buildPlans(
            Class<?> type,
            ClassId classId,
            List<FieldSelection> selections,
            List<AdapterBinding> adapters,
            SchemaRuntime.RegistrationContext context,
            SchemaDescriptor superclassDescriptor,
            ClassBinding superclassBinding,
            Allocation allocation) {
        Map<String, FieldSelection> byName = new LinkedHashMap<>();
        Map<Field, FieldSelection> byField = new LinkedHashMap<>();
        for (FieldSelection selection : selections) {
            byName.put(selection.field().getName(), selection);
            byField.put(selection.field(), selection);
        }
        Map<String, FieldId> currentFieldIdsByName = allocation.currentFieldIdsByName();
        Set<FieldId> retainedFieldIds = allocation.retainedFieldIds();
        List<FieldPlan> plans = new ArrayList<>();
        Set<FieldSelection> consumed = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        Set<AdapterBinding> matchedAdapters = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Long> usedFieldIds = new HashSet<>();
        Set<String> inheritedNames = new HashSet<>();
        if (superclassDescriptor != null) {
            for (FieldDescriptor inherited : superclassDescriptor.fields()) {
                inheritedNames.add(inherited.name());
                FieldBinding superBinding = superclassBinding == null
                        ? null
                        : superclassBinding.fields().get(inherited.fieldId());
                FieldSelection selection = superBinding == null
                        ? null
                        : byField.get(superBinding.field());
                if (selection == null) {
                    FieldSelection named = byName.get(inherited.name());
                    if (named != null && named.field().getDeclaringClass() != type) {
                        selection = named;
                    }
                }
                if (selection != null) {
                    plans.add(inheritedPlan(
                            classId, inherited, selection, adapters, context, matchedAdapters,
                            superBinding));
                    consumed.add(selection);
                } else if (superBinding != null) {
                    plans.add(new FieldPlan(
                            inherited, superBinding.field(), superBinding.accessor(), superBinding.adapter(),
                            superBinding.accessorMethod()));
                } else {
                    throw SchemaRuntime.invalidDefinition(classId, inherited.fieldId(),
                            "The inherited field " + inherited.name()
                                    + " has no runtime binding; declare it explicitly or register "
                                    + "the superclass in this registration");
                }
                usedFieldIds.add(inherited.fieldId().value());
            }
        }
        Set<Long> explicitOwnIds = new HashSet<>();
        for (FieldSelection selection : selections) {
            if (!consumed.contains(selection) && selection.fieldId() != null) {
                long value = selection.fieldId().value();
                if (usedFieldIds.contains(value) || !explicitOwnIds.add(value)) {
                    throw SchemaRuntime.invalidDefinition(classId, selection.fieldId(),
                            "The Field ID " + value + " is declared more than once");
                }
            }
        }
        for (FieldSelection selection : selections) {
            if (consumed.contains(selection)) {
                continue;
            }
            if (inheritedNames.contains(selection.field().getName())) {
                throw SchemaRuntime.invalidDefinition(classId, selection.fieldId(),
                        "The field " + selection.field().getName()
                                + " hides an inherited persisted field; hidden fields fail closed");
            }
            long fieldIdValue;
            if (selection.fieldId() != null) {
                fieldIdValue = selection.fieldId().value();
            } else {
                // Allocation reproduces the current assignment for a field that
                // keeps its name, so an unchanged declaration rebinds exactly;
                // a genuinely new field allocates fresh above every retained
                // Field ID and never resurrects a retired one. Identity change
                // (a rename) is never inferred here: it needs an explicit ID.
                FieldId currentId = currentFieldIdsByName.get(selection.field().getName());
                if (currentId != null
                        && !usedFieldIds.contains(currentId.value())
                        && !explicitOwnIds.contains(currentId.value())) {
                    fieldIdValue = currentId.value();
                } else {
                    fieldIdValue = allocateFieldId(
                            classId, usedFieldIds, explicitOwnIds, retainedFieldIds);
                }
            }
            usedFieldIds.add(fieldIdValue);
            FieldId fieldId = FieldId.of(fieldIdValue);
            AdapterBinding binding = findAdapter(adapters, matchedAdapters, selection);
            if (binding != null) {
                TypeAdapter<?> adapter = binding.adapter();
                SchemaTypeResolver.AdapterContract contract =
                        SchemaTypeResolver.validateAdapter(adapter, classId, fieldId);
                FieldDescriptor descriptor = new FieldDescriptor(
                        fieldId, selection.field().getName(), contract.declaredType(),
                        contract.adapterId(), contract.adapterVersion(), contract.enumNames());
                plans.add(new FieldPlan(descriptor, selection.field(), selection.accessor(), adapter,
                        selection.accessorMethod()));
            } else {
                SchemaTypeResolver.Resolved resolved = SchemaTypeResolver.resolve(
                        selection.field().getGenericType(), context::classIdOf, classId, fieldId);
                FieldDescriptor descriptor = new FieldDescriptor(
                        fieldId, selection.field().getName(), resolved.type(),
                        null, 0, resolved.enumNames());
                plans.add(new FieldPlan(descriptor, selection.field(), selection.accessor(), null,
                        selection.accessorMethod()));
            }
        }
        for (AdapterBinding adapter : adapters) {
            if (!matchedAdapters.contains(adapter)) {
                throw SchemaRuntime.invalidDefinition(classId, null,
                        "An adapter is declared for a field that is not persisted");
            }
        }
        return plans;
    }

    private static AdapterBinding findAdapter(
            List<AdapterBinding> adapters, Set<AdapterBinding> matched, FieldSelection selection) {
        for (AdapterBinding candidate : adapters) {
            if (matched.contains(candidate)) {
                continue;
            }
            if (candidate.accessor() == selection.accessor()
                    || (candidate.accessorMethod() != null
                            && candidate.accessorMethod().equals(selection.accessorMethod()))) {
                matched.add(candidate);
                return candidate;
            }
        }
        return null;
    }

    private static FieldPlan inheritedPlan(
            ClassId classId,
            FieldDescriptor inherited,
            FieldSelection selection,
            List<AdapterBinding> adapters,
            SchemaRuntime.RegistrationContext context,
            Set<AdapterBinding> matchedAdapters,
            FieldBinding superBinding) {
        if (selection.fieldId() != null && !selection.fieldId().equals(inherited.fieldId())) {
            throw SchemaRuntime.invalidDefinition(classId, inherited.fieldId(),
                    "The inherited field " + inherited.name() + " retains Field ID "
                            + inherited.fieldId().value());
        }
        AdapterBinding adapterBinding = findAdapter(adapters, matchedAdapters, selection);
        if (adapterBinding != null) {
            TypeAdapter<?> adapter = adapterBinding.adapter();
            SchemaTypeResolver.AdapterContract contract =
                    SchemaTypeResolver.validateAdapter(adapter, classId, inherited.fieldId());
            boolean matches = inherited.adapterId() != null
                    && inherited.adapterId().equals(contract.adapterId())
                    && inherited.adapterVersion() == contract.adapterVersion()
                    && inherited.type().equals(contract.declaredType())
                    && new HashSet<>(inherited.enumNames()).equals(new HashSet<>(contract.enumNames()));
            if (!matches) {
                throw SchemaRuntime.invalidDefinition(classId, inherited.fieldId(),
                        "The adapter declared for the inherited field " + inherited.name()
                                + " conflicts with its retained identity; adapter changes require "
                                + "a new schema version and an explicit migration path");
            }
            java.lang.reflect.Method method = selection.accessorMethod() != null
                    ? selection.accessorMethod()
                    : (superBinding == null ? null : superBinding.accessorMethod());
            return new FieldPlan(inherited, selection.field(), selection.accessor(), adapter, method);
        }
        SchemaTypeResolver.Resolved resolved = SchemaTypeResolver.resolve(
                selection.field().getGenericType(), context::classIdOf, classId, inherited.fieldId());
        if (!resolved.type().equals(inherited.type())) {
            throw SchemaRuntime.invalidDefinition(classId, inherited.fieldId(),
                    "The inherited field " + inherited.name() + " is retained as " + inherited.type()
                            + " but is declared as " + resolved.type());
        }
        TypeAdapter<?> borrowed = superBinding == null ? null : superBinding.adapter();
        java.lang.reflect.Method method = selection.accessorMethod() != null
                ? selection.accessorMethod()
                : (superBinding == null ? null : superBinding.accessorMethod());
        return new FieldPlan(inherited, selection.field(), selection.accessor(), borrowed, method);
    }

    private static long allocateFieldId(
            ClassId classId, Set<Long> used, Set<Long> explicit, Set<FieldId> retained) {
        long next = 1;
        while (used.contains(next) || explicit.contains(next) || retained.contains(FieldId.of(next))) {
            next++;
        }
        return next;
    }
}
