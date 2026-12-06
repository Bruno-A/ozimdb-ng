package org.ozim.db.internal.storage.log;

/**
 * The record type identifiers of storage major version 1.
 *
 * <p>The set is closed. A reader that meets an identifier outside this set must
 * fail closed unless the record carries the skippable-optional flag and the
 * format major version is unchanged.</p>
 */
public enum RecordType {

    /** A schema descriptor, catalog binding, or migration-path change. */
    SCHEMA_DEFINE(1),

    /** An index definition. */
    INDEX_DEFINE(2),

    /** An index drop. */
    INDEX_DROP(3),

    /** An object creation or replacement. */
    OBJECT_PUT(4),

    /** An object deletion. */
    OBJECT_DELETE(5),

    /** A terminal record that abandons a reservation without applying it. */
    ABORT(6),

    /** A terminal record that makes a transaction visible. */
    COMMIT(7),

    /** A reservation record that consumes a transaction identity. */
    TRANSACTION_BEGIN(8);

    private final int id;

    RecordType(int id) {
        this.id = id;
    }

    /**
     * Returns the durable identifier.
     *
     * @return the identifier
     */
    public int id() {
        return id;
    }

    /**
     * Returns the record type for an identifier.
     *
     * @param id the durable identifier
     * @return the record type, or {@code null} when the identifier is unknown
     */
    public static RecordType ofId(int id) {
        for (RecordType type : values()) {
            if (type.id == id) {
                return type;
            }
        }
        return null;
    }

    /**
     * Tells whether this record belongs to the metadata prefix of a
     * transaction.
     *
     * @return {@code true} for a schema or index record
     */
    public boolean isMetadata() {
        return this == SCHEMA_DEFINE || this == INDEX_DEFINE || this == INDEX_DROP;
    }

    /**
     * Tells whether this record describes an object mutation.
     *
     * @return {@code true} for an object put or delete
     */
    public boolean isObject() {
        return this == OBJECT_PUT || this == OBJECT_DELETE;
    }

    /**
     * Tells whether this record terminates a transaction.
     *
     * @return {@code true} for a commit or abort record
     */
    public boolean isTerminal() {
        return this == COMMIT || this == ABORT;
    }
}
