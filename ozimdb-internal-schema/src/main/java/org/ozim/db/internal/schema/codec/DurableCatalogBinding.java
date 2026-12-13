package org.ozim.db.internal.schema.codec;

import org.ozim.db.api.schema.ClassId;

/**
 * One durable catalog binding: the target schema version current for a Class
 * ID and the informational Java binary name then bound to it.
 *
 * <p>The binding is catalog state published atomically with schema
 * registration; it is not part of any historical descriptor, whose
 * informational name is never rewritten. A pure class or package rename
 * updates only this binding.</p>
 *
 * @param classId the bound Class ID
 * @param targetVersion the schema version the binding targets
 * @param javaBinaryName the informational current binary name, or {@code null}
 */
public record DurableCatalogBinding(ClassId classId, int targetVersion, String javaBinaryName) {

    public DurableCatalogBinding {
        if (classId == null) {
            throw new IllegalArgumentException("Binding Class ID cannot be null");
        }
        if (targetVersion <= 0) {
            throw new IllegalArgumentException("Binding target version must be positive");
        }
    }
}
