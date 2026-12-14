package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InaccessibleObjectException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.ozim.db.api.Oid;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;

/**
 * The registration runtime of the schema module: explicit descriptor
 * resolution and live runtime binding construction.
 *
 * <p>Registration assigns stable Class IDs and Field IDs, resolves recursive
 * schema types against the retained catalog plus the same registration batch,
 * flattens inherited persisted fields into the concrete descriptor with the
 * direct superclass identity recorded, and validates adapter static
 * contracts without executing adapter code. Exact re-registration rebuilds
 * the candidate descriptor and compares it with the retained one: identical
 * is an idempotent no-op, any drift under the same version fails closed.
 * Evolution of an already-registered Class ID is classified by
 * {@code SchemaEvolution} and resolved here as a publication outcome: a new
 * descriptor version for automatic changes, a binding-only change for pure
 * class renames, no durable change for pure field renames, and
 * {@code MIGRATION_REQUIRED} for migration-required changes without a covering
 * supplied path. Capture and hydration of whole graphs live in {@code GraphCapture} and
 * {@code GraphHydration}; records register through their explicit component
 * backing fields and hydrate through their exact canonical constructors.
 * Constructor shape and reflective accessibility are validated here without
 * executing any constructor. Member omission and persisted-final-field
 * rejection are resolved by {@code OmissionResolver} before any descriptor is
 * built.</p>
 */
public final class SchemaRuntime {

    static final String REGISTER = "register";
    static final String CAPTURE = "persist";
    static final String HYDRATE = "hydrate";

    private SchemaRuntime() {
    }

    /** Registration-time catalog lookup supplied by the engine transaction. */
    public interface RegistrationContext {
        /**
         * Returns the Class ID of one Java class from the retained catalog or
         * this registration batch, or {@code null} when unregistered.
         *
         * @param type the Java class
         * @return its Class ID, or {@code null}
         */
        ClassId classIdOf(Class<?> type);

        /**
         * Returns the current retained or planned descriptor of one Class ID.
         *
         * @param classId the Class ID
         * @return its current descriptor, or {@code null}
         */
        SchemaDescriptor descriptorOf(ClassId classId);

        /**
         * Returns the live runtime binding of one Class ID when one is
         * reconstructed in this catalog generation.
         *
         * @param classId the Class ID
         * @return its binding, or {@code null}
         */
        ClassBinding bindingOf(ClassId classId);

        /**
         * Returns every Field ID retained by any schema version of one Class
         * ID, across the whole retained catalog. Evolution allocates fresh
         * Field IDs above this set and rejects explicit reuse of an ID that an
         * earlier version retired.
         *
         * @param classId the Class ID
         * @return the retained Field IDs, possibly empty
         */
        Set<FieldId> retainedFieldIdsOf(ClassId classId);
    }

    /** Graph-capture lookup and staging supplied by the write transaction. */
    public interface CaptureContext {
        /**
         * Returns the runtime Class ID of one concrete class.
         *
         * @param type the concrete class
         * @return its Class ID, or {@code null} when unregistered
         */
        ClassId classIdOf(Class<?> type);

        /**
         * Returns the current descriptor of one Class ID.
         *
         * @param classId the Class ID
         * @return its current descriptor, or {@code null}
         */
        SchemaDescriptor descriptorOf(ClassId classId);

        /**
         * Returns the live runtime binding of one Class ID.
         *
         * @param classId the Class ID
         * @return its binding, or {@code null}
         */
        ClassBinding bindingOf(ClassId classId);

        /**
         * Allocates the next OID of the capturing transaction.
         *
         * @return the allocated OID
         */
        Oid allocateOid();

        /**
         * Returns the OID already attached to one instance in this transaction.
         *
         * @param instance the managed instance
         * @return its OID, or {@code null} when unattached
         */
        Oid capturedOidOf(Object instance);

        /**
         * Stages one captured object of the graph being captured.
         *
         * @param instance the managed instance
         * @param oid its allocated OID
         * @param object the captured intermediate object
         */
        void registerCaptured(Object instance, Oid oid, IRObject object);

        /**
         * Returns the descriptor of one Class ID at one retained version.
         *
         * @param classId the Class ID
         * @param version the schema version
         * @return its descriptor, or {@code null} when not retained
         */
        SchemaDescriptor descriptorOf(ClassId classId, int version);

        /**
         * Returns one object visible to the writing transaction before the
         * current capture is merged.
         *
         * @param oid the OID
         * @return the intermediate object, or {@code null} when not visible
         */
        IRObject objectOf(Oid oid);
    }

    /** Graph-hydration lookup supplied by the reading transaction. */
    public interface HydrationContext {
        /**
         * Returns one object visible to the reading transaction.
         *
         * @param oid the OID
         * @return the intermediate object, or {@code null} when not visible
         */
        IRObject objectOf(Oid oid);

        /**
         * Returns the retained descriptor of one Class ID and version.
         *
         * @param classId the Class ID
         * @param version the schema version
         * @return the descriptor, or {@code null}
         */
        SchemaDescriptor descriptorOf(ClassId classId, int version);

        /**
         * Returns the live runtime binding of one Class ID.
         *
         * @param classId the Class ID
         * @return its binding, or {@code null}
         */
        ClassBinding bindingOf(ClassId classId);

        /**
         * Returns the instance already hydrated for one OID in the reading
         * transaction, when the transaction caches managed identity across
         * loads.
         *
         * @param oid the OID
         * @return the cached instance, or {@code null} when none is cached
         */
        default Object cachedInstance(Oid oid) {
            return null;
        }

        /**
         * Returns the schema version current for one Class ID in the pinned
         * catalog generation: the hydration target for stored objects of older
         * versions. {@code 0} when the generation retains no such class.
         *
         * @param classId the Class ID
         * @return the current schema version, or {@code 0}
         */
        int currentVersion(ClassId classId);

        /**
         * Returns the durable migration paths retained for one Class ID in the
         * pinned catalog generation, in canonical order.
         *
         * @param classId the Class ID
         * @return the retained paths, possibly empty
         */
        List<DurableMigrationPath> migrationPathsOf(ClassId classId);
    }

    /** The durable publication outcome of one registration resolution. */
    public enum Outcome {
        /** A new descriptor version (with its catalog binding) is published. */
        NEW_DESCRIPTOR,
        /** Only the durable catalog binding changes: a pure class or package rename. */
        BINDING_ONLY,
        /** Nothing durable changes: exact re-registration or a pure field rename. */
        NO_CHANGE
    }

    /**
     * The outcome of one registration resolution: the durable descriptor to
     * publish (or the retained one on exact re-registration), the live runtime
     * binding rebuilt from the current declaration, the publication outcome,
     * and any durable migration paths the registration publishes.
     *
     * @param descriptor the resolved descriptor (the retained one unless a new
     *        version is published)
     * @param binding the reconstructed runtime binding
     * @param outcome the durable publication outcome
     * @param migrationPaths the durable migration paths to publish, empty unless
     *        a migration-required change was supplied an explicit path
     */
    public record ResolvedRegistration(
            SchemaDescriptor descriptor,
            ClassBinding binding,
            Outcome outcome,
            List<DurableMigrationPath> migrationPaths) {

        public ResolvedRegistration {
            Objects.requireNonNull(descriptor, "Resolved descriptor cannot be null");
            Objects.requireNonNull(binding, "Resolved binding cannot be null");
            Objects.requireNonNull(outcome, "Resolved outcome cannot be null");
            migrationPaths = migrationPaths == null ? List.of() : List.copyOf(migrationPaths);
            if (outcome != Outcome.NEW_DESCRIPTOR && !migrationPaths.isEmpty()) {
                throw new IllegalArgumentException("Only a new descriptor publishes migration paths");
            }
        }
    }

    record Candidate(
            List<FieldDescriptor> fields,
            ClassBinding binding,
            ClassId superclassClassId,
            SchemaDescriptor superclassDescriptor,
            Set<FieldId> explicitFieldIds) {
    }

    /**
     * Resolves one explicit declaration to its durable descriptor and runtime
     * binding.
     *
     * @param type the concrete Java class
     * @param classId the resolved durable Class ID
     * @param existing the retained current descriptor, or {@code null} for a new class
     * @param selections the persisted-field selections
     * @param transients the explicit omission declarations
     * @param adapters the adapter declarations resolved by accessor identity or method
     * @param context the registration catalog lookup
     * @return the resolved descriptor (the retained instance on exact
     *     re-registration) and the rebuilt runtime binding
     * @throws IllegalArgumentException when an argument is null
     * @throws SchemaException with {@code INVALID_SCHEMA_DEFINITION},
     *     {@code FINAL_POJO_FIELD_UNSUPPORTED}, {@code MODULE_NOT_OPEN}, or
     *     {@code SCHEMA_VERSION_CONFLICT} when the declaration is unsupported or
     *     drifts from a retained version
     */
    public static ResolvedRegistration register(
            Class<?> type,
            ClassId classId,
            SchemaDescriptor existing,
            List<FieldSelection> selections,
            List<TransientSelection> transients,
            List<AdapterBinding> adapters,
            RegistrationContext context) {
        Objects.requireNonNull(type, "Schema Java type cannot be null");
        Objects.requireNonNull(classId, "Schema Class ID cannot be null");
        Objects.requireNonNull(selections, "Schema field selections cannot be null");
        Objects.requireNonNull(transients, "Transient selections cannot be null");
        Objects.requireNonNull(adapters, "Adapter declarations cannot be null");
        Objects.requireNonNull(context, "Registration context cannot be null");
        requireSupportedModelClass(type, classId);
        Candidate candidate = buildCandidate(
                type, classId, selections, transients, adapters, context, existing);
        if (existing != null) {
            SchemaDescriptor atVersion = new SchemaDescriptor(
                    classId, existing.schemaVersion(), candidate.superclassClassId(),
                    type.getName(), candidate.fields());
            SchemaEvolution.Classification classification =
                    SchemaEvolution.classify(existing, atVersion);
            if (classification.isPureRename()
                    && candidate.explicitFieldIds().containsAll(
                            classification.renamedFieldIds().keySet())) {
                return new ResolvedRegistration(existing, candidate.binding(),
                        SchemaEvolution.renameOutcome(classification), List.of());
            }
            throw drift(classId, driftDetail(atVersion, existing));
        }
        SchemaDescriptor descriptor = new SchemaDescriptor(
                classId, 1, candidate.superclassClassId(), type.getName(), candidate.fields());
        return new ResolvedRegistration(
                descriptor, candidate.binding(), Outcome.NEW_DESCRIPTOR, List.of());
    }

    static Candidate buildCandidate(
            Class<?> type,
            ClassId classId,
            List<FieldSelection> selections,
            List<TransientSelection> transients,
            List<AdapterBinding> adapters,
            RegistrationContext context,
            SchemaDescriptor current) {
        Set<String> declaredFieldNames = new HashSet<>();
        for (FieldSelection selection : selections) {
            requireSupportedSelection(type, classId, selection);
            if (!declaredFieldNames.add(selection.field().getName())) {
                throw invalidDefinition(classId, selection.fieldId(),
                        "The field " + selection.field().getName() + " is declared more than once");
            }
        }
        OmissionResolver.resolve(type, classId, selections, transients, adapters);
        Class<?> superclass = applicationSuperclass(type);
        SchemaDescriptor superclassDescriptor = null;
        ClassId superclassClassId = null;
        if (superclass != null) {
            superclassClassId = context.classIdOf(superclass);
            if (superclassClassId == null) {
                throw invalidDefinition(classId, null,
                        "The direct application superclass " + superclass.getTypeName()
                                + " is not registered; register it in this registration "
                                + "or a retained catalog");
            }
            superclassDescriptor = context.descriptorOf(superclassClassId);
            if (superclassDescriptor == null) {
                throw invalidDefinition(classId, null,
                        "The direct application superclass " + superclass.getTypeName()
                                + " has no retained descriptor");
            }
        }
        ClassBinding superclassBinding = superclassDescriptor == null
                ? null
                : context.bindingOf(superclassDescriptor.classId());
        Map<String, FieldId> currentFieldIdsByName = new LinkedHashMap<>();
        if (current != null) {
            for (FieldDescriptor field : current.fields()) {
                currentFieldIdsByName.put(field.name(), field.fieldId());
            }
        }
        SchemaPlans.Allocation allocation = new SchemaPlans.Allocation(
                currentFieldIdsByName, context.retainedFieldIdsOf(classId));
        List<SchemaPlans.FieldPlan> plans = SchemaPlans.buildPlans(
                type, classId, selections, adapters, context,
                superclassDescriptor, superclassBinding, allocation);
        List<FieldDescriptor> fields = new ArrayList<>(plans.size());
        Map<FieldId, FieldBinding> bindings = new LinkedHashMap<>();
        for (SchemaPlans.FieldPlan plan : plans) {
            fields.add(plan.descriptor());
            bindings.put(plan.descriptor().fieldId(), new FieldBinding(
                    plan.descriptor().fieldId(), plan.field(), plan.accessor(), plan.adapter()));
        }
        ClassBinding binding = new ClassBinding(type, bindings);
        ConstructionValidator.validateConstruction(type, classId, plans);
        Set<FieldId> explicitFieldIds = new HashSet<>();
        for (FieldSelection selection : selections) {
            if (selection.fieldId() != null) {
                explicitFieldIds.add(selection.fieldId());
            }
        }
        return new Candidate(fields, binding, superclassClassId, superclassDescriptor, explicitFieldIds);
    }

    /**
     * Returns the direct application superclass of one class: the nearest
     * superclass that is not {@code Object}, {@code Record}, or a JDK
     * framework class, or {@code null} when there is none.
     *
     * @param type the class
     * @return its direct application superclass, or {@code null}
     */
    public static Class<?> applicationSuperclass(Class<?> type) {
        Class<?> superclass = type.getSuperclass();
        while (superclass != null && superclass != Object.class && superclass != Record.class) {
            String packageName = superclass.getPackageName();
            if (!packageName.startsWith("java.") && !packageName.startsWith("jdk.")) {
                return superclass;
            }
            superclass = superclass.getSuperclass();
        }
        return null;
    }

    /**
     * Captures one managed graph into intermediate objects staged through the
     * context, assigning OIDs to every reachable managed instance.
     *
     * @param root the root instance
     * @param context the capture context of the writing transaction
     * @return the OID of the root
     * @throws IllegalArgumentException when an argument is null
     * @throws SchemaException when the graph cannot be captured canonically
     */
    public static Oid captureGraph(Object root, CaptureContext context) {
        return GraphCapture.captureRoot(root, null, context);
    }

    /**
     * Captures one managed graph with a predetermined root OID (an update).
     *
     * @param root the root instance
     * @param rootOid the existing OID the replacement keeps
     * @param context the capture context of the writing transaction
     * @return the root OID
     * @throws IllegalArgumentException when an argument is null
     * @throws SchemaException when the graph cannot be captured canonically
     */
    public static Oid captureGraph(Object root, Oid rootOid, CaptureContext context) {
        return GraphCapture.captureRoot(root, rootOid, context);
    }

    /**
     * Hydrates one OID and its reachable graph into fresh Java instances.
     *
     * @param root the root OID
     * @param context the hydration context of the reading transaction
     * @return the hydrated root instance
     * @throws IllegalArgumentException when an argument is null
     * @throws SchemaException when the graph cannot be hydrated
     */
    public static Object hydrateGraph(Oid root, HydrationContext context) {
        return GraphHydration.hydrateRoot(root, context).root();
    }

    /**
     * Hydrates one OID and its reachable graph, returning every reachable
     * instance so the reading transaction can preserve managed identity
     * across separate loads.
     *
     * @param root the root OID
     * @param context the hydration context of the reading transaction
     * @return the hydrated graph
     * @throws IllegalArgumentException when an argument is null
     * @throws SchemaException when the graph cannot be hydrated
     */
    public static HydratedGraph hydrateGraphWithInstances(Oid root, HydrationContext context) {
        Objects.requireNonNull(root, "Hydration root OID cannot be null");
        Objects.requireNonNull(context, "Hydration context cannot be null");
        return GraphHydration.hydrateRoot(root, context);
    }

    private static String driftDetail(SchemaDescriptor candidate, SchemaDescriptor existing) {
        if (!Objects.equals(candidate.superclassClassId(), existing.superclassClassId())) {
            return "The direct superclass Class ID changed from " + existing.superclassClassId()
                    + " to " + candidate.superclassClassId();
        }
        if (!Objects.equals(candidate.javaBinaryName(), existing.javaBinaryName())) {
            return "The Java binary name changed from " + existing.javaBinaryName()
                    + " to " + candidate.javaBinaryName();
        }
        int common = Math.min(candidate.fields().size(), existing.fields().size());
        for (int index = 0; index < common; index++) {
            FieldDescriptor candidateField = candidate.fields().get(index);
            FieldDescriptor existingField = existing.fields().get(index);
            if (!candidateField.equals(existingField)) {
                return "The field " + existingField.name() + " changed from " + existingField
                        + " to " + candidateField;
            }
        }
        return "The retained descriptor has " + existing.fields().size()
                + " fields but the declaration resolves to " + candidate.fields().size();
    }

    static void requireSupportedModelClass(Class<?> type, ClassId classId) {
        if (type.isInterface()) {
            throw invalidDefinition(classId, null,
                    "The persisted type " + type.getTypeName() + " must be a class, not an interface");
        }
        // Abstract classes register as superclasses: their descriptors and
        // flattened fields are retained, and instances are always concrete
        // subclasses captured under their own descriptors.
        if (type.isArray() || type.isPrimitive() || type.isEnum()) {
            throw invalidDefinition(classId, null,
                    "The persisted type " + type.getTypeName() + " must be an ordinary class");
        }
    }

    private static void requireSupportedSelection(Class<?> type, ClassId classId, FieldSelection selection) {
        // Structural shape only: omission sources and finality are resolved afterwards by
        // OmissionResolver, which reports every conflict in one atomic failure.
        Field field = selection.field();
        if (!OmissionResolver.declaredInHierarchy(type, field)) {
            throw invalidDefinition(classId, selection.fieldId(),
                    "The field " + field.getName() + " is not declared by " + type.getTypeName()
                            + " or one of its superclasses");
        }
        if (type.isRecord() && !ConstructionValidator.isRecordComponent(type, field)) {
            throw invalidDefinition(classId, selection.fieldId(),
                    "The field " + field.getName() + " is not a record component of "
                            + type.getTypeName());
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static Object apply(FieldAccessor<?, ?> accessor, Object root) {
        return ((FieldAccessor) accessor).apply(root);
    }

    static SchemaException accessFailed(ClassId classId, FieldDescriptor field, String message) {
        return new SchemaException(
                ErrorCode.FIELD_ACCESS_FAILED,
                CAPTURE,
                new SchemaException.Context(null, classId, field.fieldId()),
                "The accessor of field " + field.name() + " failed: " + message,
                null);
    }

    static Object instantiate(Class<?> type, ClassId classId) {
        Constructor<?> constructor;
        try {
            constructor = type.getDeclaredConstructor();
        } catch (NoSuchMethodException exception) {
            throw new SchemaException(
                    ErrorCode.CONSTRUCTOR_REJECTED,
                    HYDRATE,
                    new SchemaException.Context(null, classId, null),
                    "The POJO " + type.getTypeName() + " has no no-arg constructor",
                    exception);
        }
        try {
            constructor.setAccessible(true);
            return constructor.newInstance();
        } catch (InaccessibleObjectException exception) {
            throw notOpen(type, classId, HYDRATE, exception);
        } catch (ReflectiveOperationException exception) {
            throw new SchemaException(
                    ErrorCode.CONSTRUCTOR_REJECTED,
                    HYDRATE,
                    new SchemaException.Context(null, classId, null),
                    "The no-arg constructor of " + type.getTypeName() + " rejected the shell construction",
                    exception);
        }
    }

    static void write(Object instance, Field field, Object value, ClassId classId, FieldId fieldId) {
        try {
            field.setAccessible(true);
            field.set(instance, value);
        } catch (InaccessibleObjectException exception) {
            throw notOpen(field.getDeclaringClass(), classId, HYDRATE, exception);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            throw new SchemaException(
                    ErrorCode.FIELD_ACCESS_FAILED,
                    HYDRATE,
                    new SchemaException.Context(null, classId, fieldId),
                    "The persisted field " + field.getName() + " could not be written: "
                            + exception.getMessage(),
                    exception);
        }
    }

    static SchemaException notOpen(Class<?> type, ClassId classId, String operation, Throwable cause) {
        String packageName = type.getPackageName();
        return new SchemaException(
                ErrorCode.MODULE_NOT_OPEN,
                operation,
                new SchemaException.Context(null, classId, null),
                "The package " + packageName + " of " + type.getTypeName() + " is not open to ozimdb.api. "
                        + "Declare opens " + packageName + " to ozimdb.api in that module.",
                cause);
    }

    static SchemaException adapterFailure(
            String operation, ErrorCode code, ClassId owner, FieldId fieldId,
            String message, Throwable cause) {
        return new SchemaException(
                code,
                operation,
                new SchemaException.Context(null, owner, fieldId),
                message,
                cause);
    }

    static SchemaException invalidDefinition(ClassId classId, FieldId fieldId, String message) {
        return new SchemaException(
                ErrorCode.INVALID_SCHEMA_DEFINITION,
                REGISTER,
                new SchemaException.Context(null, classId, fieldId),
                message,
                null);
    }

    private static SchemaException drift(ClassId classId, String message) {
        return new SchemaException(
                ErrorCode.SCHEMA_VERSION_CONFLICT,
                REGISTER,
                new SchemaException.Context(null, classId, null),
                message + "; a changed declaration requires an explicit schema version",
                null);
    }
}
