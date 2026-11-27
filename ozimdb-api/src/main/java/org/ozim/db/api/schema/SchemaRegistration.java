package org.ozim.db.api.schema;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;

/**
 * Immutable result of an atomic schema registration.
 *
 * <p>Construction is package-private for the registration/bootstrap milestone.
 * Maps are snapshotted and exposed read-only.</p>
 */
public final class SchemaRegistration {
    private final Map<Class<?>, ClassId> bindings;

    SchemaRegistration() {
        this(Map.of());
    }

    SchemaRegistration(Map<Class<?>, ClassId> bindings) {
        if (bindings == null) {
            throw new IllegalArgumentException("Registration bindings cannot be null");
        }
        Map<Class<?>, ClassId> copy = new LinkedHashMap<>();
        for (Map.Entry<Class<?>, ClassId> entry : bindings.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                throw new IllegalArgumentException("Registration classes and Class IDs cannot be null");
            }
            copy.put(entry.getKey(), entry.getValue());
        }
        this.bindings = Collections.unmodifiableMap(copy);
    }

    public ClassId classId(Class<?> type) {
        if (type == null) {
            throw new IllegalArgumentException("Java type cannot be null");
        }
        ClassId classId = bindings.get(type);
        if (classId == null) {
            throw new SchemaException(
                    ErrorCode.CLASS_NOT_REGISTERED,
                    "classId",
                    new SchemaException.Context(),
                    "Java type is not present in this registration result",
                    null);
        }
        return classId;
    }

    public Set<Class<?>> classes() {
        return Collections.unmodifiableSet(bindings.keySet());
    }

    public Map<Class<?>, ClassId> bindings() {
        return bindings;
    }
}
