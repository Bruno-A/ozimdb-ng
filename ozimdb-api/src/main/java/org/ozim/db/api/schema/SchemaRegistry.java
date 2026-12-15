package org.ozim.db.api.schema;

import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.exception.TransactionException;

/**
 * Write-transaction extension point for atomic schema registration.
 *
 * <p>Registration is opt-in. Implementations validate reflection, inheritance,
 * structural identity, adapters, and migrations before publishing any class in
 * the supplied array. Registering an already-registered Class ID evolves it:
 * compatible changes publish the next schema version, pure field renames
 * rebind runtime mappings only, and pure class or package renames update the
 * durable catalog binding only; migration-required changes fail unless the
 * declaration supplies a covering {@link MigrationPath}. An exact
 * re-registration that publishes nothing durable may still carry a retained
 * migration path to bind its executable upcasters for this catalog
 * generation; a supplied path whose steps do not exactly match the retained
 * durable steps fails the whole registration. A schema commit automatically
 * drops, whole, every index whose structural definition cannot remain valid
 * against the final target descriptor; structurally valid indexes retain their
 * Index IDs across the change.</p>
 */
public interface SchemaRegistry {
    /**
     * Registers the supplied declarations in the owning write transaction.
     *
     * @param definitions the non-null declarations to register
     * @return the resolved class identities
     * @throws IllegalArgumentException if the declarations are null or empty
     * @throws LifecycleException with {@link ErrorCode#TRANSACTION_CLOSED} after
     *         the owning write transaction closed, or with
     *         {@link ErrorCode#THREAD_CONFINEMENT_VIOLATION} when called from a
     *         thread other than the one that started it
     * @throws SchemaException with {@link ErrorCode#INVALID_SCHEMA_DEFINITION},
     *         {@link ErrorCode#SCHEMA_VERSION_CONFLICT},
     *         {@link ErrorCode#MIGRATION_REQUIRED},
     *         {@link ErrorCode#FINAL_POJO_FIELD_UNSUPPORTED}, or
     *         {@link ErrorCode#MODULE_NOT_OPEN} when a declaration cannot be
     *         registered as persisted state; {@code MIGRATION_REQUIRED} names
     *         the first change that needs an explicit migration path when an
     *         evolved declaration has none
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED}
     *         when the owning write transaction is rollback-only after a
     *         graph-capture failure, or after an ambiguous durable outcome;
     *         close and reopen the database to reconcile it
     */
    SchemaRegistration register(SchemaDefinition... definitions);
}
