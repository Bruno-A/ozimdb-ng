package org.ozim.db.api.index;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;

/**
 * An immutable, class-independent durable index descriptor.
 *
 * <p>Field IDs retain declaration order. A tokenizer ID is present exactly for full-text
 * indexes.</p>
 *
 * @param indexId the structural index identity
 * @param classId the owning model class identity
 * @param kind the index shape
 * @param fieldIds the ordered, immutable field identities
 * @param tokenizerId the full-text tokenizer identity, or null for other kinds
 */
public record IndexDescriptor(
        IndexId indexId,
        ClassId classId,
        IndexKind kind,
        List<FieldId> fieldIds,
        TokenizerId tokenizerId) {

    public IndexDescriptor {
        if (indexId == null || classId == null || kind == null || fieldIds == null) {
            throw new IllegalArgumentException(
                    "Index ID, class ID, kind, and field IDs cannot be null");
        }
        Set<FieldId> uniqueFields = new HashSet<>();
        for (FieldId fieldId : fieldIds) {
            if (fieldId == null) {
                throw new IllegalArgumentException("Index field ID cannot be null");
            }
            if (!uniqueFields.add(fieldId)) {
                throw new IllegalArgumentException("Index Field IDs must be distinct");
            }
        }
        int fieldCount = fieldIds.size();
        if ((kind == IndexKind.SINGLE_FIELD || kind == IndexKind.FULL_TEXT) && fieldCount != 1) {
            throw new IllegalArgumentException(kind + " indexes require exactly one field");
        }
        if (kind == IndexKind.COMPOSITE && (fieldCount < 2 || fieldCount > 32)) {
            throw new IllegalArgumentException("Composite indexes require 2 through 32 fields");
        }
        fieldIds = List.copyOf(fieldIds);
        if (kind == IndexKind.FULL_TEXT) {
            if (tokenizerId == null) {
                throw new IllegalArgumentException("Full-text indexes require a tokenizer ID");
            }
        } else if (tokenizerId != null) {
            throw new IllegalArgumentException("Only full-text indexes accept a tokenizer ID");
        }
    }
}
