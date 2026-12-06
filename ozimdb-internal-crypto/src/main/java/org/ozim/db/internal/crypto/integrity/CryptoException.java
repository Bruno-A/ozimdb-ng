package org.ozim.db.internal.crypto.integrity;

/**
 * A definitive failure of a version-1 integrity primitive.
 *
 * <p>The engine converts this failure into the public exception surface; the
 * integrity primitives never throw a public API exception themselves.</p>
 */
public final class CryptoException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final CryptoFailure failure;

    /**
     * Creates a failure without a cause.
     *
     * @param failure the closed failure constant
     * @param message the human diagnostic
     */
    public CryptoException(CryptoFailure failure, String message) {
        super(message);
        this.failure = requireFailure(failure);
    }

    /**
     * Creates a failure with a cause.
     *
     * @param failure the closed failure constant
     * @param message the human diagnostic
     * @param cause the underlying failure
     */
    public CryptoException(CryptoFailure failure, String message, Throwable cause) {
        super(message, cause);
        this.failure = requireFailure(failure);
    }

    /**
     * Returns the closed failure constant.
     *
     * @return the failure
     */
    public CryptoFailure failure() {
        return failure;
    }

    private static CryptoFailure requireFailure(CryptoFailure failure) {
        if (failure == null) {
            throw new IllegalArgumentException("Crypto failure cannot be null");
        }
        return failure;
    }
}
