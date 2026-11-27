package org.ozim.db.api.schema;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Immutable durable schema descriptor.
 *
 * <p>Fields are copied and canonically ordered by ascending numeric Field ID.
 * The direct superclass Class ID and informational Java binary name are nullable
 * when the durable value has no such entry.</p>
 */
public record SchemaDescriptor(
        ClassId classId,
        int schemaVersion,
        ClassId superclassClassId,
        String javaBinaryName,
        List<FieldDescriptor> fields) {

    public SchemaDescriptor {
        if (classId == null) {
            throw new IllegalArgumentException("Class ID cannot be null");
        }
        if (schemaVersion <= 0) {
            throw new IllegalArgumentException("Schema version must be positive");
        }
        fields = orderedFields(fields);
    }

    private static List<FieldDescriptor> orderedFields(List<FieldDescriptor> source) {
        if (source == null) {
            throw new IllegalArgumentException("Descriptor fields cannot be null");
        }
        List<FieldDescriptor> copy = new ArrayList<>(source.size());
        Set<FieldId> unique = new HashSet<>();
        for (FieldDescriptor field : source) {
            if (field == null) {
                throw new IllegalArgumentException("Descriptor fields cannot contain null");
            }
            if (!unique.add(field.fieldId())) {
                throw new IllegalArgumentException("Descriptor Field IDs must be unique");
            }
            copy.add(field);
        }
        copy.sort(Comparator.comparing(FieldDescriptor::fieldId));
        return List.copyOf(copy);
    }
}
