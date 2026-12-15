package org.ozim.db.internal.schema.runtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.ozim.db.api.Oid;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.api.schema.UpcasterId;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;

/**
 * Executes the migration of one stored object to the snapshot's current schema
 * version during hydration.
 *
 * <p>Chain resolution is deterministic and never searches an ambiguous graph:
 * the candidate edges between two versions are the retained durable migration
 * paths plus one built-in automatic edge between consecutive retained versions
 * whose classification is automatic (an explicit path edge for the same
 * endpoints supersedes the automatic edge). A direct retained path from the
 * stored version to the target version, when one exists, is the path for that
 * pair. Otherwise exactly one viable chain must connect the versions; several
 * viable chains fail with {@code MIGRATION_FAILED} before any step executes,
 * and no viable chain fails with {@code MIGRATION_REQUIRED}. Every executable
 * for the resolved chain is bound before the first step runs, and each step
 * output is validated exactly against its intermediate descriptor — class
 * identity, schema version, exact field set, value types including enum
 * vocabulary and opaque adapter pairs, and canonical codec form — before the
 * next step or any Java construction. Automatic segments, including zero-step
 * paths, evolve by Field ID under an automatic classification.</p>
 */
final class MigrationExecution {

    private MigrationExecution() {
    }

    private record Edge(int fromVersion, int toVersion, DurableMigrationPath path) {
    }

    private sealed interface Resolution permits Resolution.Chain, Resolution.NoChain, Resolution.Ambiguous {

        record Chain(List<Edge> edges) implements Resolution {
        }

        record NoChain() implements Resolution {
        }

        record Ambiguous() implements Resolution {
        }
    }

    static IRObject migrate(
            Oid oid,
            IRObject stored,
            SchemaDescriptor storedDescriptor,
            SchemaDescriptor targetDescriptor,
            HydrationContext context) {
        ClassId classId = stored.classId();
        int sourceVersion = stored.schemaVersion();
        int targetVersion = targetDescriptor.schemaVersion();
        Map<Integer, List<Edge>> outgoing = outgoingEdges(classId, sourceVersion, targetVersion, context);
        Resolution resolution = resolve(sourceVersion, targetVersion, outgoing, new HashMap<>());
        if (resolution instanceof Resolution.NoChain) {
            throw migrationRequired(oid, classId, storedDescriptor, targetDescriptor);
        }
        if (resolution instanceof Resolution.Ambiguous) {
            throw new SchemaException(
                    ErrorCode.MIGRATION_FAILED,
                    SchemaRuntime.HYDRATE,
                    context(oid, classId, sourceVersion, targetVersion, null, null),
                    "Multiple distinct migration chains connect Class ID " + classId
                            + " from schema version " + sourceVersion + " to version " + targetVersion
                            + "; the engine never searches an ambiguous migration graph. Publish a new "
                            + "schema version with a single direct Migration Path from version "
                            + sourceVersion + " to the new target version",
                    null);
        }
        List<Edge> chain = ((Resolution.Chain) resolution).edges();
        Map<DurableMigrationStep, Upcaster> executables = preflight(
                oid, classId, sourceVersion, targetVersion, chain, context);
        IRObject current = stored;
        for (Edge edge : chain) {
            current = executeEdge(oid, classId, edge, current, executables, context);
        }
        return current;
    }

    /**
     * Tells whether the resolved chain from one version to another is purely
     * automatic (built-in automatic edges and zero-step paths only), so stored
     * values evaluate exactly as migrated values would. A chain requiring any
     * executable step, an ambiguous chain, and a missing chain all return
     * {@code false}: executing the migration is then the only way the target
     * values exist, and execution itself reports the precise failure.
     */
    static boolean isAutomaticChain(
            ClassId classId, int sourceVersion, int targetVersion, HydrationContext context) {
        if (sourceVersion == targetVersion) {
            return true;
        }
        Map<Integer, List<Edge>> outgoing = outgoingEdges(classId, sourceVersion, targetVersion, context);
        Resolution resolution = resolve(sourceVersion, targetVersion, outgoing, new HashMap<>());
        if (!(resolution instanceof Resolution.Chain chain)) {
            return false;
        }
        for (Edge edge : chain.edges()) {
            if (edge.path() != null && !edge.path().steps().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static Map<Integer, List<Edge>> outgoingEdges(
            ClassId classId, int sourceVersion, int targetVersion, HydrationContext context) {
        Map<Integer, Map<Integer, Edge>> byFrom = new TreeMap<>();
        for (DurableMigrationPath path : context.migrationPathsOf(classId)) {
            if (path.fromVersion() < sourceVersion || path.toVersion() > targetVersion) {
                continue;
            }
            byFrom.computeIfAbsent(path.fromVersion(), key -> new TreeMap<>())
                    .put(path.toVersion(), new Edge(path.fromVersion(), path.toVersion(), path));
        }
        for (int version = sourceVersion; version < targetVersion; version++) {
            SchemaDescriptor from = context.descriptorOf(classId, version);
            SchemaDescriptor to = context.descriptorOf(classId, version + 1);
            if (from == null || to == null) {
                continue;
            }
            if (SchemaEvolution.classify(from, to).isMigrationRequired()) {
                continue;
            }
            // An explicit retained path for the same endpoints supersedes the
            // built-in automatic edge; they are one edge, not two chains.
            byFrom.computeIfAbsent(version, key -> new TreeMap<>())
                    .putIfAbsent(version + 1, new Edge(version, version + 1, null));
        }
        Map<Integer, List<Edge>> outgoing = new TreeMap<>();
        byFrom.forEach((from, edges) -> outgoing.put(from, List.copyOf(edges.values())));
        return outgoing;
    }

    private static Resolution resolve(
            int version,
            int targetVersion,
            Map<Integer, List<Edge>> outgoing,
            Map<Integer, Resolution> memo) {
        if (version == targetVersion) {
            return new Resolution.Chain(List.of());
        }
        Resolution known = memo.get(version);
        if (known != null) {
            return known;
        }
        List<Edge> candidates = outgoing.getOrDefault(version, List.of());
        Resolution result;
        Edge direct = null;
        for (Edge candidate : candidates) {
            if (candidate.path() != null && candidate.toVersion() == targetVersion) {
                direct = candidate;
                break;
            }
        }
        if (direct != null) {
            // The exactly-one direct path from this source version to the
            // target version is authoritative for the pair.
            result = new Resolution.Chain(List.of(direct));
        } else {
            List<List<Edge>> chains = new ArrayList<>();
            boolean ambiguous = false;
            for (Edge candidate : candidates) {
                Resolution sub = resolve(candidate.toVersion(), targetVersion, outgoing, memo);
                if (sub instanceof Resolution.Chain chain) {
                    List<Edge> edges = new ArrayList<>();
                    edges.add(candidate);
                    edges.addAll(chain.edges());
                    chains.add(List.copyOf(edges));
                } else if (sub instanceof Resolution.Ambiguous) {
                    ambiguous = true;
                }
            }
            if (chains.size() == 1 && !ambiguous) {
                result = new Resolution.Chain(chains.get(0));
            } else if (chains.isEmpty() && !ambiguous) {
                result = new Resolution.NoChain();
            } else {
                result = new Resolution.Ambiguous();
            }
        }
        memo.put(version, result);
        return result;
    }

    private static Map<DurableMigrationStep, Upcaster> preflight(
            Oid oid,
            ClassId classId,
            int sourceVersion,
            int targetVersion,
            List<Edge> chain,
            HydrationContext context) {
        Map<DurableMigrationStep, Upcaster> executables = new LinkedHashMap<>();
        for (Edge edge : chain) {
            if (edge.path() == null) {
                continue;
            }
            for (DurableMigrationStep step : edge.path().steps()) {
                Upcaster upcaster = context.upcasterOf(classId, step);
                if (upcaster == null) {
                    throw new SchemaException(
                            ErrorCode.UPCASTER_MISSING,
                            SchemaRuntime.HYDRATE,
                            context(oid, classId, sourceVersion, targetVersion,
                                    UpcasterId.of(step.upcasterId()), null),
                            "The stored object at OID " + oid.value() + " (Class ID " + classId
                                    + ", schema version " + sourceVersion + ") cannot be migrated to "
                                    + "schema version " + targetVersion + ": no executable upcaster is "
                                    + "bound for step " + step.upcasterId() + " (" + step.fromVersion()
                                    + "->" + step.toVersion() + ") in this catalog generation; supply "
                                    + "the upcaster when registering this class, on exact "
                                    + "re-registration carrying the retained Migration Path, or in a "
                                    + "startup SchemaDefinition carrying the retained path",
                            null);
                }
                executables.put(step, upcaster);
            }
        }
        return executables;
    }

    private static IRObject executeEdge(
            Oid oid,
            ClassId classId,
            Edge edge,
            IRObject current,
            Map<DurableMigrationStep, Upcaster> executables,
            HydrationContext context) {
        SchemaDescriptor edgeTarget = requireDescriptor(oid, classId, edge.toVersion(), context);
        if (edge.path() == null || edge.path().steps().isEmpty()) {
            SchemaDescriptor edgeSource = requireDescriptor(oid, classId, edge.fromVersion(), context);
            if (SchemaEvolution.classify(edgeSource, edgeTarget).isMigrationRequired()) {
                throw migrationFailed(oid, classId, edge.fromVersion(), edge.toVersion(), null, null,
                        "the automatic segment from version " + edge.fromVersion() + " to version "
                                + edge.toVersion() + " is migration-required, so no zero-step path "
                                + "or automatic evolution covers it");
            }
            return SchemaEvolution.evolveObject(current, edgeTarget);
        }
        for (DurableMigrationStep step : edge.path().steps()) {
            Upcaster upcaster = executables.get(step);
            IRObject output;
            try {
                output = upcaster.upgrade(current);
            } catch (RuntimeException failure) {
                throw migrationFailed(oid, classId, step.fromVersion(), step.toVersion(),
                        UpcasterId.of(step.upcasterId()), null,
                        "upcaster " + step.upcasterId() + " threw " + failure.getClass().getSimpleName()
                                + ": " + failure.getMessage(), failure);
            }
            validateStepOutput(oid, classId, step, output, context);
            current = output;
        }
        return current;
    }

    private static void validateStepOutput(
            Oid oid,
            ClassId classId,
            DurableMigrationStep step,
            IRObject output,
            HydrationContext context) {
        UpcasterId upcasterId = UpcasterId.of(step.upcasterId());
        if (output == null) {
            throw migrationFailed(oid, classId, step.fromVersion(), step.toVersion(), upcasterId, null,
                    "upcaster " + step.upcasterId() + " returned null instead of version "
                            + step.toVersion());
        }
        if (!classId.equals(output.classId())) {
            throw migrationFailed(oid, classId, step.fromVersion(), step.toVersion(), upcasterId, null,
                    "upcaster " + step.upcasterId() + " changed the Class ID to " + output.classId()
                            + " instead of " + classId);
        }
        if (output.schemaVersion() != step.toVersion()) {
            throw migrationFailed(oid, classId, step.fromVersion(), step.toVersion(), upcasterId, null,
                    "upcaster " + step.upcasterId() + " returned schema version "
                            + output.schemaVersion() + " instead of its step target version "
                            + step.toVersion());
        }
        SchemaDescriptor stepTarget = requireDescriptor(oid, classId, step.toVersion(), context);
        Set<FieldId> expected = new TreeSet<>();
        for (FieldDescriptor field : stepTarget.fields()) {
            expected.add(field.fieldId());
        }
        Set<FieldId> actual = new TreeSet<>(output.fields().keySet());
        if (!actual.equals(expected)) {
            Set<FieldId> missing = new TreeSet<>(expected);
            missing.removeAll(actual);
            Set<FieldId> extra = new TreeSet<>(actual);
            extra.removeAll(expected);
            FieldId detailField = !missing.isEmpty() ? missing.iterator().next()
                    : extra.iterator().next();
            throw migrationFailed(oid, classId, step.fromVersion(), step.toVersion(), upcasterId,
                    detailField,
                    "upcaster " + step.upcasterId() + " returned fields " + actual
                            + " instead of exactly the fields " + expected + " of schema version "
                            + step.toVersion() + " (missing " + missing + ", unknown " + extra + ")");
        }
        for (FieldDescriptor field : stepTarget.fields()) {
            IRValue value = output.fields().get(field.fieldId());
            if (!GraphCapture.irMatchesType(value, field.type(), field)) {
                throw migrationFailed(oid, classId, step.fromVersion(), step.toVersion(), upcasterId,
                        field.fieldId(),
                        "upcaster " + step.upcasterId() + " returned a value of field "
                                + field.fieldId() + " that does not match the target SchemaType "
                                + field.type() + " of schema version " + step.toVersion());
            }
            if (value instanceof IRValue.OpaqueValue opaque
                    && (field.adapterId() == null
                            || !opaque.adapterId().equals(field.adapterId())
                            || opaque.adapterVersion() != field.adapterVersion())) {
                throw migrationFailed(oid, classId, step.fromVersion(), step.toVersion(), upcasterId,
                        field.fieldId(),
                        "upcaster " + step.upcasterId() + " returned opaque adapter identity ("
                                + opaque.adapterId().value() + ", " + opaque.adapterVersion()
                                + ") instead of the target descriptor identity (" + field.adapterId()
                                + ", " + field.adapterVersion() + ")");
            }
        }
        try {
            SchemaValueCodec.encodeObjectPutBody(output, stepTarget);
        } catch (RuntimeException failure) {
            throw migrationFailed(oid, classId, step.fromVersion(), step.toVersion(), upcasterId, null,
                    "upcaster " + step.upcasterId()
                            + " returned output that is not canonically encodable against schema "
                            + "version " + step.toVersion() + ": " + failure.getMessage(), failure);
        }
    }

    private static SchemaDescriptor requireDescriptor(
            Oid oid, ClassId classId, int version, HydrationContext context) {
        SchemaDescriptor descriptor = context.descriptorOf(classId, version);
        if (descriptor == null) {
            throw new SchemaException(
                    ErrorCode.CORRUPTION_DETECTED,
                    SchemaRuntime.HYDRATE,
                    context(oid, classId, version, version, null, null),
                    "A migration of OID " + oid.value() + " (Class ID " + classId
                            + ") requires schema version " + version + " which is not retained "
                            + "in this catalog generation",
                    null);
        }
        return descriptor;
    }

    private static SchemaException migrationRequired(
            Oid oid, ClassId classId, SchemaDescriptor from, SchemaDescriptor to) {
        SchemaEvolution.Classification classification = SchemaEvolution.classify(from, to);
        String detail = classification.isMigrationRequired()
                ? SchemaEvolution.migrationDetail(classification)
                : "no retained migration path or automatic chain connects these versions";
        return new SchemaException(
                ErrorCode.MIGRATION_REQUIRED,
                SchemaRuntime.HYDRATE,
                context(oid, classId, from.schemaVersion(), to.schemaVersion(), null,
                        SchemaEvolution.firstMigrationField(classification)),
                "The stored object at OID " + oid.value() + " (Class ID " + classId
                        + ", schema version " + from.schemaVersion()
                        + ") cannot be migrated to the current schema version " + to.schemaVersion()
                        + ": " + detail + "; no migration path is retained for this version pair; "
                        + "register an explicit MigrationPath with executable upcasters before "
                        + "evolving the class",
                null);
    }

    private static SchemaException migrationFailed(
            Oid oid,
            ClassId classId,
            int sourceVersion,
            int targetVersion,
            UpcasterId upcasterId,
            FieldId fieldId,
            String detail) {
        return migrationFailed(oid, classId, sourceVersion, targetVersion, upcasterId, fieldId,
                detail, null);
    }

    private static SchemaException migrationFailed(
            Oid oid,
            ClassId classId,
            int sourceVersion,
            int targetVersion,
            UpcasterId upcasterId,
            FieldId fieldId,
            String detail,
            Throwable cause) {
        return new SchemaException(
                ErrorCode.MIGRATION_FAILED,
                SchemaRuntime.HYDRATE,
                context(oid, classId, sourceVersion, targetVersion, upcasterId, fieldId),
                "The stored object at OID " + oid.value() + " (Class ID " + classId + ") failed "
                        + "migration from schema version " + sourceVersion + " to version "
                        + targetVersion + ": " + detail,
                cause);
    }

    private static SchemaException.Context context(
            Oid oid,
            ClassId classId,
            int sourceVersion,
            int targetVersion,
            UpcasterId upcasterId,
            FieldId fieldId) {
        return new SchemaException.Context(
                oid, classId, null, sourceVersion, targetVersion, upcasterId, null, null, null,
                fieldId, null, null, null, null, null, null, null, null, null, null, null, null);
    }
}
