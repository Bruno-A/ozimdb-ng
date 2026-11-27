package org.ozim.db.api.integrity;

import java.util.Objects;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.ErrorCode;

/**
 * Immutable integrity configuration for database creation or reopening.
 *
 * <p>{@link #none()} and {@link #builder()} perform no key-provider calls and no
 * I/O. A signed configuration requires both a signer and a verification-key
 * provider; non-signed modes reject both providers as irrelevant.</p>
 */
public final class IntegrityConfig {
    private static final IntegrityConfig NONE = new IntegrityConfig(IntegrityMode.NONE, null, null);

    private final IntegrityMode mode;
    private final SigningKeyProvider signer;
    private final VerificationKeyProvider verifier;

    private IntegrityConfig(IntegrityMode mode, SigningKeyProvider signer, VerificationKeyProvider verifier) {
        this.mode = mode;
        this.signer = signer;
        this.verifier = verifier;
    }

    /**
     * Returns the configuration that disables commit-integrity extensions.
     *
     * @return the immutable {@link IntegrityMode#NONE} configuration
     */
    public static IntegrityConfig none() {
        return NONE;
    }

    /**
     * Creates an immutable builder whose default mode is {@link IntegrityMode#NONE}.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder(IntegrityMode.NONE, null, null);
    }

    /**
     * Returns the configured integrity mode.
     *
     * @return a non-null mode
     */
    IntegrityMode mode() {
        return mode;
    }

    /**
     * Returns the configured signing-key provider.
     *
     * @return the provider, or {@code null} outside signed mode
     */
    SigningKeyProvider signer() {
        return signer;
    }

    /**
     * Returns the configured verification-key provider.
     *
     * @return the provider, or {@code null} outside signed mode
     */
    VerificationKeyProvider verifier() {
        return verifier;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof IntegrityConfig config
                && mode == config.mode
                && Objects.equals(signer, config.signer)
                && Objects.equals(verifier, config.verifier);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mode, signer, verifier);
    }

    /**
     * Immutable builder for {@link IntegrityConfig}.
     *
     * <p>Each method returns a new builder. {@link #build()} checks only the
     * mode/provider shape; it never invokes either provider.</p>
     */
    public static final class Builder {
        private final IntegrityMode mode;
        private final SigningKeyProvider signer;
        private final VerificationKeyProvider verifier;

        private Builder(IntegrityMode mode, SigningKeyProvider signer, VerificationKeyProvider verifier) {
            this.mode = mode;
            this.signer = signer;
            this.verifier = verifier;
        }

        /**
         * Selects the integrity mode.
         *
         * @param mode a non-null mode
         * @return a new immutable builder
         * @throws IllegalArgumentException if {@code mode} is null
         */
        public Builder mode(IntegrityMode mode) {
            if (mode == null) {
                throw new IllegalArgumentException("Integrity mode cannot be null");
            }
            return new Builder(mode, signer, verifier);
        }

        /**
         * Selects the active signing-key provider.
         *
         * @param signer a non-null provider
         * @return a new immutable builder
         * @throws IllegalArgumentException if {@code signer} is null
         */
        public Builder signer(SigningKeyProvider signer) {
            if (signer == null) {
                throw new IllegalArgumentException("Signing key provider cannot be null");
            }
            return new Builder(mode, signer, verifier);
        }

        /**
         * Selects the trusted verification-key provider.
         *
         * @param verifier a non-null provider
         * @return a new immutable builder
         * @throws IllegalArgumentException if {@code verifier} is null
         */
        public Builder verifier(VerificationKeyProvider verifier) {
            if (verifier == null) {
                throw new IllegalArgumentException("Verification key provider cannot be null");
            }
            return new Builder(mode, signer, verifier);
        }

        /**
         * Builds and validates the configuration without invoking providers.
         *
         * @return an immutable configuration
         * @throws ConfigurationException with {@link ErrorCode#INVALID_INTEGRITY_CONFIGURATION}
         *         if the selected mode and providers are inconsistent
         */
        public IntegrityConfig build() {
            if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                if (signer == null || verifier == null) {
                    throw new ConfigurationException(
                            ErrorCode.INVALID_INTEGRITY_CONFIGURATION,
                            "build",
                            new ConfigurationException.Context(null, null, null, mode),
                            "Signed hash-chain mode requires both a signer and a verification-key provider",
                            null);
                }
            } else if (signer != null || verifier != null) {
                throw new ConfigurationException(
                        ErrorCode.INVALID_INTEGRITY_CONFIGURATION,
                        "build",
                        new ConfigurationException.Context(null, null, null, mode),
                        mode + " mode does not accept signing or verification key providers",
                        null);
            }
            return new IntegrityConfig(mode, signer, verifier);
        }
    }
}
