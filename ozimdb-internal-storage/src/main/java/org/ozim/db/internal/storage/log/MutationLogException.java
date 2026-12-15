package org.ozim.db.internal.storage.log;

/**
 * A definitive failure of the version-1 mutation log.
 *
 * <p>The engine converts this failure into the public exception surface and
 * decides whether the handle must be poisoned. The log itself never mutates
 * state on a failure it reports as ambiguous.</p>
 */
public final class MutationLogException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final MutationLogFailure failure;
    private final CorruptionDetail detail;
    private final LogScan partialScan;

    /**
     * Creates a failure without a corruption location.
     *
     * @param failure the closed failure constant
     * @param message the human diagnostic
     * @param cause the underlying failure, or {@code null}
     */
    public MutationLogException(MutationLogFailure failure, String message, Throwable cause) {
        this(failure, message, null, cause);
    }

    /**
     * Creates a failure with a corruption location.
     *
     * @param failure the closed failure constant
     * @param message the human diagnostic
     * @param detail the precise location, or {@code null}
     * @param cause the underlying failure, or {@code null}
     */
    public MutationLogException(MutationLogFailure failure, String message, CorruptionDetail detail, Throwable cause) {
        this(failure, message, detail, cause, null);
    }

    MutationLogException(
            MutationLogFailure failure, String message, CorruptionDetail detail, Throwable cause, LogScan partialScan) {
        super(message, cause);
        if (failure == null) {
            throw new IllegalArgumentException("Mutation log failure cannot be null");
        }
        this.failure = failure;
        this.detail = detail;
        this.partialScan = partialScan;
    }

    /**
     * Returns the closed failure constant.
     *
     * @return the failure
     */
    public MutationLogFailure failure() {
        return failure;
    }

    /**
     * Returns the precise corruption location.
     *
     * @return the detail, or {@code null} when the failure has no location
     */
    public CorruptionDetail detail() {
        return detail;
    }

    /**
     * Returns the partial scan captured when a validating scan failed, or
     * {@code null} when this failure did not come from a scan.
     *
     * <p>The partial scan holds every record decoded before the failure and
     * the count of segments completed before it, so a reader that must report
     * the first failure in traversal order can still judge the records that
     * precede the defect locationally. It carries no outcome of its own.</p>
     *
     * @return the partial scan, or {@code null}
     */
    public LogScan partialScan() {
        return partialScan;
    }
}
