package org.ozim.db.internal.storage.log;

/**
 * The classification of the final active record boundary.
 *
 * <p>Classification is strictly read-only. Repairing a tail belongs to the
 * recovery milestone, which truncates only the partial bytes and appends one
 * forced recovery abort.</p>
 */
public enum TailState {

    /** The log ends on an exact record boundary with no open reservation. */
    CLEAN,

    /**
     * The final active segment ends in a short incomplete frame that is too
     * short to be a complete record.
     */
    PARTIAL_FINAL_FRAME,

    /**
     * The log ends on a record boundary while a reservation has no terminal.
     */
    UNTERMINATED_TRANSACTION
}
