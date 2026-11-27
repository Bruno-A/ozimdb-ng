package org.ozim.db.api.query;

import java.io.Serializable;
import java.util.function.Function;

/**
 * A serializable function used to identify a persisted field.
 *
 * <p>Serialization exists only so the engine can recover normalized method identity for direct
 * instance method references. Accessors, queries, and domain objects are not durable values and
 * must not be persisted through Java serialization.</p>
 *
 * @param <T> the declaring model type
 * @param <V> the field value type
 */
@FunctionalInterface
public interface FieldAccessor<T, V> extends Function<T, V>, Serializable {
}
