package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Field;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.FieldId;

/**
 * One persisted field of a live runtime binding.
 *
 * <p>The accessor reads the value during capture; the backing field receives it
 * during hydration. Neither is durable identity: the durable descriptor carries
 * only the Field ID and schema type.</p>
 *
 * @param fieldId the stable Field ID
 * @param field the exact backing field
 * @param accessor the registered getter or component accessor
 * @param adapter the executable custom adapter of the field, or {@code null} for a built-in mapping
 */
public record FieldBinding(
        FieldId fieldId, Field field, FieldAccessor<?, ?> accessor, TypeAdapter<?> adapter) {

    /**
     * Validates the binding.
     *
     * @throws IllegalArgumentException when an identity, field, or accessor is null
     */
    public FieldBinding {
        if (fieldId == null) {
            throw new IllegalArgumentException("A field binding requires its Field ID");
        }
        if (field == null) {
            throw new IllegalArgumentException("A field binding requires its backing field");
        }
        if (accessor == null) {
            throw new IllegalArgumentException("A field binding requires its accessor");
        }
    }
}
