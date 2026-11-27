package org.ozim.db.api.schema;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.ozim.db.api.adapter.AdapterId;

/**
 * Immutable durable description of one persisted field.
 *
 * <p>The enum vocabulary is copied, checked for uniqueness, and ordered by
 * strict UTF-8 bytes. A custom adapter identity is present exactly when its
 * version is positive.</p>
 */
public record FieldDescriptor(
        FieldId fieldId,
        String name,
        SchemaType type,
        AdapterId adapterId,
        int adapterVersion,
        List<String> enumNames) {

    public FieldDescriptor {
        if (fieldId == null) {
            throw new IllegalArgumentException("Field ID cannot be null");
        }
        if (name == null) {
            throw new IllegalArgumentException("Field name cannot be null");
        }
        if (type == null) {
            throw new IllegalArgumentException("Field schema type cannot be null");
        }
        if (adapterVersion < 0 || (adapterVersion == 0) != (adapterId == null)) {
            throw new IllegalArgumentException(
                    "Adapter identity must be absent exactly when adapter version is zero");
        }
        enumNames = canonicalEnumNames(enumNames);
    }

    private static List<String> canonicalEnumNames(List<String> names) {
        if (names == null) {
            throw new IllegalArgumentException("Enum names cannot be null");
        }
        List<String> copy = new ArrayList<>(names.size());
        Set<String> unique = new HashSet<>();
        for (String name : names) {
            if (name == null) {
                throw new IllegalArgumentException("Enum names cannot contain null");
            }
            if (!StandardCharsets.UTF_8.newEncoder().canEncode(name)) {
                throw new IllegalArgumentException("Enum names must be well-formed Unicode text");
            }
            if (!unique.add(name)) {
                throw new IllegalArgumentException("Enum names must be unique");
            }
            copy.add(name);
        }
        copy.sort(FieldDescriptor::compareUtf8);
        return List.copyOf(copy);
    }

    private static int compareUtf8(String left, String right) {
        byte[] leftBytes = left.getBytes(StandardCharsets.UTF_8);
        byte[] rightBytes = right.getBytes(StandardCharsets.UTF_8);
        int common = Math.min(leftBytes.length, rightBytes.length);
        for (int index = 0; index < common; index++) {
            int comparison = Integer.compare(leftBytes[index] & 0xff, rightBytes[index] & 0xff);
            if (comparison != 0) {
                return comparison;
            }
        }
        return Integer.compare(leftBytes.length, rightBytes.length);
    }

}
