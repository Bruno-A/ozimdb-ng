package org.ozim.db.internal.engine;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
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
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.OfflineErrorCode;
import org.ozim.db.api.exception.OfflineHistoryException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.HydrationOptions;
import org.ozim.db.api.history.MaterializedHistory;
import org.ozim.db.api.history.ResolvedHistoryTarget;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.api.internal.ModuleOpening;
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
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.schema.runtime.ClassBinding;
import org.ozim.db.internal.schema.runtime.FieldBinding;
import org.ozim.db.internal.schema.runtime.HydratedGraph;
import org.ozim.db.internal.schema.runtime.HydrationContext;
import org.ozim.db.internal.schema.runtime.SchemaRuntime;

/**
 * All-or-nothing Java materialization of one reconstructed historical state.
 *
 * <p>Materialization is a separate explicit operation over the raw state: the
 * supplied {@link org.ozim.db.api.schema.SchemaBindings} must pin every
 * reachable class to the Durable Catalog Binding version visible at the
 * target and map every persisted field of its target descriptor exactly once.
 * Runtime bindings are assembled from those mappings (record components
 * through their canonical accessors, POJO backing fields recovered from the
 * normalized accessor method), the declared module-opening policy is applied
 * through the API-mediated opening, and the shared live hydration engine then
 * evolves stored objects under the supplied upcasters and adapters while
 * preserving identity across the whole graph. Any missing binding, mapping,
 * adapter, upcaster, opening, or constructor failure returns no partial graph.
 * The class loader of the hydration options is never used to locate classes:
 * bound types are exact {@code Class} objects and no binary-name inference
 * occurs.</p>
 */
final class OfflineMaterializer {

    private OfflineMaterializer() {
    }

    static MaterializedHistory materialize(
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            HydrationOptions options) {
        applyModuleOpening(facade, result, target, options);
        Map<ClassId, Map<DurableMigrationStep, Upcaster>> upcasters = OfflineBindingAssembler.upcasters(facade, result, target, options);
        Map<AdapterId, TypeAdapter<?>> adapters = new LinkedHashMap<>();
        for (TypeAdapter<?> adapter : ApiInternals.adapters(options)) {
            adapters.put(adapter.id(), adapter);
        }
        Map<ClassId, SchemaBindingAccess.Input> inputs = OfflineBindingAssembler.bindingInputs(facade, result, target, options);
        OfflineBindingAssembler.requireReachableBound(facade, result, target, inputs);
        Map<ClassId, ClassBinding> bindings = new LinkedHashMap<>();
        for (Oid oid : result.objects().keySet()) {
            ClassId classId = result.objects().get(oid).classId();
            if (!bindings.containsKey(classId)) {
                bindings.put(
                        classId,
                        OfflineBindingAssembler.buildBinding(facade, result, target, inputs.get(classId), adapters));
            }
        }
        Map<Oid, Object> instances = new LinkedHashMap<>();
        Map<Oid, IRObject> migrated = new LinkedHashMap<>();
        HydrationContext context = new HydrationContext() {
            @Override
            public IRObject objectOf(Oid oid) {
                return result.objects().get(oid);
            }

            @Override
            public SchemaDescriptor descriptorOf(ClassId classId, int version) {
                Map<Integer, SchemaDescriptor> versions = result.descriptors().get(classId);
                return versions == null ? null : versions.get(version);
            }

            @Override
            public ClassBinding bindingOf(ClassId classId) {
                return bindings.get(classId);
            }

            @Override
            public Object cachedInstance(Oid oid) {
                return instances.get(oid);
            }

            @Override
            public IRObject cachedObjectOf(Oid oid) {
                return migrated.get(oid);
            }

            @Override
            public int currentVersion(ClassId classId) {
                DurableCatalogBinding binding = result.catalogBindings().get(classId);
                if (binding != null) {
                    return binding.targetVersion();
                }
                Map<Integer, SchemaDescriptor> versions = result.descriptors().get(classId);
                return versions == null || versions.isEmpty()
                        ? 0
                        : Collections.max(versions.keySet());
            }

            @Override
            public List<DurableMigrationPath> migrationPathsOf(ClassId classId) {
                return result.migrationPaths().getOrDefault(classId, List.of());
            }

            @Override
            public Upcaster upcasterOf(ClassId classId, DurableMigrationStep step) {
                Map<DurableMigrationStep, Upcaster> byStep = upcasters.get(classId);
                return byStep == null ? null : byStep.get(step);
            }
        };
        for (Oid oid : result.objects().keySet()) {
            if (instances.containsKey(oid)) {
                continue;
            }
            HydratedGraph graph;
            try {
                graph = SchemaRuntime.hydrateGraphWithInstances(oid, context);
            } catch (SchemaException failure) {
                throw mapSchema(facade, result, target, failure);
            } catch (RuntimeException failure) {
                throw failure(
                        facade,
                        result,
                        target,
                        OfflineErrorCode.FIELD_ACCESS_FAILED,
                        oid,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "A stored object cannot be materialized: " + failure.getMessage(),
                        failure);
            }
            instances.putAll(graph.instances());
            migrated.putAll(graph.objects());
        }
        return ApiInternals.materializedHistory(facade.toHistoricalState(result), instances);
    }

    private static void applyModuleOpening(
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            HydrationOptions options) {
        try {
            ModuleOpening.apply(ApiInternals.moduleOpening(options), facade.provider());
        } catch (SchemaException failure) {
            throw mapSchema(facade, result, target, failure);
        } catch (ConfigurationException failure) {
            throw failure(
                    facade,
                    result,
                    target,
                    OfflineErrorCode.INVALID_SCHEMA_DEFINITION,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    failure.getMessage(),
                    failure);
        }
    }


    // ---- error mapping ----

    static OfflineHistoryException mapSchema(
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            SchemaException failure) {
        OfflineErrorCode code = offlineCode(failure.code());
        SchemaException.Context context = failure.context();
        return new OfflineHistoryException(
                code,
                "materialize",
                new OfflineHistoryException.Context(
                        facade.source(),
                        target,
                        result == null ? null : result.target(),
                        null,
                        null,
                        facade.report(),
                        context == null ? null : context.oid(),
                        context == null ? null : context.classId(),
                        context == null ? null : context.fieldId(),
                        context == null ? null : context.expectedSchemaType(),
                        context == null ? null : context.actualSchemaType(),
                        context == null ? null : context.declaredReferenceTargetClassId(),
                        context == null ? null : context.javaBinaryName(),
                        context == null ? null : context.cyclePath(),
                        context == null ? null : context.sourceVersion(),
                        context == null ? null : context.targetVersion(),
                        context == null ? null : context.upcasterId()),
                failure.getMessage(),
                failure);
    }

    static OfflineErrorCode offlineCode(ErrorCode code) {
        return switch (code) {
            case CLASS_NOT_REGISTERED, CLASS_UNAVAILABLE, INVALID_SCHEMA_DEFINITION, SCHEMA_VERSION_CONFLICT,
                    MIGRATION_REQUIRED, UPCASTER_MISSING, MIGRATION_FAILED, MODULE_NOT_OPEN,
                    AMBIGUOUS_FIELD_BINDING, INCOMPATIBLE_FIELD_TYPE, UNSUPPORTED_GRAPH_CYCLE,
                    FIELD_ACCESS_FAILED, UNSUPPORTED_CONTAINER_VALUE, FINAL_POJO_FIELD_UNSUPPORTED,
                    CONSTRUCTOR_REJECTED, CONSTRUCTOR_NORMALIZATION_UNSUPPORTED, ADAPTER_ROUNDTRIP_MISMATCH,
                    ADAPTER_UNAVAILABLE, ADAPTER_VERSION_MISMATCH ->
                OfflineErrorCode.valueOf(code.name());
            case CORRUPTION_DETECTED -> OfflineErrorCode.VERIFICATION_FAILED;
            case UNSUPPORTED_FIELD_ACCESSOR -> OfflineErrorCode.INVALID_SCHEMA_DEFINITION;
            default -> OfflineErrorCode.FIELD_ACCESS_FAILED;
        };
    }

    static OfflineHistoryException failure(
            EngineOfflineHistory facade,
            OfflineReconstruction.Result result,
            HistoryTarget target,
            OfflineErrorCode code,
            Oid oid,
            ClassId classId,
            FieldId fieldId,
            Integer sourceVersion,
            Integer targetVersion,
            org.ozim.db.api.schema.UpcasterId upcasterId,
            String message,
            Throwable cause) {
        Path source = facade.source();
        return new OfflineHistoryException(
                code,
                "materialize",
                new OfflineHistoryException.Context(
                        source,
                        target,
                        result == null ? null : result.target(),
                        null,
                        null,
                        facade.report(),
                        oid,
                        classId,
                        fieldId,
                        null,
                        null,
                        null,
                        null,
                        null,
                        sourceVersion,
                        targetVersion,
                        upcasterId),
                message,
                cause instanceof InvocationTargetException invocation
                        ? invocation.getTargetException()
                        : cause);
    }
}
