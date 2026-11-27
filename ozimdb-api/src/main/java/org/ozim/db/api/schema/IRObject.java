package org.ozim.db.api.schema;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Immutable intermediate representation of one managed object.
 *
 * <p>The field map is copied, null-free, and ordered by ascending numeric Field
 * ID. Logical null field values use {@link IRValue.NullValue}, not Java
 * {@code null}.</p>
 */
public record IRObject(
        ClassId classId,
        int schemaVersion,
        Map<FieldId, IRValue> fields) {

    public IRObject {
        if (classId == null) {
            throw new IllegalArgumentException("Class ID cannot be null");
        }
        if (schemaVersion <= 0) {
            throw new IllegalArgumentException("Schema version must be positive");
        }
        fields = orderedFields(fields);
    }

    private static Map<FieldId, IRValue> orderedFields(Map<FieldId, IRValue> source) {
        if (source == null) {
            throw new IllegalArgumentException("Object fields cannot be null");
        }
        TreeMap<FieldId, IRValue> sorted = new TreeMap<>();
        for (Map.Entry<FieldId, IRValue> entry : source.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                throw new IllegalArgumentException("Object field IDs and values cannot be null");
            }
            sorted.put(entry.getKey(), entry.getValue());
        }
        return Collections.unmodifiableMap(new LinkedHashMap<>(sorted));
    }
}
