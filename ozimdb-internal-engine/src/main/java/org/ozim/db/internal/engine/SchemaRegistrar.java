package org.ozim.db.internal.engine;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.api.internal.RawAccessorToken;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.MigrationPath;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaRegistration;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.schema.accessor.AccessorNormalizer;
import org.ozim.db.internal.schema.accessor.AccessorToken;
import org.ozim.db.internal.schema.runtime.AdapterBinding;
import org.ozim.db.internal.schema.runtime.BoundMigrationPath;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.FieldSelection;
import org.ozim.db.internal.schema.runtime.ResolvedRegistration;
import org.ozim.db.internal.schema.runtime.SchemaEvolution;
import org.ozim.db.internal.schema.runtime.SchemaRuntime;
import org.ozim.db.internal.schema.runtime.TransientSelection;

/**
 * Explicit atomic schema registration for one write transaction.
 *
 * <p>Registration first assigns every Class ID of the batch, then resolves
 * descriptors in superclass order against the retained catalog plus the
 * batch, and only then stages anything: a failed definition leaves the
 * transaction overlay untouched. Class IDs resolve from the explicit
 * declaration, the runtime binding, a unique retained binary name, or the
 * next free positive identity; Field IDs are assigned by the schema runtime
 * with inherited identities retained.</p>
 */
final class SchemaRegistrar {

    private final EngineWriteTransaction transaction;

    SchemaRegistrar(EngineWriteTransaction transaction) {
        this.transaction = transaction;
    }

    record RegistrationSelections(
            List<FieldSelection> fields,
            List<TransientSelection> transients,
            List<AdapterBinding> adapters,
            List<DurableMigrationPath> migrationPaths,
            List<BoundMigrationPath> boundMigrationPaths) {
    }

    private record PlannedDefinition(
            SchemaDefinition definition,
            Class<?> type,
            ClassId classId,
            RegistrationSelections selections) {
    }

    SchemaRegistration register(SchemaDefinition... definitions) {
        transaction.requireActive("register");
        transaction.requireWritable();
        if (definitions == null || definitions.length == 0) {
            throw new IllegalArgumentException("A schema registration requires at least one definition");
        }
        List<PlannedDefinition> metas = new ArrayList<>(definitions.length);
        Map<Class<?>, ClassId> batchClassIds = new LinkedHashMap<>();
        Set<Class<?>> types = new HashSet<>();
        Set<ClassId> claimed = new HashSet<>();
        long nextClassId = maximumClassId();
        for (SchemaDefinition definition : definitions) {
            if (definition == null) {
                throw new IllegalArgumentException("A schema definition cannot be null");
            }
            Class<?> type = ApiInternals.schemaDefinitionType(definition);
            if (!types.add(type)) {
                throw EngineFailures.invalidSchemaDefinition(
                        "register", null, null, "The type " + type.getTypeName() + " is registered more than once");
            }
            ClassId classId = resolveRegistrationClassId(definition, type, claimed, nextClassId, batchClassIds);
            if (!claimed.add(classId)) {
                throw EngineFailures.invalidSchemaDefinition(
                        "register", classId, null,
                        "Two definitions of this registration resolve to the same Class ID");
            }
            nextClassId = Math.max(nextClassId, classId.value());
            batchClassIds.put(type, classId);
            metas.add(new PlannedDefinition(definition, type, classId, selections(definition, type, classId, "register")));
        }
        Map<ClassId, ResolvedRegistration> resolved = new HashMap<>();
        SchemaRuntime.RegistrationContext context = registrationContext(batchClassIds, resolved);
        List<PlannedDefinition> remaining = new ArrayList<>(metas);
        while (!remaining.isEmpty()) {
            boolean progress = false;
            for (PlannedDefinition meta : List.copyOf(remaining)) {
                Class<?> superclass = SchemaRuntime.applicationSuperclass(meta.type());
                if (superclass != null
                        && batchClassIds.containsKey(superclass)
                        && !resolved.containsKey(batchClassIds.get(superclass))) {
                    continue;
                }
                SchemaDescriptor baseCurrent = transaction.baseCurrentDescriptor(meta.classId());
                SchemaDescriptor staged = transaction.stagedDescriptor(meta.classId());
                ResolvedRegistration registration;
                if (baseCurrent == null && staged == null) {
                    registration = SchemaRuntime.register(
                            meta.type(), meta.classId(), null,
                            meta.selections().fields(), meta.selections().transients(),
                            meta.selections().adapters(), meta.selections().boundMigrationPaths(),
                            context);
                } else {
                    // Net-final publication: classification always compares against
                    // the pre-transaction current descriptor, and one transaction
                    // mints at most one new version above it.
                    SchemaDescriptor current = baseCurrent != null ? baseCurrent : staged;
                    SchemaDescriptor superclassBefore = current.superclassClassId() == null
                            ? null
                            : transaction.baseCurrentDescriptor(current.superclassClassId());
                    int newVersion = current.schemaVersion() + 1;
                    registration = SchemaEvolution.evolve(
                            meta.type(), meta.classId(), current, superclassBefore, newVersion,
                            meta.selections().fields(), meta.selections().transients(),
                            meta.selections().adapters(), meta.selections().boundMigrationPaths(),
                            context);
                    if (baseCurrent == null
                            && registration.outcome() == SchemaRuntime.Outcome.NEW_DESCRIPTOR) {
                        throw EngineFailures.invalidSchemaDefinition(
                                "register", meta.classId(), null,
                                "The class " + meta.type().getTypeName()
                                        + " was first registered in this transaction; commit that "
                                        + "registration before evolving it structurally in the same "
                                        + "transaction");
                    }
                }
                // Executable re-supply on a registration that publishes no new
                // descriptor must match a retained durable path exactly,
                // steps included; validated here, before staging, like the
                // retained-path identity check below.
                if (registration.outcome() != SchemaRuntime.Outcome.NEW_DESCRIPTOR) {
                    requireBoundPathsRetained(
                            meta.classId(),
                            meta.selections().boundMigrationPaths(),
                            transaction.retainedMigrationPaths(meta.classId()),
                            "register");
                }
                // Retained-path identity is validated here, before anything in
                // this registration call is staged, so a late failure cannot
                // publish a partial multi-class batch.
                for (DurableMigrationPath path : registration.migrationPaths()) {
                    boolean retained = SchemaEvolution.covers(
                            transaction.retainedMigrationPaths(meta.classId()),
                            path.fromVersion(), path.toVersion());
                    if (retained) {
                        throw EngineFailures.invalidSchemaDefinition(
                                "register", meta.classId(), null,
                                "The migration path " + path.fromVersion() + "->" + path.toVersion()
                                        + " is already retained for this Class ID; published path "
                                        + "identities are immutable");
                    }
                }
                resolved.put(meta.classId(), registration);
                remaining.remove(meta);
                progress = true;
            }
            if (!progress) {
                PlannedDefinition stuck = remaining.get(0);
                throw EngineFailures.invalidSchemaDefinition(
                        "register", stuck.classId(), null,
                        "The superclass registration of " + stuck.type().getTypeName()
                                + " is incomplete in this registration");
            }
        }
        Map<Class<?>, ClassId> bindings = new LinkedHashMap<>();
        for (PlannedDefinition meta : metas) {
            ResolvedRegistration registration = resolved.get(meta.classId());
            transaction.stageRegistration(meta.classId(), meta.type(), registration);
            bindings.put(meta.type(), meta.classId());
        }
        return ApiInternals.schemaRegistration(bindings);
    }

    /**
     * Requires every supplied bound path to match a retained durable path
     * exactly — endpoints and step identities — for a registration or startup
     * binding that publishes no new descriptor. Shared by write-transaction
     * re-registration and startup registration so both bind executables under
     * the same rule; published path identities are immutable, so a supplied
     * path that was never retained, or whose steps drifted, fails the whole
     * batch (or the open) before anything is staged or published.
     */
    static void requireBoundPathsRetained(
            ClassId classId,
            List<BoundMigrationPath> boundPaths,
            List<DurableMigrationPath> retainedPaths,
            String operation) {
        for (BoundMigrationPath bound : boundPaths) {
            DurableMigrationPath path = bound.path();
            boolean exact = retainedPaths.stream().anyMatch(retained ->
                    retained.fromVersion() == path.fromVersion()
                            && retained.toVersion() == path.toVersion()
                            && retained.steps().equals(path.steps()));
            if (exact) {
                continue;
            }
            boolean endpointRetained = retainedPaths.stream().anyMatch(retained ->
                    retained.fromVersion() == path.fromVersion()
                            && retained.toVersion() == path.toVersion());
            String detail = endpointRetained
                    ? "its steps do not match the retained step identities for versions "
                            + path.fromVersion() + "->" + path.toVersion()
                    : "no retained migration path connects versions " + path.fromVersion()
                            + "->" + path.toVersion() + " for this Class ID";
            throw EngineFailures.invalidSchemaDefinition(
                    operation, classId, null,
                    "The supplied migration path " + path.fromVersion() + "->" + path.toVersion()
                            + " cannot bind executables because " + detail
                            + "; published path identities are immutable, so supply the exact "
                            + "retained path or omit the path");
        }
    }

    private SchemaRuntime.RegistrationContext registrationContext(
            Map<Class<?>, ClassId> batchClassIds,
            Map<ClassId, ResolvedRegistration> resolved) {
        return new SchemaRuntime.RegistrationContext() {
            @Override
            public ClassId classIdOf(Class<?> type) {
                ClassId batch = batchClassIds.get(type);
                if (batch != null) {
                    return batch;
                }
                ClassId bound = transaction.resolveClassId(type);
                return bound != null ? bound : uniqueRetainedClassId(type);
            }

            @Override
            public SchemaDescriptor descriptorOf(ClassId classId) {
                ResolvedRegistration registration = resolved.get(classId);
                if (registration != null) {
                    return registration.descriptor();
                }
                int version = transaction.currentVersion(classId);
                return version == 0 ? null : transaction.descriptor(classId, version);
            }

            @Override
            public ClassBinding bindingOf(ClassId classId) {
                ResolvedRegistration registration = resolved.get(classId);
                return registration != null ? registration.binding() : transaction.binding(classId);
            }

            @Override
            public Set<FieldId> retainedFieldIdsOf(ClassId classId) {
                return transaction.retainedFieldIds(classId);
            }
        };
    }

    static RegistrationSelections selections(
            SchemaDefinition definition, Class<?> type, ClassId classId, String operation) {
        List<FieldSelection> selections = new ArrayList<>();
        Set<String> names = new HashSet<>();
        int fieldCount = ApiInternals.schemaDefinitionFieldCount(definition);
        int count = fieldCount + ApiInternals.schemaDefinitionRenameCount(definition);
        for (int index = 0; index < count; index++) {
            boolean rename = index >= fieldCount;
            int selectionIndex = rename ? index - fieldCount : index;
            FieldId fieldId = rename
                    ? ApiInternals.schemaDefinitionRenameFieldId(definition, selectionIndex)
                    : ApiInternals.schemaDefinitionFieldId(definition, selectionIndex);
            Field field = rename
                    ? ApiInternals.schemaDefinitionRenameField(definition, selectionIndex)
                    : ApiInternals.schemaDefinitionField(definition, selectionIndex);
            FieldAccessor<?, ?> accessor = rename
                    ? ApiInternals.schemaDefinitionRenameAccessor(definition, selectionIndex)
                    : ApiInternals.schemaDefinitionAccessor(definition, selectionIndex);
            Method accessorMethod;
            if (field == null) {
                if (!type.isRecord()) {
                    throw EngineFailures.invalidSchemaDefinition(
                            operation, classId, fieldId,
                            "An accessor-only selection is a record component; "
                                    + "declare the persisted POJO field with field(Field, FieldAccessor).");
                }
                RecordComponent component = AccessorNormalizer.resolveRecordComponent(
                        type, captureToken(accessor, operation), operation);
                field = componentField(type, component, classId, fieldId, operation);
                accessorMethod = component.getAccessor();
            } else {
                accessorMethod = resolveBestEffort(type, accessor, operation);
            }
            if (!names.add(field.getName())) {
                throw EngineFailures.invalidSchemaDefinition(
                        operation, classId, fieldId,
                        "The field " + field.getName() + " is selected more than once");
            }
            selections.add(new FieldSelection(fieldId, field, accessor, accessorMethod));
        }
        List<TransientSelection> transients = new ArrayList<>();
        int transientCount = ApiInternals.schemaDefinitionTransientCount(definition);
        for (int index = 0; index < transientCount; index++) {
            Field transientField = ApiInternals.schemaDefinitionTransientField(definition, index);
            FieldAccessor<?, ?> transientAccessor =
                    ApiInternals.schemaDefinitionTransientAccessor(definition, index);
            Method transientMethod;
            if (transientField == null) {
                if (!type.isRecord()) {
                    throw EngineFailures.invalidSchemaDefinition(
                            operation, classId, null,
                            "An accessor-only transientField is invalid in the MVP; declare the backing field");
                }
                RecordComponent component = AccessorNormalizer.resolveRecordComponent(
                        type, captureToken(transientAccessor, operation), operation);
                transientField = componentField(type, component, classId, null, operation);
                transientMethod = component.getAccessor();
            } else {
                transientMethod = resolveBestEffort(type, transientAccessor, operation);
            }
            transients.add(new TransientSelection(transientField, transientAccessor, transientMethod));
        }
        List<AdapterBinding> adapters = new ArrayList<>();
        IdentityHashMap<FieldAccessor<?, ?>, Boolean> adapterAccessors = new IdentityHashMap<>();
        Set<Method> adapterMethods = new HashSet<>();
        int adapterCount = ApiInternals.schemaDefinitionAdapterCount(definition);
        for (int index = 0; index < adapterCount; index++) {
            FieldAccessor<?, ?> accessor = ApiInternals.schemaDefinitionAdapterAccessor(definition, index);
            TypeAdapter<?> adapter = ApiInternals.schemaDefinitionAdapter(definition, index);
            Method accessorMethod = resolveBestEffort(type, accessor, operation);
            boolean duplicate = adapterAccessors.put(accessor, Boolean.TRUE) != null
                    || (accessorMethod != null && !adapterMethods.add(accessorMethod));
            if (duplicate) {
                throw EngineFailures.invalidSchemaDefinition(
                        operation, classId, null,
                        "An adapter is declared more than once for the same field accessor");
            }
            adapters.add(new AdapterBinding(accessor, adapter, accessorMethod));
        }
        List<DurableMigrationPath> migrationPaths = new ArrayList<>();
        List<BoundMigrationPath> boundMigrationPaths = new ArrayList<>();
        Set<String> upcasterIds = new HashSet<>();
        int migrationCount = ApiInternals.schemaDefinitionMigrationCount(definition);
        for (int index = 0; index < migrationCount; index++) {
            MigrationPath path = ApiInternals.schemaDefinitionMigration(definition, index);
            ClassId pathClassId = ApiInternals.migrationClassId(path);
            if (!classId.equals(pathClassId)) {
                throw EngineFailures.invalidSchemaDefinition(
                        operation, classId, null,
                        "The migration path " + ApiInternals.migrationFromVersion(path)
                                + "->" + ApiInternals.migrationToVersion(path)
                                + " is declared for Class ID " + pathClassId
                                + " but this definition is Class ID " + classId);
            }
            List<DurableMigrationStep> steps = new ArrayList<>();
            List<Upcaster> executables = new ArrayList<>();
            for (Upcaster upcaster : ApiInternals.migrationSteps(path)) {
                if (upcaster.id() == null) {
                    throw EngineFailures.invalidSchemaDefinition(
                            operation, classId, null,
                            "An upcaster of migration path " + ApiInternals.migrationFromVersion(path)
                                    + "->" + ApiInternals.migrationToVersion(path)
                                    + " returned a null Upcaster ID; every step requires a stable ID");
                }
                if (!upcasterIds.add(upcaster.id().value())) {
                    throw EngineFailures.invalidSchemaDefinition(
                            operation, classId, null,
                            "The upcaster ID " + upcaster.id().value()
                                    + " is declared more than once for Class ID " + classId
                                    + "; a stable Upcaster ID names exactly one step");
                }
                if (!classId.equals(upcaster.classId())) {
                    throw EngineFailures.invalidSchemaDefinition(
                            operation, classId, null,
                            "The upcaster " + upcaster.id().value()
                                    + " is declared for Class ID " + upcaster.classId()
                                    + " but this definition is Class ID " + classId);
                }
                if (upcaster.fromVersion() <= 0 || upcaster.toVersion() <= upcaster.fromVersion()) {
                    throw EngineFailures.invalidSchemaDefinition(
                            operation, classId, null,
                            "The upcaster " + upcaster.id().value() + " declares versions "
                                    + upcaster.fromVersion() + "->" + upcaster.toVersion()
                                    + "; a step must strictly increase in version");
                }
                steps.add(new DurableMigrationStep(
                        upcaster.id().value(), upcaster.fromVersion(), upcaster.toVersion()));
                executables.add(upcaster);
            }
            DurableMigrationPath durable = new DurableMigrationPath(
                    ApiInternals.migrationFromVersion(path),
                    ApiInternals.migrationToVersion(path),
                    steps);
            migrationPaths.add(durable);
            boundMigrationPaths.add(new BoundMigrationPath(durable, executables));
        }
        return new RegistrationSelections(
                selections, transients, adapters, migrationPaths, boundMigrationPaths);
    }

    private static AccessorToken captureToken(FieldAccessor<?, ?> accessor, String operation) {
        RawAccessorToken raw = ApiInternals.captureAccessor(accessor, operation);
        return new AccessorToken(
                raw.implementationClass(),
                raw.methodName(),
                raw.methodSignature(),
                raw.instantiatedMethodType(),
                raw.invocationKind(),
                raw.capturedCount(),
                raw.capturingClass());
    }

    private static Method resolveBestEffort(Class<?> owner, FieldAccessor<?, ?> accessor, String operation) {
        AccessorToken token;
        try {
            token = captureToken(accessor, operation);
        } catch (RuntimeException failure) {
            // Identity unrecoverable (plain lambda or closed callsite package): Field-aware
            // declarations still govern by field-level markers alone.
            return null;
        }
        // A captured token that does not resolve, or resolves ambiguously, fails registration:
        // the caller demonstrably supplied a method reference that is not this owner's accessor.
        return AccessorNormalizer.resolveMethod(owner, token, operation);
    }

    private static Field componentField(
            Class<?> type, RecordComponent component, ClassId classId, FieldId fieldId, String operation) {
        try {
            return type.getDeclaredField(component.getName());
        } catch (NoSuchFieldException exception) {
            throw EngineFailures.invalidSchemaDefinition(
                    operation, classId, fieldId,
                    "The record component " + component.getName() + " of " + type.getTypeName()
                            + " has no backing field");
        }
    }

    private ClassId resolveRegistrationClassId(
            SchemaDefinition definition, Class<?> type, Set<ClassId> claimed, long nextClassId,
            Map<Class<?>, ClassId> batchClassIds) {
        ClassId requested = ApiInternals.schemaDefinitionClassId(definition);
        if (requested != null) {
            // An explicit Class ID is the identity mapping itself: class and
            // package renames rebind it to the new Java type, and the schema
            // runtime's structural classification decides what may follow.
            return requested;
        }
        ClassId bound = transaction.resolveClassId(type);
        if (bound != null) {
            return bound;
        }
        ClassId byName = uniqueClassIdByName(type, claimed, batchClassIds);
        if (byName != null) {
            return byName;
        }
        long candidate = nextClassId;
        while (classIdExists(ClassId.of(candidate + 1), batchClassIds)
                || claimed.contains(ClassId.of(candidate + 1))) {
            candidate++;
        }
        return ClassId.of(candidate + 1);
    }

    private ClassId uniqueClassIdByName(
            Class<?> type, Set<ClassId> claimed, Map<Class<?>, ClassId> batchClassIds) {
        ClassId match = null;
        for (ClassId classId : allClassIds(batchClassIds)) {
            if (claimed.contains(classId)) {
                continue;
            }
            if (type.getName().equals(transaction.boundBinaryName(classId))) {
                if (match != null) {
                    throw EngineFailures.invalidSchemaDefinition(
                            "register", classId, null,
                            "More than one Class ID retains the Java binary name " + type.getName());
                }
                match = classId;
            }
        }
        return match;
    }

    private ClassId uniqueRetainedClassId(Class<?> type) {
        return uniqueClassIdByName(type, Set.of(), Map.of());
    }

    private Set<ClassId> allClassIds(Map<Class<?>, ClassId> batchClassIds) {
        Set<ClassId> classIds = new TreeSet<>(transaction.baseState().descriptors().keySet());
        classIds.addAll(transaction.stagedClassIds());
        classIds.addAll(batchClassIds.values());
        return classIds;
    }

    private boolean classIdExists(ClassId classId, Map<Class<?>, ClassId> batchClassIds) {
        return transaction.baseState().descriptors().containsKey(classId)
                || transaction.stagedClassIds().contains(classId)
                || batchClassIds.containsValue(classId);
    }

    private long maximumClassId() {
        long maximum = transaction.baseState().maximumClassId();
        for (ClassId classId : transaction.stagedClassIds()) {
            maximum = Math.max(maximum, classId.value());
        }
        return maximum;
    }
}
