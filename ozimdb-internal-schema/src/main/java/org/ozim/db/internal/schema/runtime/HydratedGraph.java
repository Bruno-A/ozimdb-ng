package org.ozim.db.internal.schema.runtime;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.ozim.db.api.Oid;
import org.ozim.db.api.schema.IRObject;

/**
 * The outcome of one graph hydration: the requested root plus every
 * reachable managed instance by OID.
 *
 * <p>The migrated intermediate objects are carried beside the instances so
 * the reading transaction can cache them: a later load of a cached OID at
 * the same target version reuses the migrated form without re-executing any
 * upcaster.</p>
 *
 * @param root the hydrated root instance
 * @param instances every reachable hydrated instance keyed by OID
 * @param objects every reachable migrated intermediate object keyed by OID
 */
public record HydratedGraph(Object root, Map<Oid, Object> instances, Map<Oid, IRObject> objects) {

    /**
     * Creates a hydrated graph without migrated intermediate objects.
     *
     * @param root the hydrated root instance
     * @param instances every reachable hydrated instance keyed by OID
     */
    public HydratedGraph(Object root, Map<Oid, Object> instances) {
        this(root, instances, Map.of());
    }

    /**
     * Validates and defensively copies the hydrated graph.
     *
     * @throws IllegalArgumentException when the root or a map is null
     */
    public HydratedGraph {
        if (root == null) {
            throw new IllegalArgumentException("A hydrated graph requires its root");
        }
        if (instances == null) {
            throw new IllegalArgumentException("A hydrated graph requires its instances");
        }
        instances = Collections.unmodifiableMap(new LinkedHashMap<>(instances));
        objects = objects == null
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(objects));
    }
}
