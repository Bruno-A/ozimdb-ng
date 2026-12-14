package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.schema.runtime.BoundMigrationPath;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.ResolvedRegistration;
import org.ozim.db.internal.schema.runtime.SchemaRuntime;

/**
 * Startup re-registration of Runtime Java Bindings at database open.
 *
 * <p>Definitions carried by the builder are resolved against the retained
 * catalog reconstructed by replay: every definition must already have a
 * retained descriptor and must reproduce it exactly, pure class or field
 * renames aside (an explicit Class ID binds the renamed Java type and a
 * no-ID definition recovers the Class ID from the durable binding name), and any drift, missing
 * descriptor, or binding conflict (including the same Class ID presented by
 * a different classloader) fails the open before anything is published. A
 * successful resolution publishes only in-memory runtime bindings; no
 * accessor name and no durable record is written.</p>
 */
final class StartupRegistration {

    private StartupRegistration() {
    }

    record Bindings(
            Map<ClassId, ClassBinding> byClassId,
            Map<Class<?>, ClassId> runtimeBindings,
            Map<ClassId, Map<DurableMigrationStep, Upcaster>> upcasters) {
    }

    private record Planned(
            SchemaDefinition definition,
            Class<?> type,
            ClassId classId,
            SchemaRegistrar.RegistrationSelections selections) {
    }

    static Bindings resolve(List<SchemaDefinition> definitions, DatabaseState state) {
        if (definitions.isEmpty()) {
            return new Bindings(Map.of(), Map.of(), Map.of());
        }
        List<Planned> planned = new ArrayList<>();
        Map<Class<?>, ClassId> batchClassIds = new LinkedHashMap<>();
        Set<Class<?>> types = new HashSet<>();
        Set<ClassId> claimed = new HashSet<>();
        for (SchemaDefinition definition : definitions) {
            if (definition == null) {
                throw new IllegalArgumentException("A startup schema definition cannot be null");
            }
            Class<?> type = ApiInternals.schemaDefinitionType(definition);
            if (!types.add(type)) {
                throw EngineFailures.invalidSchemaDefinition(
                        "open", null, null,
                        "The type " + type.getTypeName() + " is startup-registered more than once");
            }
            ClassId classId = resolveStartupClassId(definition, type, claimed, batchClassIds, state);
            if (!claimed.add(classId)) {
                throw EngineFailures.invalidSchemaDefinition(
                        "open", classId, null,
                        "Two startup definitions resolve to the same Class ID " + classId
                                + "; conflicting classloader or module bindings fail atomically");
            }
            batchClassIds.put(type, classId);
            planned.add(new Planned(
                    definition, type, classId,
                    SchemaRegistrar.selections(definition, type, classId, "open")));
        }
        Map<ClassId, ResolvedRegistration> resolved = new HashMap<>();
        SchemaRuntime.RegistrationContext context = startupContext(batchClassIds, resolved, state);
        List<Planned> remaining = new ArrayList<>(planned);
        while (!remaining.isEmpty()) {
            boolean progress = false;
            for (Planned plan : List.copyOf(remaining)) {
                Class<?> superclass = SchemaRuntime.applicationSuperclass(plan.type());
                if (superclass != null
                        && batchClassIds.containsKey(superclass)
                        && !resolved.containsKey(batchClassIds.get(superclass))) {
                    continue;
                }
                int version = state.currentVersion(plan.classId());
                SchemaDescriptor existing = version == 0 ? null : state.descriptor(plan.classId(), version);
                if (existing == null) {
                    throw EngineFailures.invalidSchemaDefinition(
                            "open", plan.classId(), null,
                            "The startup schema " + plan.type().getTypeName()
                                    + " has no retained descriptor; register the class in a write "
                                    + "transaction before using it as a startup binding");
                }
                // A startup definition may bind the executables of a retained
                // path by carrying it exactly; a path that was never retained
                // or whose steps drifted fails the open atomically.
                SchemaRegistrar.requireBoundPathsRetained(
                        plan.classId(),
                        plan.selections().boundMigrationPaths(),
                        state.migrationPaths().getOrDefault(plan.classId(), List.of()),
                        "open");
                resolved.put(plan.classId(), SchemaRuntime.register(
                        plan.type(), plan.classId(), existing,
                        plan.selections().fields(), plan.selections().transients(),
                        plan.selections().adapters(), plan.selections().boundMigrationPaths(),
                        context));
                remaining.remove(plan);
                progress = true;
            }
            if (!progress) {
                Planned stuck = remaining.get(0);
                throw EngineFailures.invalidSchemaDefinition(
                        "open", stuck.classId(), null,
                        "The superclass startup registration of " + stuck.type().getTypeName()
                                + " is incomplete in this startup batch");
            }
        }
        Map<ClassId, ClassBinding> byClassId = new LinkedHashMap<>();
        Map<Class<?>, ClassId> runtimeBindings = new LinkedHashMap<>();
        Map<ClassId, Map<DurableMigrationStep, Upcaster>> upcasters = new LinkedHashMap<>();
        for (Planned plan : planned) {
            byClassId.put(plan.classId(), resolved.get(plan.classId()).binding());
            runtimeBindings.put(plan.type(), plan.classId());
            for (BoundMigrationPath bound : plan.selections().boundMigrationPaths()) {
                Map<DurableMigrationStep, Upcaster> byStep = upcasters.computeIfAbsent(
                        plan.classId(), key -> new LinkedHashMap<>());
                for (DurableMigrationStep step : bound.path().steps()) {
                    Upcaster upcaster = bound.upcasterFor(step);
                    if (upcaster != null) {
                        byStep.put(step, upcaster);
                    }
                }
            }
        }
        return new Bindings(byClassId, runtimeBindings, upcasters);
    }

    private static SchemaRuntime.RegistrationContext startupContext(
            Map<Class<?>, ClassId> batchClassIds,
            Map<ClassId, ResolvedRegistration> resolved,
            DatabaseState state) {
        return new SchemaRuntime.RegistrationContext() {
            @Override
            public ClassId classIdOf(Class<?> type) {
                ClassId batch = batchClassIds.get(type);
                if (batch != null) {
                    return batch;
                }
                ClassId bound = state.classId(type);
                return bound != null ? bound : uniqueRetainedClassId(type, state, batchClassIds);
            }

            @Override
            public SchemaDescriptor descriptorOf(ClassId classId) {
                ResolvedRegistration registration = resolved.get(classId);
                if (registration != null) {
                    return registration.descriptor();
                }
                int version = state.currentVersion(classId);
                return version == 0 ? null : state.descriptor(classId, version);
            }

            @Override
            public ClassBinding bindingOf(ClassId classId) {
                ResolvedRegistration registration = resolved.get(classId);
                return registration != null ? registration.binding() : state.binding(classId);
            }

            @Override
            public Set<org.ozim.db.api.schema.FieldId> retainedFieldIdsOf(ClassId classId) {
                Set<org.ozim.db.api.schema.FieldId> ids = new TreeSet<>();
                Map<Integer, SchemaDescriptor> versions = state.descriptors().get(classId);
                if (versions != null) {
                    versions.values().forEach(descriptor ->
                            descriptor.fields().forEach(field -> ids.add(field.fieldId())));
                }
                return ids;
            }
        };
    }

    private static ClassId resolveStartupClassId(
            SchemaDefinition definition,
            Class<?> type,
            Set<ClassId> claimed,
            Map<Class<?>, ClassId> batchClassIds,
            DatabaseState state) {
        ClassId requested = ApiInternals.schemaDefinitionClassId(definition);
        if (requested != null) {
            // An explicit Class ID is the identity mapping itself: a class or
            // package renamed since the database was written startup-binds
            // under its new name, and the resolution that follows verifies the
            // declaration still reproduces the retained descriptor (pure
            // renames aside), failing the open atomically on any drift.
            return requested;
        }
        ClassId byName = uniqueRetainedClassId(type, state, batchClassIds, claimed);
        if (byName != null) {
            return byName;
        }
        throw EngineFailures.invalidSchemaDefinition(
                "open", null, null,
                "The startup schema " + type.getTypeName()
                        + " has no retained descriptor; register the class in a write "
                        + "transaction before using it as a startup binding");
    }

    private static ClassId uniqueRetainedClassId(
            Class<?> type, DatabaseState state, Map<Class<?>, ClassId> batchClassIds) {
        return uniqueRetainedClassId(type, state, batchClassIds, Set.of());
    }

    private static ClassId uniqueRetainedClassId(
            Class<?> type,
            DatabaseState state,
            Map<Class<?>, ClassId> batchClassIds,
            Set<ClassId> claimed) {
        ClassId match = null;
        Set<ClassId> candidates = new TreeSet<>(state.descriptors().keySet());
        candidates.addAll(batchClassIds.values());
        for (ClassId classId : candidates) {
            if (claimed.contains(classId)) {
                continue;
            }
            int version = state.currentVersion(classId);
            SchemaDescriptor descriptor = version == 0 ? null : state.descriptor(classId, version);
            DurableCatalogBinding binding = state.catalogBindings().get(classId);
            String boundName = binding != null && binding.javaBinaryName() != null
                    ? binding.javaBinaryName()
                    : descriptor == null ? null : descriptor.javaBinaryName();
            if (type.getName().equals(boundName)) {
                if (match != null) {
                    throw EngineFailures.invalidSchemaDefinition(
                            "open", classId, null,
                            "More than one Class ID retains the Java binary name " + type.getName());
                }
                match = classId;
            }
        }
        return match;
    }
}
