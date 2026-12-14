package org.ozim.db.internal.schema.runtime;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.ozim.db.api.Oid;

/**
 * The outcome of one graph hydration: the requested root plus every
 * reachable managed instance by OID.
 *
 * @param root the hydrated root instance
 * @param instances every reachable hydrated instance keyed by OID
 */
public record HydratedGraph(Object root, Map<Oid, Object> instances) {

    /**
     * Validates and defensively copies the hydrated graph.
     */
    public HydratedGraph {
        if (root == null) {
            throw new IllegalArgumentException("A hydrated graph requires its root");
        }
        if (instances == null) {
            throw new IllegalArgumentException("A hydrated graph requires its instances");
        }
        instances = Collections.unmodifiableMap(new LinkedHashMap<>(instances));
    }
}

