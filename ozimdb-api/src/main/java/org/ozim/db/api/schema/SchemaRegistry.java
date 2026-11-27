package org.ozim.db.api.schema;

/**
 * Write-transaction extension point for atomic schema registration.
 *
 * <p>Registration is opt-in. Implementations validate reflection, inheritance,
 * structural identity, adapters, and migrations before publishing any class in
 * the supplied array.</p>
 */
public interface SchemaRegistry {
    SchemaRegistration register(SchemaDefinition... definitions);
}
