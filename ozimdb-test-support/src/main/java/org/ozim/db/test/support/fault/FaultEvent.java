package org.ozim.db.test.support.fault;

/**
 * The durable-storage boundaries at which the fault driver may inject a fault.
 *
 * <p>Every boundary of a durable write, truncation, force, atomic move,
 * directory synchronization, commit publication, and lock release is named, so
 * that a test can select the exact boundary it exercises. Each boundary also
 * names the operation that remains permitted after it. The verification read
 * is named as well: it is not a durable operation, so only its before
 * boundary exists.</p>
 */
public enum FaultEvent {

    /** Before a write starts. */
    BEFORE_WRITE("retry the write"),

    /** After a write stopped at a partial byte count. */
    AFTER_PARTIAL_WRITE("retry the write or truncate the partial tail"),

    /** After a write completed. */
    AFTER_FULL_WRITE("force the artifact"),

    /** Before a truncation starts. */
    BEFORE_TRUNCATE("retry the truncation"),

    /** After a truncation stopped at a partial byte count. */
    AFTER_PARTIAL_TRUNCATE("retry the truncation or truncate the partial tail"),

    /** After a truncation completed. */
    AFTER_FULL_TRUNCATE("force the artifact"),

    /** Before a force starts. */
    BEFORE_FORCE("retry the force"),

    /** When a force failed. */
    FORCE_FAILED("retry the force"),

    /** After a force completed. */
    AFTER_FORCE("publish the commit"),

    /** Before an atomic move starts. */
    BEFORE_ATOMIC_MOVE("retry the move"),

    /** When an atomic move failed. */
    ATOMIC_MOVE_FAILED("retry the move"),

    /** After an atomic move completed. */
    AFTER_ATOMIC_MOVE("synchronize the directory"),

    /** Before a directory synchronization starts. */
    BEFORE_DIRECTORY_SYNC("retry the synchronization"),

    /** When a directory synchronization failed. */
    DIRECTORY_SYNC_FAILED("retry the synchronization"),

    /** After a directory synchronization completed. */
    AFTER_DIRECTORY_SYNC("continue with the next artifact"),

    /** Before a commit is published to the current state. */
    BEFORE_COMMIT_PUBLICATION("retry the publication"),

    /** After a commit is published to the current state. */
    AFTER_COMMIT_PUBLICATION("release the writer position"),

    /** Before a lock is released. */
    BEFORE_LOCK_RELEASE("retry the release"),

    /** After a lock is released. */
    AFTER_LOCK_RELEASE("close the database"),

    /** Before a verification read starts. */
    BEFORE_READ("retry the read");

    private final String nextPermittedOperation;

    FaultEvent(String nextPermittedOperation) {
        this.nextPermittedOperation = nextPermittedOperation;
    }

    /**
     * Returns the operation that remains permitted after this boundary.
     *
     * @return the next permitted operation
     */
    public String nextPermittedOperation() {
        return nextPermittedOperation;
    }
}
