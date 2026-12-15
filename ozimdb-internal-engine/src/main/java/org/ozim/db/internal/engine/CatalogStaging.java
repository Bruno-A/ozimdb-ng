package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.schema.runtime.ResolvedRegistration;
import org.ozim.db.internal.schema.runtime.SchemaRuntime;
import org.ozim.db.internal.storage.log.MutationRecord;

/**
 * The write transaction's staged schema catalog: the final descriptor, durable
 * catalog binding, and migration paths per changed Class ID.
 *
 * <p>Publication is net-final against the pre-transaction catalog
 * ({@code base}): each registration replaces what an earlier registration in
 * the same transaction staged, and a sequence ending back at the retained
 * shape (or at a pure rename of it) removes the staged entries again, so one
 * transaction emits at most one net {@code SCHEMA_DEFINE} per Class ID —
 * descriptor plus binding plus any migration paths, or a binding alone for a
 * pure class or package rename.</p>
 */
final class CatalogStaging {

    private final DatabaseState base;
    private final Map<ClassId, SchemaDescriptor> stagedDescriptors = new TreeMap<>();
    private final Map<ClassId, DurableCatalogBinding> stagedCatalogBindings = new TreeMap<>();
    private final Map<ClassId, List<DurableMigrationPath>> stagedMigrationPaths = new TreeMap<>();

    CatalogStaging(DatabaseState base) {
        this.base = base;
    }

    /** Stages one registration outcome; runtime bindings stay with the transaction. */
    void stageRegistration(
            ClassId classId, Class<?> type, ResolvedRegistration registration) {
        boolean bornInTransaction = base.currentVersion(classId) == 0;
        switch (registration.outcome()) {
            case NEW_DESCRIPTOR -> {
                SchemaDescriptor descriptor = registration.descriptor();
                stagedDescriptors.put(classId, descriptor);
                stagedCatalogBindings.put(classId, new DurableCatalogBinding(
                        classId, descriptor.schemaVersion(), descriptor.javaBinaryName()));
                if (registration.migrationPaths().isEmpty()) {
                    stagedMigrationPaths.remove(classId);
                } else {
                    stagedMigrationPaths.put(classId, registration.migrationPaths());
                }
            }
            case BINDING_ONLY -> {
                if (!bornInTransaction) {
                    stagedDescriptors.remove(classId);
                }
                stagedCatalogBindings.put(classId, new DurableCatalogBinding(
                        classId, registration.descriptor().schemaVersion(), type.getName()));
                stagedMigrationPaths.remove(classId);
            }
            case NO_CHANGE -> {
                if (!bornInTransaction) {
                    stagedDescriptors.remove(classId);
                    stagedCatalogBindings.remove(classId);
                }
                stagedMigrationPaths.remove(classId);
            }
        }
    }

    /** Returns the Class IDs with a staged descriptor in this transaction. */
    Set<ClassId> stagedClassIds() {
        return new TreeSet<>(stagedDescriptors.keySet());
    }

    /** Returns the descriptor staged for one Class ID, if any. */
    SchemaDescriptor stagedDescriptor(ClassId classId) {
        return stagedDescriptors.get(classId);
    }

    /** Returns the staged descriptor overlay for application to committed state. */
    Map<ClassId, SchemaDescriptor> descriptorOverlay() {
        return stagedDescriptors;
    }

    /** Returns the descriptor of the pre-transaction catalog current for one Class ID. */
    SchemaDescriptor baseCurrentDescriptor(ClassId classId) {
        int version = base.currentVersion(classId);
        return version == 0 ? null : base.descriptor(classId, version);
    }

    /** Returns the descriptor visible to this transaction at one version. */
    SchemaDescriptor descriptor(ClassId classId, int version) {
        SchemaDescriptor staged = stagedDescriptors.get(classId);
        if (staged != null && staged.schemaVersion() == version) {
            return staged;
        }
        return base.descriptor(classId, version);
    }

    /** Returns the schema version current for one Class ID in this transaction's view. */
    int currentVersion(ClassId classId) {
        DurableCatalogBinding stagedBinding = stagedCatalogBindings.get(classId);
        if (stagedBinding != null) {
            return stagedBinding.targetVersion();
        }
        SchemaDescriptor staged = stagedDescriptors.get(classId);
        return staged != null ? staged.schemaVersion() : base.currentVersion(classId);
    }

    /** Returns every Field ID retained by any version of one Class ID, staged or committed. */
    Set<FieldId> retainedFieldIds(ClassId classId) {
        Set<FieldId> ids = new TreeSet<>();
        Map<Integer, SchemaDescriptor> versions = base.descriptors().get(classId);
        if (versions != null) {
            versions.values().forEach(descriptor ->
                    descriptor.fields().forEach(field -> ids.add(field.fieldId())));
        }
        SchemaDescriptor staged = stagedDescriptors.get(classId);
        if (staged != null) {
            staged.fields().forEach(field -> ids.add(field.fieldId()));
        }
        return ids;
    }

    /** Returns the migration paths retained for one Class ID, staged or committed. */
    List<DurableMigrationPath> retainedMigrationPaths(ClassId classId) {
        List<DurableMigrationPath> retained =
                new ArrayList<>(base.migrationPaths().getOrDefault(classId, List.of()));
        List<DurableMigrationPath> staged = stagedMigrationPaths.get(classId);
        if (staged != null) {
            for (DurableMigrationPath path : staged) {
                if (!containsPath(retained, path)) {
                    retained.add(path);
                }
            }
        }
        return retained;
    }

    /**
     * Returns the informational current binary name bound to one Class ID: the
     * staged catalog binding first, then the committed binding, then the
     * current descriptor. A pure class rename updates the binding while
     * historical descriptors keep their original names.
     */
    String boundBinaryName(ClassId classId) {
        DurableCatalogBinding staged = stagedCatalogBindings.get(classId);
        if (staged != null && staged.javaBinaryName() != null) {
            return staged.javaBinaryName();
        }
        DurableCatalogBinding committed = base.catalogBindings().get(classId);
        if (committed != null && committed.javaBinaryName() != null) {
            return committed.javaBinaryName();
        }
        SchemaDescriptor stagedDescriptor = stagedDescriptors.get(classId);
        if (stagedDescriptor != null) {
            return stagedDescriptor.javaBinaryName();
        }
        SchemaDescriptor current = baseCurrentDescriptor(classId);
        return current == null ? null : current.javaBinaryName();
    }

    /** Returns the net {@code SCHEMA_DEFINE} records this transaction publishes, by Class ID. */
    List<MutationRecord> schemaDefines() {
        List<MutationRecord> records = new ArrayList<>();
        Set<ClassId> schemaClasses = new TreeSet<>();
        schemaClasses.addAll(stagedDescriptors.keySet());
        schemaClasses.addAll(stagedCatalogBindings.keySet());
        schemaClasses.addAll(stagedMigrationPaths.keySet());
        for (ClassId classId : schemaClasses) {
            SchemaDescriptor descriptor = stagedDescriptors.get(classId);
            DurableCatalogBinding binding = stagedCatalogBindings.get(classId);
            List<DurableMigrationPath> paths = stagedMigrationPaths.get(classId);
            int version = descriptor != null ? descriptor.schemaVersion() : binding.targetVersion();
            records.add(new MutationRecord.SchemaDefine(
                    classId.value(),
                    version,
                    SchemaValueCodec.encodeSchemaDefineBody(
                            descriptor, binding,
                            paths == null || paths.isEmpty() ? null : paths)));
        }
        return records;
    }

    /** Returns the descriptor map after applying this transaction's staged descriptors. */
    Map<ClassId, Map<Integer, SchemaDescriptor>> appliedDescriptors() {
        Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors = new TreeMap<>();
        for (Map.Entry<ClassId, Map<Integer, SchemaDescriptor>> entry : base.descriptors().entrySet()) {
            descriptors.put(entry.getKey(), new TreeMap<>(entry.getValue()));
        }
        for (Map.Entry<ClassId, SchemaDescriptor> entry : stagedDescriptors.entrySet()) {
            SchemaDescriptor descriptor = entry.getValue();
            descriptors.computeIfAbsent(entry.getKey(), key -> new TreeMap<>())
                    .put(descriptor.schemaVersion(), descriptor);
        }
        return descriptors;
    }

    /** Returns the catalog bindings after applying this transaction's staged bindings. */
    Map<ClassId, DurableCatalogBinding> appliedCatalogBindings() {
        Map<ClassId, DurableCatalogBinding> bindings = new TreeMap<>(base.catalogBindings());
        bindings.putAll(stagedCatalogBindings);
        return bindings;
    }

    /** Returns the committed migration paths after merging this transaction's staged paths. */
    Map<ClassId, List<DurableMigrationPath>> appliedMigrationPaths() {
        Map<ClassId, List<DurableMigrationPath>> migrationPaths = new TreeMap<>();
        base.migrationPaths().forEach((classId, paths) ->
                migrationPaths.put(classId, new ArrayList<>(paths)));
        for (Map.Entry<ClassId, List<DurableMigrationPath>> entry : stagedMigrationPaths.entrySet()) {
            List<DurableMigrationPath> merged = migrationPaths.computeIfAbsent(
                    entry.getKey(), key -> new ArrayList<>());
            for (DurableMigrationPath path : entry.getValue()) {
                if (!containsPath(merged, path)) {
                    merged.add(path);
                }
            }
            merged.sort(Comparator.comparingInt(DurableMigrationPath::fromVersion)
                    .thenComparingInt(DurableMigrationPath::toVersion));
        }
        return migrationPaths;
    }

    /**
     * Returns the object records for this transaction's staged puts and
     * deletes in ascending OID order, encoded against the descriptor visible
     * at each object's stored version and schema version.
     */
    List<MutationRecord> objectRecords(
            Map<org.ozim.db.api.Oid, org.ozim.db.api.schema.IRObject> puts,
            Map<org.ozim.db.api.Oid, org.ozim.db.api.schema.IRObject> deletes,
            java.util.function.BiFunction<ClassId, Integer, SchemaDescriptor> descriptorLookup) {
        List<MutationRecord> records = new ArrayList<>();
        Set<org.ozim.db.api.Oid> oids = new TreeSet<>(puts.keySet());
        oids.addAll(deletes.keySet());
        for (org.ozim.db.api.Oid oid : oids) {
            org.ozim.db.api.schema.IRObject put = puts.get(oid);
            if (put != null) {
                SchemaDescriptor descriptor =
                        descriptorLookup.apply(put.classId(), put.schemaVersion());
                records.add(new MutationRecord.ObjectPut(
                        oid.value(),
                        put.classId().value(),
                        put.schemaVersion(),
                        descriptor.fields().size(),
                        SchemaValueCodec.encodeObjectPutBody(put, descriptor)));
            } else {
                org.ozim.db.api.schema.IRObject deleted = deletes.get(oid);
                records.add(new MutationRecord.ObjectDelete(
                        oid.value(), deleted.classId().value(), deleted.schemaVersion()));
            }
        }
        return records;
    }

    private static boolean containsPath(List<DurableMigrationPath> paths, DurableMigrationPath candidate) {
        return org.ozim.db.internal.schema.runtime.SchemaEvolution.covers(
                paths, candidate.fromVersion(), candidate.toVersion());
    }
}
