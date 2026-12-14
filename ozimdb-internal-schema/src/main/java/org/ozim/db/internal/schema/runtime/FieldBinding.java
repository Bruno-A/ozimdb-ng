package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.query.FieldAccessor;
import org.ozim.db.api.schema.FieldId;

/**
 * One persisted field of a live runtime binding.
 *
 * <p>The accessor reads the value during capture; the backing field receives it
 * during hydration. Neither is durable identity: the durable descriptor carries
 * only the Field ID and schema type. The accessor method is the exact method the
 * registered accessor resolved to at registration (or {@code null} when its identity
 * could not be recovered); query binding matches a captured field reference against
 * it to recover the exact Field ID.</p>
 *
 * @param fieldId the stable Field ID
 * @param field the exact backing field
 * @param accessor the registered getter or component accessor
 * @param adapter the executable custom adapter of the field, or {@code null} for a built-in mapping
 * @param accessorMethod the resolved accessor method, or {@code null} when unrecoverable
 */
public record FieldBinding(
        FieldId fieldId,
        Field field,
        FieldAccessor<?, ?> accessor,
        TypeAdapter<?> adapter,
        Method accessorMethod) {

    /**
     * Creates a binding without a recovered accessor method.
     *
     * @param fieldId the stable Field ID
     * @param field the exact backing field
     * @param accessor the registered getter or component accessor
     * @param adapter the executable custom adapter of the field, or {@code null}
     */
    public FieldBinding(
            FieldId fieldId, Field field, FieldAccessor<?, ?> accessor, TypeAdapter<?> adapter) {
        this(fieldId, field, accessor, adapter, null);
    }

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
