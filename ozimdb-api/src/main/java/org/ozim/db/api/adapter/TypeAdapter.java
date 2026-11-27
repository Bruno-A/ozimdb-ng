package org.ozim.db.api.adapter;

import java.util.List;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.SchemaType;

/**
 * Explicit deterministic conversion between a Java value and its persisted IR
 * value.
 *
 * <p>Versions are positive and adapter identity is the exact ID/version pair.
 * The engine handles null before invoking an adapter. Encode and decode must not
 * access a database, session, clock, randomness, or external I/O.</p>
 */
public interface TypeAdapter<T> {
    AdapterId id();
    int version();
    IRValue encode(T value);
    T decode(IRValue value);

    default SchemaType schemaType() {
        return SchemaType.SimpleType.OPAQUE;
    }

    default List<String> enumNames() {
        return List.of();
    }
}
