package org.ozim.db.internal.schema.codec;

import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.SchemaDescriptor;

/**
 * One tagged descriptor, current-binding, or migration-path entry of a
 * checkpoint schema block.
 *
 * <p>A descriptor entry carries its retained descriptor; a binding entry
 * carries the Class ID, the target schema version, and the informational Java
 * binary name; a path entry carries its Class ID and retained migration path.
 * The grammar belongs to <em>Schema Value Binary Codec and Adapter
 * Metadata</em>.</p>
 *
 * @param descriptor the retained descriptor of a descriptor entry, otherwise {@code null}
 * @param bindingClassId the bound Class ID of a binding entry, otherwise {@code null}
 * @param bindingTargetVersion the target schema version of a binding entry, otherwise {@code 0}
 * @param bindingJavaBinaryName the informational Java binary name of a binding entry, otherwise {@code null}
 * @param migrationClassId the Class ID of a path entry, otherwise {@code null}
 * @param migrationPath the retained path of a path entry, otherwise {@code null}
 */
public record CheckpointSchemaEntry(
        SchemaDescriptor descriptor,
        ClassId bindingClassId,
        int bindingTargetVersion,
        String bindingJavaBinaryName,
        ClassId migrationClassId,
        DurableMigrationPath migrationPath) {

    /** Creates a descriptor entry. */
    static CheckpointSchemaEntry descriptor(SchemaDescriptor value) {
        return new CheckpointSchemaEntry(value, null, 0, null, null, null);
    }

    /** Creates a current-binding entry. */
    static CheckpointSchemaEntry binding(ClassId classId, int targetVersion, String javaBinaryName) {
        return new CheckpointSchemaEntry(null, classId, targetVersion, javaBinaryName, null, null);
    }

    /** Creates a migration-path entry. */
    static CheckpointSchemaEntry path(ClassId classId, DurableMigrationPath path) {
        return new CheckpointSchemaEntry(null, null, 0, null, classId, path);
    }

    /** Tells whether this entry carries a descriptor. */
    public boolean isDescriptor() {
        return descriptor != null;
    }

    /** Tells whether this entry carries a migration path. */
    public boolean isPath() {
        return migrationPath != null;
    }

    /** Tells whether this entry carries a current catalog binding. */
    public boolean isBinding() {
        return bindingClassId != null;
    }
}
