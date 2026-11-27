package org.ozim.db.api.integrity;

/**
 * Explicit source of the active signing key used by signed write access.
 *
 * <p>Implementations are supplied by applications; they are never discovered as
 * services. The owning database operation invokes this provider and validates its
 * result. Building an {@link IntegrityConfig} does not invoke it.</p>
 */
@FunctionalInterface
public interface SigningKeyProvider {
    /**
     * Returns the one active signing key.
     *
     * @return a non-null signing key
     */
    SigningKey activeKey();
}
