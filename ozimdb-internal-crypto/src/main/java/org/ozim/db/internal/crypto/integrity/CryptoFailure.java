package org.ozim.db.internal.crypto.integrity;

/**
 * The closed failure taxonomy of the integrity primitives.
 *
 * <p>Each constant names a definitive failure the engine maps to a public
 * {@code ErrorCode}. The taxonomy never reports a downgrade: a mode that cannot
 * be honoured fails closed instead of falling back.</p>
 */
public enum CryptoFailure {

    /** The runtime cannot provide the required algorithm. */
    CRYPTO_UNAVAILABLE,

    /** Key material does not match the configured algorithm or shape. */
    INVALID_KEY_MATERIAL,

    /** A durable version byte is not the accepted version. */
    UNSUPPORTED_VERSION,

    /** A durable algorithm identifier is not the accepted identifier. */
    UNSUPPORTED_ALGORITHM,

    /** An integrity extension or signature envelope is structurally invalid. */
    MALFORMED_ENVELOPE
}
