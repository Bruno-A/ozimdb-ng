package org.ozim.db.api.integrity;

import java.util.Collection;

/**
 * Explicit source of public keys trusted to verify signed database artifacts.
 *
 * <p>Implementations are supplied by applications; they are never discovered as
 * services. The owning open or verification operation invokes this provider,
 * snapshots its result, and validates key identities and fingerprints.</p>
 */
@FunctionalInterface
public interface VerificationKeyProvider {
    /**
     * Returns the trusted verification-key snapshot for the owning operation.
     *
     * @return a non-null collection containing non-null verification keys
     */
    Collection<VerificationKey> trustedKeys();
}
