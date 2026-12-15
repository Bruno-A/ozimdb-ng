package org.ozim.db.internal.engine;

import java.util.List;
import org.ozim.db.api.Oid;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.HydratedGraph;
import org.ozim.db.internal.schema.runtime.HydrationContext;
import org.ozim.db.internal.schema.runtime.SchemaRuntime;

/**
 * Write-transaction hydration: loads one object (with its reachable graph)
 * through the transaction's staged-plus-committed view, evolving stored
 * objects to the transaction's current schema version, and registers the
 * materialized instances in the transaction identity overlay.
 */
final class TransactionHydration {

    private TransactionHydration() {
    }

    static Object hydrate(EngineWriteTransaction transaction, Oid oid, IRObject object, Class<?> type) {
        SchemaDescriptor descriptor = transaction.descriptor(object.classId(), object.schemaVersion());
        ClassBinding binding = transaction.binding(object.classId());
        if (descriptor == null || binding == null) {
            throw EngineFailures.classNotRegistered("get", type);
        }
        HydrationContext hydration = context(transaction);
        HydratedGraph graph = SchemaRuntime.hydrateGraphWithInstances(oid, hydration);
        if (!type.isInstance(graph.root())) {
            throw EngineFailures.entityTypeMismatch("get", oid, type);
        }
        transaction.registerLoaded(graph);
        return graph.root();
    }

    static HydrationContext context(EngineWriteTransaction transaction) {
        return new HydrationContext() {
            @Override
            public IRObject objectOf(Oid candidate) {
                return transaction.visibleObject(candidate);
            }

            @Override
            public SchemaDescriptor descriptorOf(ClassId candidateClassId, int version) {
                return transaction.descriptor(candidateClassId, version);
            }

            @Override
            public ClassBinding bindingOf(ClassId candidateClassId) {
                return transaction.binding(candidateClassId);
            }

            @Override
            public Object cachedInstance(Oid candidate) {
                return transaction.cachedLoaded(candidate);
            }

            @Override
            public IRObject cachedObjectOf(Oid candidate) {
                return transaction.cachedLoadedObject(candidate);
            }

            @Override
            public int currentVersion(ClassId candidateClassId) {
                return transaction.currentVersion(candidateClassId);
            }

            @Override
            public List<DurableMigrationPath> migrationPathsOf(ClassId candidateClassId) {
                return transaction.retainedMigrationPaths(candidateClassId);
            }

            @Override
            public Upcaster upcasterOf(ClassId candidateClassId, DurableMigrationStep step) {
                return transaction.upcasterOf(candidateClassId, step);
            }
        };
    }
}
