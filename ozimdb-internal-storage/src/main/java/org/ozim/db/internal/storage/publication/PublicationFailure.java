package org.ozim.db.internal.storage.publication;

/**
 * The closed failure taxonomy of the checkpoint and Manifest envelopes.
 *
 * <p>The engine maps these to the public {@code ErrorCode} taxonomy; they are
 * not public API and carry no compatibility guarantee.</p>
 */
public enum PublicationFailure {

    /** An environmental read or write failure that is not a format defect. */
    IO_ERROR,

    /** A structure is malformed or an encoded artifact has trailing bytes. */
    INVALID_FIELD,

    /** A definitive content defect that is not covered by a narrower class. */
    CORRUPTION,

    /** A major or minor version other than the accepted version 1.0. */
    UNSUPPORTED_VERSION,

    /** A header or block CRC does not match its coverage. */
    CRC_MISMATCH,

    /** The trailer SHA-256 does not match the header and content. */
    DIGEST_MISMATCH,

    /** A high-water invariant is violated. */
    HIGH_WATER_MISMATCH,

    /** A manifest does not bind the checkpoint it references. */
    BINDING_MISMATCH,

    /** A definitive publication failure before any durable effect. */
    PUBLICATION_FAILED,

    /** The durable effect of an operation cannot be proved. */
    AMBIGUOUS_DURABLE_OUTCOME
}
