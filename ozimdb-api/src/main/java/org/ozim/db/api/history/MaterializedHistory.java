package org.ozim.db.api.history;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.ozim.db.api.Oid;

/**
 * All-or-nothing Java object view of a {@link HistoricalState}.
 *
 * <p>The map structure is immutable and defensively copied. Domain objects retain
 * their identity and ordinary Java mutability; OZimDB does not deep-copy or freeze
 * them. Construction is package-private for a later engine-owned factory.</p>
 */
public final class MaterializedHistory {
    private final HistoricalState source;
    private final Map<Oid, Object> objects;

    MaterializedHistory(HistoricalState source, Map<Oid, Object> objects) {
        if (source == null) {
            throw new IllegalArgumentException("Materialized source cannot be null");
        }
        this.source = source;
        this.objects = copyObjects(objects);
    }

    /**
     * Returns the class-independent source state.
     *
     * @return a non-null source state
     */
    public HistoricalState source() {
        return source;
    }

    /**
     * Returns materialized domain objects keyed by preserved OID.
     *
     * @return an immutable map
     */
    public Map<Oid, Object> objects() {
        return objects;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof MaterializedHistory history
                && source.equals(history.source)
                && objects.equals(history.objects);
    }

    @Override
    public int hashCode() {
        return Objects.hash(source, objects);
    }

    private static Map<Oid, Object> copyObjects(Map<Oid, Object> objects) {
        if (objects == null) {
            throw new IllegalArgumentException("Objects cannot be null");
        }
        Map<Oid, Object> copy = new LinkedHashMap<>();
        objects.forEach((oid, object) -> {
            if (oid == null || object == null) {
                throw new IllegalArgumentException("Object map keys and values cannot be null");
            }
            copy.put(oid, object);
        });
        return Collections.unmodifiableMap(copy);
    }
}
