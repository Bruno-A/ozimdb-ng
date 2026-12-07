package org.ozim.db.internal.storage.log;

/**
 * The closed failure taxonomy of the version-1 mutation log.
 *
 * <p>Each constant names a definitive outcome the engine maps to a public
 * {@code ErrorCode}. The taxonomy contains no warning constants: a recoverable
 * crash tail is a scan state, not a failure.</p>
 */
public enum MutationLogFailure {

    /** A durable or non-durable filesystem operation failed. */
    IO_ERROR,

    /** Durable bytes are malformed beyond their declared structure. */
    CORRUPTION,

    /** A frame length or structure is impossible or outside its bounds. */
    INVALID_FRAME,

    /** A payload version prefix is not exactly {@code 1.0}. */
    INVALID_PAYLOAD_VERSION,

    /** A frame CRC32C does not match its coverage. */
    CRC_MISMATCH,

    /** A record type outside the version-1 core set was found. */
    UNKNOWN_CORE_RECORD,

    /** The BEGIN, mutation, COMMIT, ABORT sequence is not well formed. */
    TRANSACTION_BOUNDARY_ERROR,

    /** A mutation violates the canonical metadata or object order. */
    ORDERING_VIOLATION,

    /** A commit carried no net mutation. */
    EMPTY_TRANSACTION,

    /** The transaction identity allocator cannot advance. */
    TRANSACTION_ID_EXHAUSTED,

    /** The OID allocator cannot advance. */
    OID_EXHAUSTED,

    /** The index identity allocator cannot advance. */
    INDEX_ID_EXHAUSTED,

    /** The segment sequence cannot advance without wrapping. */
    SEQUENCE_EXHAUSTED,

    /** A terminal was already chosen, so no later terminal is permitted. */
    TERMINAL_ALREADY_STARTED,

    /** An explicit rollback could not be made durable. */
    ROLLBACK_FAILED,

    /** A commit could not be made durable. */
    COMMIT_FAILED,

    /** The durable outcome of an operation is unknown and must be reconciled. */
    AMBIGUOUS_DURABLE_OUTCOME,

    /** Current State publication failed after the commit record was durable. */
    PUBLICATION_FAILED
}
