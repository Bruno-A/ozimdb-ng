package org.ozim.db.internal.schema.codec;

import java.util.List;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.SchemaDescriptor;

/**
 * The decoded content of one {@code SCHEMA_DEFINE} payload.
 *
 * <p>At least one change kind is present: a descriptor body, a catalog
 * binding body, and migration paths each appear only when their change flag
 * was set. A binding-only change is a pure class or package rename and
 * carries no descriptor.</p>
 *
 * @param classId the payload Class ID
 * @param schemaVersion the payload schema version (the binding target when a binding is present)
 * @param descriptor the descriptor body, or {@code null} when absent
 * @param binding the catalog binding body, or {@code null} when absent
 * @param migrationPaths the migration paths, empty when the flag was absent
 */
public record DecodedSchemaDefine(
        ClassId classId,
        int schemaVersion,
        SchemaDescriptor descriptor,
        DurableCatalogBinding binding,
        List<DurableMigrationPath> migrationPaths) {

    public DecodedSchemaDefine {
        if (classId == null) {
            throw new IllegalArgumentException("Decoded Class ID cannot be null");
        }
        if (schemaVersion <= 0) {
            throw new IllegalArgumentException("Decoded schema version must be positive");
        }
        if (descriptor == null && binding == null) {
            throw new IllegalArgumentException("A decoded define carries a descriptor or a binding");
        }
        if (descriptor != null
                && (!descriptor.classId().equals(classId) || descriptor.schemaVersion() != schemaVersion)) {
            throw new IllegalArgumentException("Descriptor identity does not match the payload identity");
        }
        if (binding != null
                && (!binding.classId().equals(classId) || binding.targetVersion() != schemaVersion)) {
            throw new IllegalArgumentException("Binding identity does not match the payload identity");
        }
        migrationPaths = migrationPaths == null ? List.of() : List.copyOf(migrationPaths);
    }
}
