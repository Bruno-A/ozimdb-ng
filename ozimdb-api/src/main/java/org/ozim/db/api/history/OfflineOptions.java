package org.ozim.db.api.history;

import java.util.UUID;
import org.ozim.db.api.integrity.VerificationKeyProvider;

/**
 * Immutable options for verified offline access to a quiescent source database.
 *
 * <p>Both values are optional because unsigned sources need neither UUID pinning
 * nor verification keys. Provider results are obtained only by the owning
 * operation, never while building these options.</p>
 */
public final class OfflineOptions {
    private final UUID expectedDatabaseUuid;
    private final VerificationKeyProvider verificationKeys;

    private OfflineOptions(UUID expectedDatabaseUuid, VerificationKeyProvider verificationKeys) {
        this.expectedDatabaseUuid = expectedDatabaseUuid;
        this.verificationKeys = verificationKeys;
    }

    /**
     * Creates an empty immutable builder.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder(null, null);
    }

    /**
     * Returns the optional expected source Database UUID.
     *
     * @return the UUID, or {@code null} when the source is not UUID-pinned
     */
    UUID expectedDatabaseUuid() {
        return expectedDatabaseUuid;
    }

    /**
     * Returns the optional trusted verification-key provider.
     *
     * @return the provider, or {@code null} when no external trust set is supplied
     */
    VerificationKeyProvider verificationKeys() {
        return verificationKeys;
    }

    /**
     * Immutable builder for {@link OfflineOptions}.
     */
    public static final class Builder {
        private final UUID expectedDatabaseUuid;
        private final VerificationKeyProvider verificationKeys;

        private Builder(UUID expectedDatabaseUuid, VerificationKeyProvider verificationKeys) {
            this.expectedDatabaseUuid = expectedDatabaseUuid;
            this.verificationKeys = verificationKeys;
        }

        /**
         * Pins the intended source Database UUID.
         *
         * @param databaseUuid a non-null UUID
         * @return a new immutable builder
         * @throws IllegalArgumentException if {@code databaseUuid} is null
         */
        public Builder expectDatabaseUuid(UUID databaseUuid) {
            if (databaseUuid == null) {
                throw new IllegalArgumentException("Expected Database UUID cannot be null");
            }
            return new Builder(databaseUuid, verificationKeys);
        }

        /**
         * Supplies the explicit trusted verification-key provider.
         *
         * @param provider a non-null provider
         * @return a new immutable builder
         * @throws IllegalArgumentException if {@code provider} is null
         */
        public Builder verificationKeys(VerificationKeyProvider provider) {
            if (provider == null) {
                throw new IllegalArgumentException("Verification key provider cannot be null");
            }
            return new Builder(expectedDatabaseUuid, provider);
        }

        /**
         * Builds immutable offline options without invoking the provider.
         *
         * @return the immutable options
         */
        public OfflineOptions build() {
            return new OfflineOptions(expectedDatabaseUuid, verificationKeys);
        }
    }
}
