package org.ozim.db.internal.schema.runtime;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;

/**
 * The compatibility classification of one descriptor pair and the lazy
 * intermediate-representation evolution it authorises.
 *
 * <p>Classification follows the <em>Schema Compatibility Matrix</em>: field
 * addition, removal, and reordering, the top-level {@code int} to {@code long}
 * widening (primitive or boxed), and enum-constant appendices are automatic
 * (**C**); class and field renames are explicit-metadata-only (**R**); every
 * other structural difference — hierarchy, adapter identity or version,
 * reference target, collection or component type, and enum removals or renames —
 * requires migration (**M**). Classification is by stable Field ID, never by
 * name, so it serves both registration-time decisions (candidate against the
 * retained current descriptor) and hydration-time reconciliation (stored
 * descriptor against the snapshot target descriptor).</p>
 */
public final class SchemaEvolution {

    private SchemaEvolution() {
    }

    /**
     * The classified difference between two descriptors of one Class ID.
     *
     * @param binaryNameChanged whether the informational Java binary name changed
     * @param superclassChanged whether the direct superclass Class ID changed
     * @param addedFieldIds Field IDs only in the target descriptor
     * @param removedFieldIds Field IDs only in the source descriptor
     * @param widenedFieldIds Field IDs whose top-level type widened from {@code int} to {@code long}
     * @param enumAppendedFieldIds Field IDs whose enum vocabulary strictly grew
     * @param renamedFieldIds Field IDs whose name changed, mapped to the target name
     * @param hierarchyMovedFieldIds Field IDs that moved between superclass and subclass
     * @param migrationDiffs Field IDs requiring migration, mapped to the reason
     */
    record Classification(
            boolean binaryNameChanged,
            boolean superclassChanged,
            Set<FieldId> addedFieldIds,
            Set<FieldId> removedFieldIds,
            Set<FieldId> widenedFieldIds,
            Set<FieldId> enumAppendedFieldIds,
            Map<FieldId, String> renamedFieldIds,
            Set<FieldId> hierarchyMovedFieldIds,
            Map<FieldId, String> migrationDiffs) {

        Classification {
            addedFieldIds = Set.copyOf(addedFieldIds);
            removedFieldIds = Set.copyOf(removedFieldIds);
            widenedFieldIds = Set.copyOf(widenedFieldIds);
            enumAppendedFieldIds = Set.copyOf(enumAppendedFieldIds);
            renamedFieldIds = Map.copyOf(renamedFieldIds);
            hierarchyMovedFieldIds = Set.copyOf(hierarchyMovedFieldIds);
            migrationDiffs = Map.copyOf(migrationDiffs);
        }

        /** Returns whether any difference requires an explicit migration path. */
        boolean isMigrationRequired() {
            return superclassChanged || !hierarchyMovedFieldIds.isEmpty() || !migrationDiffs.isEmpty();
        }

        /** Returns whether the only differences are renames (class and/or fields). */
        boolean isPureRename() {
            return !superclassChanged
                    && hierarchyMovedFieldIds.isEmpty()
                    && migrationDiffs.isEmpty()
                    && addedFieldIds.isEmpty()
                    && removedFieldIds.isEmpty()
                    && widenedFieldIds.isEmpty()
                    && enumAppendedFieldIds.isEmpty();
        }

        /** Returns whether the descriptors differ in no way at all. */
        boolean isIdentical() {
            return isPureRename() && !binaryNameChanged && renamedFieldIds.isEmpty();
        }
    }

    /**
     * Classifies the evolution from one descriptor to the next descriptor of the
     * same Class ID.
     *
     * @param from the source descriptor
     * @param to the target descriptor
     * @return the classification
     */
    static Classification classify(SchemaDescriptor from, SchemaDescriptor to) {
        return classify(from, to, null, null);
    }

    /**
     * Classifies the evolution from one descriptor to the next, additionally
     * detecting fields that moved between the superclass and the subclass.
     * Flattened descriptors alone cannot show a move (the inherited Field IDs
     * are identical before and after), so the superclass descriptors before
     * and after the change are compared by their Field ID sets: a Field ID
     * that was own and became inherited, or was inherited and became own,
     * moved — and moves are migration-required even when the flattened child
     * descriptor is unchanged.
     *
     * @param from the source descriptor
     * @param to the target descriptor
     * @param superclassBefore the retained superclass descriptor, or {@code null}
     * @param superclassAfter the candidate superclass descriptor, or {@code null}
     * @return the classification
     */
    static Classification classify(
            SchemaDescriptor from, SchemaDescriptor to,
            SchemaDescriptor superclassBefore, SchemaDescriptor superclassAfter) {
        Map<FieldId, FieldDescriptor> fromFields = fieldsById(from);
        Map<FieldId, FieldDescriptor> toFields = fieldsById(to);
        Set<FieldId> added = new LinkedHashSet<>();
        Set<FieldId> removed = new LinkedHashSet<>();
        Set<FieldId> widened = new LinkedHashSet<>();
        Set<FieldId> enumAppended = new LinkedHashSet<>();
        Map<FieldId, String> renamed = new LinkedHashMap<>();
        Map<FieldId, String> migration = new LinkedHashMap<>();
        for (FieldId fieldId : toFields.keySet()) {
            if (!fromFields.containsKey(fieldId)) {
                added.add(fieldId);
            }
        }
        for (Map.Entry<FieldId, FieldDescriptor> entry : fromFields.entrySet()) {
            FieldId fieldId = entry.getKey();
            FieldDescriptor source = entry.getValue();
            FieldDescriptor target = toFields.get(fieldId);
            if (target == null) {
                removed.add(fieldId);
                continue;
            }
            if (!source.type().equals(target.type())) {
                if (isWidening(source.type(), target.type())) {
                    widened.add(fieldId);
                } else {
                    migration.put(fieldId, "type changed from " + source.type() + " to " + target.type());
                }
            }
            if (!Objects.equals(source.adapterId(), target.adapterId())
                    || source.adapterVersion() != target.adapterVersion()) {
                migration.put(fieldId, "adapter identity or version changed from ("
                        + source.adapterId() + ", " + source.adapterVersion() + ") to ("
                        + target.adapterId() + ", " + target.adapterVersion() + ")");
            }
            Set<String> fromNames = new LinkedHashSet<>(source.enumNames());
            Set<String> toNames = new LinkedHashSet<>(target.enumNames());
            if (!fromNames.equals(toNames)) {
                if (toNames.containsAll(fromNames)) {
                    enumAppended.add(fieldId);
                } else {
                    Set<String> missing = new LinkedHashSet<>(fromNames);
                    missing.removeAll(toNames);
                    migration.put(fieldId, "enum constants were removed or renamed: " + missing);
                }
            }
            if (!source.name().equals(target.name())) {
                renamed.put(fieldId, target.name());
            }
        }
        // A crossed pair of "renames" is an identity swap, not a rename: both
        // fields survive and each now carries the other's name, which would
        // transpose their stored values. A rename into the name of a removed
        // field is not a swap and stays a rename.
        for (Map.Entry<FieldId, String> rename : renamed.entrySet()) {
            FieldId fieldId = rename.getKey();
            String newName = rename.getValue();
            for (FieldDescriptor source : fromFields.values()) {
                if (source.fieldId().equals(fieldId) || !source.name().equals(newName)) {
                    continue;
                }
                FieldDescriptor crossed = toFields.get(source.fieldId());
                if (crossed != null && crossed.name().equals(fromFields.get(fieldId).name())) {
                    migration.put(fieldId, "field identity appears swapped with Field ID "
                            + source.fieldId().value() + " (name '" + newName
                            + "'); swaps transpose stored values and require a migration path");
                }
            }
        }
        Set<FieldId> hierarchyMoved = hierarchyMovedFieldIds(
                fromFields.keySet(), toFields.keySet(), superclassBefore, superclassAfter);
        return new Classification(
                !Objects.equals(from.javaBinaryName(), to.javaBinaryName()),
                !Objects.equals(from.superclassClassId(), to.superclassClassId()),
                added, removed, widened, enumAppended, renamed, hierarchyMoved, migration);
    }

    private static Set<FieldId> hierarchyMovedFieldIds(
            Set<FieldId> fromIds,
            Set<FieldId> toIds,
            SchemaDescriptor superclassBefore,
            SchemaDescriptor superclassAfter) {
        Set<FieldId> beforeInherited = fieldIdsOf(superclassBefore);
        Set<FieldId> afterInherited = fieldIdsOf(superclassAfter);
        Set<FieldId> moved = new LinkedHashSet<>();
        for (FieldId fieldId : fromIds) {
            if (!beforeInherited.contains(fieldId) && afterInherited.contains(fieldId)) {
                moved.add(fieldId);
            }
        }
        for (FieldId fieldId : toIds) {
            if (beforeInherited.contains(fieldId) && !afterInherited.contains(fieldId)) {
                moved.add(fieldId);
            }
        }
        return moved;
    }

    private static Set<FieldId> fieldIdsOf(SchemaDescriptor descriptor) {
        if (descriptor == null) {
            return Set.of();
        }
        Set<FieldId> ids = new LinkedHashSet<>();
        for (FieldDescriptor field : descriptor.fields()) {
            ids.add(field.fieldId());
        }
        return ids;
    }

    /**
     * Returns whether the given paths include a direct path covering one
     * version pair.
     *
     * @param paths the retained or supplied paths
     * @param fromVersion the source version
     * @param toVersion the target version
     * @return whether a direct covering path exists
     */
    public static boolean covers(List<DurableMigrationPath> paths, int fromVersion, int toVersion) {
        return paths.stream().anyMatch(path ->
                path.fromVersion() == fromVersion && path.toVersion() == toVersion);
    }

    /**
     * Returns the first migration-required field of a classification, or
     * {@code null} when the difference is not a named field.
     *
     * @param classification the classification
     * @return the first offending Field ID, or {@code null}
     */
    static FieldId firstMigrationField(Classification classification) {
        if (classification.superclassChanged() || !classification.hierarchyMovedFieldIds().isEmpty()) {
            return null;
        }
        return classification.migrationDiffs().keySet().stream()
                .min(java.util.Comparator.comparingLong(FieldId::value))
                .orElse(null);
    }

    /**
     * Validates the shape of supplied bound migration paths before any
     * classification outcome is decided: no duplicate path endpoints, no
     * duplicate stable Upcaster ID within the declaration, and steps that
     * meet exactly between the path endpoints.
     *
     * @param classId the Class ID the paths are declared for
     * @param boundPaths the supplied paths with their executables
     * @throws SchemaException with {@code INVALID_SCHEMA_DEFINITION} when the
     *         supplied paths are malformed
     */
    static void validateSuppliedPathShapes(ClassId classId, List<BoundMigrationPath> boundPaths) {
        Set<Long> endpoints = new HashSet<>();
        Set<String> upcasterIds = new HashSet<>();
        for (BoundMigrationPath bound : boundPaths) {
            DurableMigrationPath path = bound.path();
            long endpoint = ((long) path.fromVersion() << 32) | (path.toVersion() & 0xffff_ffffL);
            if (!endpoints.add(endpoint)) {
                throw SchemaRuntime.invalidDefinition(classId, null,
                        "The migration path " + path.fromVersion() + "->" + path.toVersion()
                                + " is declared more than once");
            }
            int expected = path.fromVersion();
            for (DurableMigrationStep step : path.steps()) {
                if (!upcasterIds.add(step.upcasterId())) {
                    throw SchemaRuntime.invalidDefinition(classId, null,
                            "The upcaster ID " + step.upcasterId()
                                    + " is declared more than once for Class ID " + classId
                                    + "; a stable Upcaster ID names exactly one step");
                }
                if (step.fromVersion() != expected) {
                    throw SchemaRuntime.invalidDefinition(classId, null,
                            "The migration path " + path.fromVersion() + "->" + path.toVersion()
                                    + " has non-adjacent steps at upcaster " + step.upcasterId()
                                    + ": expected a step starting at version " + expected);
                }
                expected = step.toVersion();
            }
            // A zero-step path denotes automatic evolution and carries no
            // steps to meet its endpoints; branch rules decide where it may
            // accompany a registration.
            if (!path.steps().isEmpty() && expected != path.toVersion()) {
                throw SchemaRuntime.invalidDefinition(classId, null,
                        "The migration path " + path.fromVersion() + "->" + path.toVersion()
                                + " ends at version " + expected + " instead of its target");
            }
        }
    }

    /**
     * Returns the publication outcome of a pure-rename classification.
     *
     * @param classification the classification
     * @return {@code BINDING_ONLY} when the binary name changed, else {@code NO_CHANGE}
     */
    static SchemaRuntime.Outcome renameOutcome(Classification classification) {
        return classification.binaryNameChanged()
                ? SchemaRuntime.Outcome.BINDING_ONLY
                : SchemaRuntime.Outcome.NO_CHANGE;
    }

    /**
     * Returns the human-readable detail of the first migration-required
     * difference in a classification, for structured failure messages.
     *
     * @param classification the classification
     * @return the detail text
     */
    static String migrationDetail(Classification classification) {
        if (classification.superclassChanged()) {
            return "the direct superclass Class ID changed";
        }
        if (!classification.hierarchyMovedFieldIds().isEmpty()) {
            return "fields moved between superclass and subclass: "
                    + classification.hierarchyMovedFieldIds();
        }
        FieldId firstField = classification.migrationDiffs().keySet().stream()
                .min(java.util.Comparator.comparingLong(FieldId::value))
                .orElse(null);
        return "field " + firstField.value() + " " + classification.migrationDiffs().get(firstField);
    }

    /**
     * Evolves one stored object to its target descriptor under an automatic
     * classification: surviving values carry over by Field ID (with the
     * {@code int} to {@code long} widening applied), removed fields are dropped,
     * and added fields receive their Java default value.
     *
     * @param stored the object at its stored schema version
     * @param target the descriptor to evolve to
     * @return the evolved object at the target schema version
     */
    static IRObject evolveObject(IRObject stored, SchemaDescriptor target) {
        Map<FieldId, IRValue> fields = new LinkedHashMap<>();
        for (FieldDescriptor field : target.fields()) {
            IRValue value = stored.fields().get(field.fieldId());
            if (value == null) {
                fields.put(field.fieldId(), defaultValue(field.type()));
            } else if (value instanceof IRValue.IntegralValue integral
                    && integral.width() == IRValue.IntegralWidth.INT
                    && isWideningTarget(field.type())) {
                fields.put(field.fieldId(), new IRValue.IntegralValue(IRValue.IntegralWidth.LONG, integral.value()));
            } else {
                fields.put(field.fieldId(), value);
            }
        }
        return new IRObject(stored.classId(), target.schemaVersion(), fields);
    }

    /**
     * Returns the Java default intermediate value of one schema type: the
     * primitive zero value for primitive types and {@code null} for every
     * reference-shaped type.
     *
     * @param type the field type
     * @return the default value
     */
    static IRValue defaultValue(SchemaType type) {
        if (type instanceof SchemaType.PrimitiveType primitive) {
            return switch (primitive) {
                case BOOLEAN -> new IRValue.BooleanValue(false);
                case BYTE -> new IRValue.IntegralValue(IRValue.IntegralWidth.BYTE, 0);
                case SHORT -> new IRValue.IntegralValue(IRValue.IntegralWidth.SHORT, 0);
                case INT -> new IRValue.IntegralValue(IRValue.IntegralWidth.INT, 0);
                case LONG -> new IRValue.IntegralValue(IRValue.IntegralWidth.LONG, 0);
                case FLOAT -> new IRValue.FloatingValue(IRValue.FloatingWidth.FLOAT, 0.0);
                case DOUBLE -> new IRValue.FloatingValue(IRValue.FloatingWidth.DOUBLE, 0.0);
                case CHAR -> new IRValue.IntegralValue(IRValue.IntegralWidth.CHAR, 0);
            };
        }
        return IRValue.NullValue.INSTANCE;
    }

    /** Returns whether the type pair is the automatic {@code int} to {@code long} widening. */
    static boolean isWidening(SchemaType from, SchemaType to) {
        return (from == SchemaType.PrimitiveType.INT && to == SchemaType.PrimitiveType.LONG)
                || (from == SchemaType.BoxedType.INT && to == SchemaType.BoxedType.LONG);
    }

    private static boolean isWideningTarget(SchemaType type) {
        return type == SchemaType.PrimitiveType.LONG || type == SchemaType.BoxedType.LONG;
    }

    private static Map<FieldId, FieldDescriptor> fieldsById(SchemaDescriptor descriptor) {
        Map<FieldId, FieldDescriptor> fields = new TreeMap<>();
        for (FieldDescriptor field : descriptor.fields()) {
            fields.put(field.fieldId(), field);
        }
        return fields;
    }

    /**
     * Resolves one evolved declaration against the retained current descriptor
     * of its Class ID and classifies the change under the Schema Compatibility
     * Matrix.
     *
     * <p>A pure rename (explicit Field IDs for renamed fields, optionally with
     * a class or package rename) publishes no descriptor: {@code BINDING_ONLY}
     * when the binary name changed, otherwise {@code NO_CHANGE}. An automatic
     * change (field addition, removal, or reordering, {@code int} to
     * {@code long} widening, enum appendices) publishes the candidate as
     * {@code newVersion}. A migration-required change publishes only when the
     * supplied durable paths include one covering the current version to
     * {@code newVersion} with adjacent executable steps; otherwise registration
     * fails with {@code MIGRATION_REQUIRED} and publishes nothing.</p>
     *
     * @param type the concrete Java class
     * @param classId the resolved durable Class ID
     * @param current the retained current descriptor to evolve from
     * @param superclassBefore the retained superclass descriptor before this
     *        transaction, or {@code null} when there is none (hierarchy-move detection)
     * @param newVersion the schema version the candidate would publish as
     * @param selections the persisted-field selections
     * @param transients the explicit omission declarations
     * @param adapters the adapter declarations
     * @param boundPaths the migration paths supplied by the declaration, with executables
     * @param context the registration catalog lookup
     * @return the resolved outcome, descriptor, binding, and paths to publish
     * @throws SchemaException with {@code MIGRATION_REQUIRED} for an uncovered
     *         migration-required change, or {@code INVALID_SCHEMA_DEFINITION}
     *         for malformed paths, Field ID reuse, or an unsupported declaration
     */
    public static ResolvedRegistration evolve(
            Class<?> type,
            ClassId classId,
            SchemaDescriptor current,
            SchemaDescriptor superclassBefore,
            int newVersion,
            List<FieldSelection> selections,
            List<TransientSelection> transients,
            List<AdapterBinding> adapters,
            List<BoundMigrationPath> boundPaths,
            SchemaRuntime.RegistrationContext context) {
        Objects.requireNonNull(type, "Schema Java type cannot be null");
        Objects.requireNonNull(classId, "Schema Class ID cannot be null");
        Objects.requireNonNull(current, "Current schema descriptor cannot be null");
        Objects.requireNonNull(selections, "Schema field selections cannot be null");
        Objects.requireNonNull(transients, "Transient selections cannot be null");
        Objects.requireNonNull(adapters, "Adapter declarations cannot be null");
        Objects.requireNonNull(boundPaths, "Bound migration paths cannot be null");
        Objects.requireNonNull(context, "Registration context cannot be null");
        List<DurableMigrationPath> migrationPaths = boundPaths.stream()
                .map(BoundMigrationPath::path)
                .toList();
        validateSuppliedPathShapes(classId, boundPaths);
        if (newVersion <= current.schemaVersion()) {
            throw new IllegalArgumentException(
                    "The evolved schema version must exceed the current version");
        }
        SchemaRuntime.requireSupportedModelClass(type, classId);
        Set<FieldId> retainedIds = context.retainedFieldIdsOf(classId);
        SchemaRuntime.Candidate candidate = SchemaRuntime.buildCandidate(
                type, classId, selections, transients, adapters, context, current);
        SchemaDescriptor candidateDescriptor = new SchemaDescriptor(
                classId, newVersion, candidate.superclassClassId(), type.getName(), candidate.fields());
        SchemaEvolution.Classification classification = SchemaEvolution.classify(
                current, candidateDescriptor, superclassBefore, candidate.superclassDescriptor());
        Set<FieldId> currentIds = new HashSet<>();
        for (FieldDescriptor field : current.fields()) {
            currentIds.add(field.fieldId());
        }
        for (FieldId added : classification.addedFieldIds()) {
            if (retainedIds.contains(added) && !currentIds.contains(added)) {
                throw SchemaRuntime.invalidDefinition(classId, added,
                        "Field ID " + added.value() + " was retained by an earlier schema version "
                                + "of this class; a Field ID is never reused for another field, "
                                + "declare a fresh Field ID");
            }
        }
        if (classification.isPureRename()) {
            // An unchanged or rename-only declaration publishes nothing
            // durable, but it may rebind the executables of retained paths
            // exactly; the caller validates them against the retained
            // durable catalog before staging anything.
            return new ResolvedRegistration(
                    current, candidate.binding(), renameOutcome(classification), List.of(),
                    boundPaths);
        }
        if (!classification.isMigrationRequired()) {
            for (DurableMigrationPath path : migrationPaths) {
                if (!path.steps().isEmpty()) {
                    throw SchemaRuntime.invalidDefinition(classId, null,
                            "The migration path " + path.fromVersion() + "->" + path.toVersion()
                                    + " carries upcaster steps but the change from version "
                                    + current.schemaVersion()
                                    + " is automatically compatible; only a zero-step path "
                                    + "denoting automatic evolution may accompany it");
                }
                if (path.toVersion() != newVersion || path.fromVersion() > current.schemaVersion()) {
                    throw SchemaRuntime.invalidDefinition(classId, null,
                            "The migration path " + path.fromVersion() + "->" + path.toVersion()
                                    + " does not target the schema version being registered");
                }
            }
            return new ResolvedRegistration(
                    candidateDescriptor, candidate.binding(),
                    SchemaRuntime.Outcome.NEW_DESCRIPTOR, migrationPaths, boundPaths);
        }
        validateMigrationPaths(classId, current.schemaVersion(), newVersion, migrationPaths);
        boolean covered = covers(migrationPaths, current.schemaVersion(), newVersion);
        if (!covered) {
            throw migrationRequired(classId, current, newVersion, classification);
        }
        return new ResolvedRegistration(
                candidateDescriptor, candidate.binding(), SchemaRuntime.Outcome.NEW_DESCRIPTOR,
                migrationPaths, boundPaths);
    }

    private static void validateMigrationPaths(
            ClassId classId, int currentVersion, int newVersion,
            List<DurableMigrationPath> migrationPaths) {
        for (DurableMigrationPath path : migrationPaths) {
            if (path.toVersion() != newVersion || path.fromVersion() > currentVersion) {
                throw SchemaRuntime.invalidDefinition(classId, null,
                        "The migration path " + path.fromVersion() + "->" + path.toVersion()
                                + " does not target the schema version being registered");
            }
            if (path.steps().isEmpty()) {
                throw SchemaRuntime.invalidDefinition(classId, null,
                        "The migration path " + path.fromVersion() + "->" + path.toVersion()
                                + " carries no upcaster steps; a zero-step path denotes "
                                + "automatic compatible evolution only");
            }
            int expected = path.fromVersion();
            for (org.ozim.db.internal.schema.codec.DurableMigrationStep step : path.steps()) {
                if (step.fromVersion() != expected) {
                    throw SchemaRuntime.invalidDefinition(classId, null,
                            "The migration path " + path.fromVersion() + "->" + path.toVersion()
                                    + " has non-adjacent steps at upcaster " + step.upcasterId()
                                    + ": expected a step starting at version " + expected);
                }
                expected = step.toVersion();
            }
            if (expected != path.toVersion()) {
                throw SchemaRuntime.invalidDefinition(classId, null,
                        "The migration path " + path.fromVersion() + "->" + path.toVersion()
                                + " ends at version " + expected + " instead of its target");
            }
        }
    }

    private static SchemaException migrationRequired(
            ClassId classId, SchemaDescriptor current, int newVersion,
            SchemaEvolution.Classification classification) {
        String detail = migrationDetail(classification);
        FieldId firstField = classification.superclassChanged()
                        || !classification.hierarchyMovedFieldIds().isEmpty()
                ? null
                : classification.migrationDiffs().keySet().stream()
                        .min(java.util.Comparator.comparingLong(FieldId::value))
                        .orElse(null);
        return new SchemaException(
                ErrorCode.MIGRATION_REQUIRED,
                SchemaRuntime.REGISTER,
                new SchemaException.Context(null, classId, firstField),
                "The schema change from version " + current.schemaVersion() + " to version "
                        + newVersion + " requires an explicit migration path: " + detail
                        + "; supply a MigrationPath covering version " + current.schemaVersion()
                        + " to " + newVersion + " with executable upcasters, or revert the change",
                null);
    }
}
