package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import org.ozim.db.api.query.FieldAccessor;

/**
 * One explicit omission declaration as resolved by the engine at registration.
 *
 * <p>The backing field is always present: accessor-only record declarations are converted to
 * their exact component field, and accessor-only POJO declarations are rejected before this
 * type is built. The accessor method is the resolved method identity when recoverable, or
 * {@code null}; it is runtime evidence only and is never persisted.</p>
 *
 * @param field the exact omitted backing field
 * @param accessor the declared omission accessor
 * @param accessorMethod the resolved accessor method, or {@code null}
 */
public record TransientSelection(Field field, FieldAccessor<?, ?> accessor, Method accessorMethod) {

    /**
     * Validates the selection.
     *
     * @throws IllegalArgumentException when the backing field or accessor is null
     */
    public TransientSelection {
        if (field == null) {
            throw new IllegalArgumentException("A transient selection requires its backing field");
        }
        if (accessor == null) {
            throw new IllegalArgumentException("A transient selection requires its accessor");
        }
    }
}
