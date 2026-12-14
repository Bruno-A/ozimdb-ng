package org.ozim.db.internal.schema.runtime;

import java.lang.reflect.Method;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.query.FieldAccessor;

/**
 * One adapter declaration as resolved by the engine at registration.
 *
 * <p>The accessor method is the resolved method identity when recoverable, or {@code null};
 * adapter matching prefers accessor object identity and falls back to resolved method equality,
 * so two method references to the same accessor match even when passed as distinct lambda
 * instances.</p>
 *
 * @param accessor the accessor the adapter was declared for
 * @param adapter the declared type adapter
 * @param accessorMethod the resolved accessor method, or {@code null}
 */
public record AdapterBinding(
        FieldAccessor<?, ?> accessor, TypeAdapter<?> adapter, Method accessorMethod) {

    /**
     * Validates the binding.
     *
     * @throws IllegalArgumentException when the accessor or adapter is null
     */
    public AdapterBinding {
        if (accessor == null) {
            throw new IllegalArgumentException("An adapter binding requires its accessor");
        }
        if (adapter == null) {
            throw new IllegalArgumentException("An adapter binding requires its adapter");
        }
    }
}
