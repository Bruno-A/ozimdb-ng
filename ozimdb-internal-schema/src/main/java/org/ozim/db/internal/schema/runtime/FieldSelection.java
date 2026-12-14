package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.FieldId;

/**
 * One persisted-field selection as declared by a schema definition.
 *
 * <p>The Field ID may be absent while a class is first registered; the runtime
 * allocates one and retains it for the life of the class identity. The accessor
 * method is the exact method the accessor reference resolved to during
 * registration, or {@code null} when the accessor identity could not be
 * recovered; it is runtime binding evidence only and is never persisted.</p>
 *
 * @param fieldId the explicitly requested Field ID, or {@code null}
 * @param field the exact backing field
 * @param accessor the registered getter or component accessor
 * @param accessorMethod the resolved accessor method, or {@code null}
 */
public record FieldSelection(
        FieldId fieldId, Field field, FieldAccessor<?, ?> accessor, Method accessorMethod) {

    /**
     * Validates the selection.
     *
     * @throws IllegalArgumentException when the backing field or accessor is null
     */
    public FieldSelection {
        if (field == null) {
            throw new IllegalArgumentException("A persisted-field selection requires its backing field");
        }
        if (accessor == null) {
            throw new IllegalArgumentException("A persisted-field selection requires its accessor");
        }
    }
}
