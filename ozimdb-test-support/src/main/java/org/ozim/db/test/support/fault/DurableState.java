package org.ozim.db.test.support.fault;

/**
 * The durable states a crash image may contain after an injected operation.
 *
 * <p>A boundary may permit more than one durable image. Tests enumerate the
 * permitted images instead of assuming that the visible state equals the
 * durable state.</p>
 */
public enum DurableState {

    /** The artifact still holds its previous content. */
    UNCHANGED,

    /** The artifact holds the declared prefix of the new content. */
    PARTIAL,

    /** The artifact holds the complete new content. */
    COMPLETE,

    /** The artifact does not exist. */
    ABSENT,

    /** Either the previous or the complete new content is permitted. */
    UNCHANGED_OR_COMPLETE,

    /** Either the previous or the partial content is permitted. */
    UNCHANGED_OR_PARTIAL
}
