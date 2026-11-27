package org.ozim.db.api.history;

import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.SigningKeyProvider;

/**
 * Immutable options for State Restore.
 *
 * <p>A {@code null} integrity mode inherits the verified source mode. The restore
 * operation validates the resolved mode/signer combination and snapshots provider
 * results before publication; building these options never invokes the signer.</p>
 */
public final class RestoreOptions {
    private final IntegrityMode integrityMode;
    private final SigningKeyProvider signer;

    private RestoreOptions(IntegrityMode integrityMode, SigningKeyProvider signer) {
        this.integrityMode = integrityMode;
        this.signer = signer;
    }

    /**
     * Creates an empty builder that inherits the source integrity mode.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder(null, null);
    }

    /**
     * Returns the optional target integrity-mode override.
     *
     * @return the override, or {@code null} to inherit the source mode
     */
    IntegrityMode integrityMode() {
        return integrityMode;
    }

    /**
     * Returns the optional active signing-key provider.
     *
     * @return the provider, or {@code null} when none is supplied
     */
    SigningKeyProvider signer() {
        return signer;
    }

    /**
     * Immutable builder for {@link RestoreOptions}.
     */
    public static final class Builder {
        private final IntegrityMode integrityMode;
        private final SigningKeyProvider signer;

        private Builder(IntegrityMode integrityMode, SigningKeyProvider signer) {
            this.integrityMode = integrityMode;
            this.signer = signer;
        }

        /**
         * Overrides the restored database integrity mode.
         *
         * @param mode a non-null mode
         * @return a new immutable builder
         * @throws IllegalArgumentException if {@code mode} is null
         */
        public Builder integrityMode(IntegrityMode mode) {
            if (mode == null) {
                throw new IllegalArgumentException("Integrity mode cannot be null");
            }
            return new Builder(mode, signer);
        }

        /**
         * Supplies the active signing-key provider for a signed target.
         *
         * @param signer a non-null provider
         * @return a new immutable builder
         * @throws IllegalArgumentException if {@code signer} is null
         */
        public Builder signer(SigningKeyProvider signer) {
            if (signer == null) {
                throw new IllegalArgumentException("Signing key provider cannot be null");
            }
            return new Builder(integrityMode, signer);
        }

        /**
         * Builds immutable restore options without invoking the signer.
         *
         * @return the immutable options
         */
        public RestoreOptions build() {
            return new RestoreOptions(integrityMode, signer);
        }
    }
}
