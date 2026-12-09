package org.ozim.db.internal.schema.runtime;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import org.ozim.db.api.schema.FieldId;

/**
 * The live runtime binding of one registered Java class.
 *
 * <p>It maps the durable Field IDs of one descriptor to the exact Java field
 * and accessor that currently represent them. It is reconstructed from explicit
 * registration and is never persisted.</p>
 *
 * @param type the exact registered Java class
 * @param fields the bindings in ascending Field ID order
 */
public record ClassBinding(Class<?> type, Map<FieldId, FieldBinding> fields) {

    /**
     * Validates and orders the binding.
     *
     * @throws IllegalArgumentException when the type is null or a binding is null
     */
    public ClassBinding {
        if (type == null) {
            throw new IllegalArgumentException("A class binding requires its Java type");
        }
        if (fields == null) {
            throw new IllegalArgumentException("A class binding requires its field bindings");
        }
        Map<FieldId, FieldBinding> ordered = new TreeMap<>();
        for (Map.Entry<FieldId, FieldBinding> entry : fields.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                throw new IllegalArgumentException("A class binding cannot contain null entries");
            }
            if (!entry.getKey().equals(entry.getValue().fieldId())) {
                throw new IllegalArgumentException("A field binding must match its map key");
            }
            ordered.put(entry.getKey(), entry.getValue());
        }
        fields = Collections.unmodifiableMap(new LinkedHashMap<>(ordered));
    }
}
