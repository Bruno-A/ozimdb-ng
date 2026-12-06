package org.ozim.db.internal.storage.log;

/**
 * Why a reserved transaction was abandoned.
 *
 * <p>An abort never applies mutations and never advances the chain head. The
 * reason distinguishes a caller's explicit rollback from a recovery repair so
 * verification can report the difference.</p>
 */
public enum AbortReason {

    /** The caller rolled the transaction back before its commit began. */
    EXPLICIT_ROLLBACK(1),

    /** Recovery terminated an unresolved reservation. */
    RECOVERY(2);

    private final int id;

    AbortReason(int id) {
        this.id = id;
    }

    /**
     * Returns the durable reason identifier.
     *
     * @return the identifier
     */
    public int id() {
        return id;
    }

    /**
     * Returns the reason for an identifier.
     *
     * @param id the durable identifier
     * @return the reason, or {@code null} when the identifier is unknown
     */
    public static AbortReason ofId(int id) {
        for (AbortReason reason : values()) {
            if (reason.id == id) {
                return reason;
            }
        }
        return null;
    }
}
