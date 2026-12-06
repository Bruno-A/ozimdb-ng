package org.ozim.db.test.support.fault;

/**
 * The filesystem state a reader may observe after an injected operation.
 *
 * <p>Visible state is not durable state. A read after a failed force proves
 * nothing about what a crash image may contain.</p>
 */
public enum VisibleState {

    /** The artifact still holds its previous content. */
    UNCHANGED,

    /** The artifact holds the declared prefix of the new content. */
    PARTIAL,

    /** The artifact holds the complete new content. */
    COMPLETE,

    /** The artifact no longer exists. */
    REMOVED
}
