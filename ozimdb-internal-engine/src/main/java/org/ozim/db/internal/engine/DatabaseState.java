package org.ozim.db.internal.engine;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.ozim.db.api.Oid;
import org.ozim.db.api.index.IndexCatalog;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaCatalog;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.schema.runtime.ClassBinding;

/**
 * The immutable committed state of one open database.
 *
 * <p>A state is captured by every read transaction and replaced atomically after
 * a durable commit, so a reader never observes a partially applied transaction.
 * The runtime bindings are reconstructed only by explicit registration and are
 * never persisted; the durable descriptors and object records are replayed from
 * the mutation log. The executable upcasters bound for retained durable
 * migration steps are pinned beside the durable paths in the same snapshot:
 * a schema commit that binds (or rebinds) executables affects only snapshots
 * created after it, and a reopened handle starts with none bound until the
 * application supplies them again.</p>
 *
 * <p>The internally pending index definitions are pinned beside the catalog:
 * a definition whose executable semantics are unavailable in this generation
 * (an unregistered full-text tokenizer, or a migration-required key change
 * with no bound executable) stays pending and unprobed, an evolution commit
 * that binds the missing executables completes its rebuild for later
 * snapshots, and a drop removes it from the pending set with the catalog.
 * Pending status is never persisted and never changes a descriptor.</p>
 */
final class DatabaseState {

    private final Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors;
    private final Map<ClassId, DurableCatalogBinding> catalogBindings;
    private final Map<ClassId, List<DurableMigrationPath>> migrationPaths;
    private final Map<ClassId, Map<DurableMigrationStep, Upcaster>> upcasters;
    private final Map<ClassId, ClassBinding> bindings;
    private final Map<Class<?>, ClassId> runtimeBindings;
    private final Map<IndexId, IndexDescriptor> indexes;
    private final java.util.Set<IndexId> pendingIndexes;
    private final Map<Oid, IRObject> objects;
    private final long lastCommittedTransactionId;
    private final byte[] chainHead;

    DatabaseState(
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<ClassId, DurableCatalogBinding> catalogBindings,
            Map<ClassId, List<DurableMigrationPath>> migrationPaths,
            Map<ClassId, Map<DurableMigrationStep, Upcaster>> upcasters,
            Map<ClassId, ClassBinding> bindings,
            Map<Class<?>, ClassId> runtimeBindings,
            Map<IndexId, IndexDescriptor> indexes,
            java.util.Set<IndexId> pendingIndexes,
            Map<Oid, IRObject> objects,
            long lastCommittedTransactionId,
            byte[] chainHead) {
        this.descriptors = copyDescriptors(descriptors);
        this.catalogBindings = Collections.unmodifiableMap(new TreeMap<>(catalogBindings));
        this.migrationPaths = copyMigrationPaths(migrationPaths);
        this.upcasters = copyUpcasters(upcasters);
        this.bindings = Collections.unmodifiableMap(new LinkedHashMap<>(bindings));
        this.runtimeBindings = Collections.unmodifiableMap(new LinkedHashMap<>(runtimeBindings));
        this.indexes = Collections.unmodifiableMap(new TreeMap<>(indexes));
        this.pendingIndexes = Collections.unmodifiableSet(new TreeSet<>(pendingIndexes));
        this.objects = Collections.unmodifiableMap(new TreeMap<>(objects));
        this.lastCommittedTransactionId = lastCommittedTransactionId;
        this.chainHead = chainHead.clone();
    }

    static DatabaseState initial(
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<ClassId, DurableCatalogBinding> catalogBindings,
            Map<ClassId, List<DurableMigrationPath>> migrationPaths,
            Map<ClassId, Map<DurableMigrationStep, Upcaster>> upcasters,
            Map<ClassId, ClassBinding> bindings,
            Map<Class<?>, ClassId> runtimeBindings,
            Map<IndexId, IndexDescriptor> indexes,
            java.util.Set<IndexId> pendingIndexes,
            Map<Oid, IRObject> objects,
            long lastCommittedTransactionId,
            byte[] chainHead) {
        return new DatabaseState(
                descriptors, catalogBindings, migrationPaths, upcasters,
                bindings, runtimeBindings, indexes, pendingIndexes, objects,
                lastCommittedTransactionId, chainHead);
    }

    Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors() {
        return descriptors;
    }

    Map<ClassId, DurableCatalogBinding> catalogBindings() {
        return catalogBindings;
    }

    Map<ClassId, List<DurableMigrationPath>> migrationPaths() {
        return migrationPaths;
    }

    Map<ClassId, Map<DurableMigrationStep, Upcaster>> upcasters() {
        return upcasters;
    }

    Upcaster upcasterOf(ClassId classId, DurableMigrationStep step) {
        Map<DurableMigrationStep, Upcaster> byStep = upcasters.get(classId);
        return byStep == null ? null : byStep.get(step);
    }

    Map<ClassId, ClassBinding> bindings() {
        return bindings;
    }

    Map<Class<?>, ClassId> runtimeBindings() {
        return runtimeBindings;
    }

    Map<IndexId, IndexDescriptor> indexes() {
        return indexes;
    }

    /** Returns the internally pending (unusable) Index IDs pinned by this generation. */
    java.util.Set<IndexId> pendingIndexes() {
        return pendingIndexes;
    }

    IndexCatalog indexCatalog() {
        return ApiInternals.indexCatalog(indexes.values());
    }

    Map<Oid, IRObject> objects() {
        return objects;
    }

    IRObject object(Oid oid) {
        return objects.get(oid);
    }

    SchemaDescriptor descriptor(ClassId classId, int version) {
        Map<Integer, SchemaDescriptor> versions = descriptors.get(classId);
        return versions == null ? null : versions.get(version);
    }

    int currentVersion(ClassId classId) {
        DurableCatalogBinding binding = catalogBindings.get(classId);
        if (binding != null) {
            return binding.targetVersion();
        }
        Map<Integer, SchemaDescriptor> versions = descriptors.get(classId);
        return versions == null || versions.isEmpty()
                ? 0
                : Collections.max(versions.keySet());
    }

    ClassId classId(Class<?> type) {
        return runtimeBindings.get(type);
    }

    ClassBinding binding(ClassId classId) {
        return bindings.get(classId);
    }

    long maximumClassId() {
        return descriptors.isEmpty() ? 0 : Collections.max(descriptors.keySet()).value();
    }

    long lastCommittedTransactionId() {
        return lastCommittedTransactionId;
    }

    byte[] chainHead() {
        return chainHead.clone();
    }

    SchemaCatalog catalog() {
        return ApiInternals.schemaCatalog(descriptors, runtimeBindings, descriptors.keySet());
    }

    static IndexCatalog emptyIndexCatalog() {
        return ApiInternals.indexCatalog(List.of());
    }

    private static Map<ClassId, Map<DurableMigrationStep, Upcaster>> copyUpcasters(
            Map<ClassId, Map<DurableMigrationStep, Upcaster>> source) {
        Map<ClassId, Map<DurableMigrationStep, Upcaster>> copy = new TreeMap<>();
        source.forEach((classId, byStep) ->
                copy.put(classId, Collections.unmodifiableMap(new LinkedHashMap<>(byStep))));
        return Collections.unmodifiableMap(copy);
    }

    private static Map<ClassId, List<DurableMigrationPath>> copyMigrationPaths(
            Map<ClassId, List<DurableMigrationPath>> source) {
        Map<ClassId, List<DurableMigrationPath>> copy = new TreeMap<>();
        for (Map.Entry<ClassId, List<DurableMigrationPath>> entry : source.entrySet()) {
            copy.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        return Collections.unmodifiableMap(copy);
    }

    private static Map<ClassId, Map<Integer, SchemaDescriptor>> copyDescriptors(
            Map<ClassId, Map<Integer, SchemaDescriptor>> source) {
        Map<ClassId, Map<Integer, SchemaDescriptor>> copy = new TreeMap<>();
        for (Map.Entry<ClassId, Map<Integer, SchemaDescriptor>> entry : source.entrySet()) {
            copy.put(entry.getKey(), Collections.unmodifiableMap(new TreeMap<>(entry.getValue())));
        }
        return Collections.unmodifiableMap(copy);
    }
}
