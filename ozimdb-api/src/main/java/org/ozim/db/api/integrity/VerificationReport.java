package org.ozim.db.api.integrity;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.ozim.db.api.TransactionId;

/**
 * Immutable account of one integrity verification pass.
 *
 * <p>The report always uses schema version {@code 1}. Integrity mode, Database
 * UUID, checkpoint sequence, verified-through transaction, and Chain Head may be
 * {@code null} while earlier verification phases have not established them.
 * Chain Head is also always {@code null} in {@link IntegrityMode#NONE}.</p>
 *
 * <p>Construction is package-private for the engine-owned factory introduced by a
 * later milestone. Lists and byte arrays are defensively copied.</p>
 */
public final class VerificationReport {
    private static final int SCHEMA_VERSION = 1;

    private final VerificationStatus status;
    private final Authenticity authenticity;
    private final IntegrityMode integrityMode;
    private final UUID databaseUuid;
    private final Long checkpointSequence;
    private final TransactionId verifiedThroughTransactionId;
    private final byte[] chainHead;
    private final Counts counts;
    private final List<VerificationIssue> warnings;
    private final List<String> ignoredUnpublishedCheckpoints;
    private final Optional<VerificationIssue> firstFailure;

    VerificationReport(
            VerificationStatus status,
            Authenticity authenticity,
            IntegrityMode integrityMode,
            UUID databaseUuid,
            Long checkpointSequence,
            TransactionId verifiedThroughTransactionId,
            byte[] chainHead,
            Counts counts,
            List<VerificationIssue> warnings,
            List<String> ignoredUnpublishedCheckpoints,
            Optional<VerificationIssue> firstFailure) {
        if (status == null || authenticity == null || counts == null || firstFailure == null) {
            throw new IllegalArgumentException("Report status, authenticity, counts, and failure are required");
        }
        if (status == VerificationStatus.VALID ? firstFailure.isPresent() : firstFailure.isEmpty()) {
            throw new IllegalArgumentException("Only VALID reports may omit the first failure");
        }
        if (authenticity == Authenticity.VERIFIED
                && (status != VerificationStatus.VALID || integrityMode != IntegrityMode.SIGNED_HASH_CHAIN)) {
            throw new IllegalArgumentException("Only VALID signed-mode reports provide authenticity");
        }
        if (status == VerificationStatus.VALID
                && integrityMode == IntegrityMode.SIGNED_HASH_CHAIN
                && authenticity != Authenticity.VERIFIED) {
            throw new IllegalArgumentException("VALID signed-mode reports must provide authenticity");
        }
        if (integrityMode == IntegrityMode.NONE && chainHead != null) {
            throw new IllegalArgumentException("NONE mode cannot have a Chain Head");
        }
        if (checkpointSequence != null && checkpointSequence < 0) {
            throw new IllegalArgumentException("Checkpoint sequence cannot be negative");
        }

        this.status = status;
        this.authenticity = authenticity;
        this.integrityMode = integrityMode;
        this.databaseUuid = databaseUuid;
        this.checkpointSequence = checkpointSequence;
        this.verifiedThroughTransactionId = verifiedThroughTransactionId;
        this.chainHead = chainHead == null ? null : chainHead.clone();
        this.counts = counts;
        this.warnings = copyList(warnings, "Warnings");
        this.ignoredUnpublishedCheckpoints = copySortedPaths(ignoredUnpublishedCheckpoints);
        this.firstFailure = Optional.ofNullable(firstFailure.orElse(null));
    }

    /**
     * Returns the Verification Report schema version.
     *
     * @return {@code 1}
     */
    public int schemaVersion() {
        return SCHEMA_VERSION;
    }

    /**
     * Returns the verification outcome.
     *
     * @return a non-null status
     */
    public VerificationStatus status() {
        return status;
    }

    /**
     * Returns the authenticity claim.
     *
     * @return a non-null authenticity value
     */
    public Authenticity authenticity() {
        return authenticity;
    }

    /**
     * Returns the manifest integrity mode.
     *
     * @return the mode, or {@code null} before the manifest is readable
     */
    public IntegrityMode integrityMode() {
        return integrityMode;
    }

    /**
     * Returns the manifest Database UUID.
     *
     * @return the UUID, or {@code null} before the manifest is readable
     */
    public UUID databaseUuid() {
        return databaseUuid;
    }

    /**
     * Returns the authoritative checkpoint sequence.
     *
     * @return the sequence, or {@code null} before the manifest is readable
     */
    public Long checkpointSequence() {
        return checkpointSequence;
    }

    /**
     * Returns the last fully verified committed transaction.
     *
     * @return the transaction, or {@code null} before genesis is established
     */
    public TransactionId verifiedThroughTransactionId() {
        return verifiedThroughTransactionId;
    }

    /**
     * Returns a defensive copy of the verified Chain Head.
     *
     * @return the Chain Head bytes, or {@code null} when unavailable or in NONE mode
     */
    public byte[] chainHead() {
        return chainHead == null ? null : chainHead.clone();
    }

    /**
     * Returns fully verified artifact counts.
     *
     * @return non-null counts
     */
    public Counts counts() {
        return counts;
    }

    /**
     * Returns warnings in deterministic traversal order.
     *
     * @return an immutable list
     */
    public List<VerificationIssue> warnings() {
        return warnings;
    }

    /**
     * Returns sorted database-relative paths of ignored unpublished checkpoints.
     *
     * @return an immutable list
     */
    public List<String> ignoredUnpublishedCheckpoints() {
        return ignoredUnpublishedCheckpoints;
    }

    /**
     * Returns the first failure, if any.
     *
     * @return an empty optional only for a {@link VerificationStatus#VALID} report
     */
    public Optional<VerificationIssue> firstFailure() {
        return firstFailure;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof VerificationReport report
                && status == report.status
                && authenticity == report.authenticity
                && integrityMode == report.integrityMode
                && Objects.equals(databaseUuid, report.databaseUuid)
                && Objects.equals(checkpointSequence, report.checkpointSequence)
                && Objects.equals(verifiedThroughTransactionId, report.verifiedThroughTransactionId)
                && Arrays.equals(chainHead, report.chainHead)
                && counts.equals(report.counts)
                && warnings.equals(report.warnings)
                && ignoredUnpublishedCheckpoints.equals(report.ignoredUnpublishedCheckpoints)
                && firstFailure.equals(report.firstFailure);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(
                status,
                authenticity,
                integrityMode,
                databaseUuid,
                checkpointSequence,
                verifiedThroughTransactionId,
                counts,
                warnings,
                ignoredUnpublishedCheckpoints,
                firstFailure);
        return 31 * result + Arrays.hashCode(chainHead);
    }

    private static List<String> copySortedPaths(List<String> values) {
        List<String> copy = new ArrayList<>(copyList(values, "Ignored unpublished checkpoints"));
        copy.sort((left, right) -> Arrays.compare(
                left.getBytes(StandardCharsets.UTF_8), right.getBytes(StandardCharsets.UTF_8)));
        return Collections.unmodifiableList(copy);
    }

    private static <T> List<T> copyList(List<T> values, String label) {
        if (values == null) {
            throw new IllegalArgumentException(label + " cannot be null");
        }
        List<T> copy = new ArrayList<>(values);
        for (T value : copy) {
            if (value == null) {
                throw new IllegalArgumentException(label + " cannot contain null");
            }
        }
        return Collections.unmodifiableList(copy);
    }

    /**
     * Counts of fully verified artifacts; counting stops at the first failure.
     *
     * @param transactions fully verified commits, excluding genesis
     * @param mutationRecords fully validated mutation records
     * @param segments fully verified segments
     * @param checkpoints authoritative referenced checkpoint count, either zero or one
     */
    public record Counts(long transactions, long mutationRecords, long segments, long checkpoints) {
        public Counts {
            if (transactions < 0 || mutationRecords < 0 || segments < 0 || checkpoints < 0) {
                throw new IllegalArgumentException("Verification counts cannot be negative");
            }
            if (checkpoints > 1) {
                throw new IllegalArgumentException("At most one authoritative checkpoint can be counted");
            }
        }
    }
}
