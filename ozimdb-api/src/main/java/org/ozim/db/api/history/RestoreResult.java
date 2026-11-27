package org.ozim.db.api.history;

import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;
import org.ozim.db.api.Oid;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.VerificationReport;

/**
 * Immutable provenance and counts returned by State Restore.
 *
 * <p>This result contains no timestamps or durations. Source provenance is not
 * persisted as part of the new database history. Construction is package-private
 * for the engine-owned factory introduced by a later milestone.</p>
 */
public final class RestoreResult {
    private final UUID sourceDatabaseUuid;
    private final HistoryTarget requestedTarget;
    private final ResolvedHistoryTarget resolvedTarget;
    private final IntegrityMode sourceIntegrityMode;
    private final IntegrityMode targetIntegrityMode;
    private final Path destination;
    private final Counts counts;
    private final Oid oidHighWater;
    private final VerificationReport verificationReport;

    RestoreResult(
            UUID sourceDatabaseUuid,
            HistoryTarget requestedTarget,
            ResolvedHistoryTarget resolvedTarget,
            IntegrityMode sourceIntegrityMode,
            IntegrityMode targetIntegrityMode,
            Path destination,
            Counts counts,
            Oid oidHighWater,
            VerificationReport verificationReport) {
        if (sourceDatabaseUuid == null || requestedTarget == null || resolvedTarget == null
                || sourceIntegrityMode == null || targetIntegrityMode == null || destination == null
                || counts == null || oidHighWater == null || verificationReport == null) {
            throw new IllegalArgumentException("Restore result fields cannot be null");
        }
        this.sourceDatabaseUuid = sourceDatabaseUuid;
        this.requestedTarget = requestedTarget;
        this.resolvedTarget = resolvedTarget;
        this.sourceIntegrityMode = sourceIntegrityMode;
        this.targetIntegrityMode = targetIntegrityMode;
        this.destination = destination;
        this.counts = counts;
        this.oidHighWater = oidHighWater;
        this.verificationReport = verificationReport;
    }

    /**
     * Returns the verified source Database UUID.
     *
     * @return a non-null UUID
     */
    public UUID sourceDatabaseUuid() {
        return sourceDatabaseUuid;
    }

    /**
     * Returns the caller's original target selector.
     *
     * @return a non-null target
     */
    public HistoryTarget requestedTarget() {
        return requestedTarget;
    }

    /**
     * Returns the resolved source target.
     *
     * @return a non-null resolved target
     */
    public ResolvedHistoryTarget resolvedTarget() {
        return resolvedTarget;
    }

    /**
     * Returns the verified source integrity mode.
     *
     * @return a non-null mode
     */
    public IntegrityMode sourceIntegrityMode() {
        return sourceIntegrityMode;
    }

    /**
     * Returns the new database integrity mode.
     *
     * @return a non-null mode
     */
    public IntegrityMode targetIntegrityMode() {
        return targetIntegrityMode;
    }

    /**
     * Returns the published destination path.
     *
     * @return a non-null path
     */
    public Path destination() {
        return destination;
    }

    /**
     * Returns restored catalog and object counts.
     *
     * @return non-null counts
     */
    public Counts counts() {
        return counts;
    }

    /**
     * Returns the restored next OID allocator value.
     *
     * @return a positive OID high-water mark
     */
    public Oid oidHighWater() {
        return oidHighWater;
    }

    /**
     * Returns the complete source verification report.
     *
     * @return a non-null report
     */
    public VerificationReport verificationReport() {
        return verificationReport;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof RestoreResult result
                && sourceDatabaseUuid.equals(result.sourceDatabaseUuid)
                && requestedTarget.equals(result.requestedTarget)
                && resolvedTarget.equals(result.resolvedTarget)
                && sourceIntegrityMode == result.sourceIntegrityMode
                && targetIntegrityMode == result.targetIntegrityMode
                && destination.equals(result.destination)
                && counts.equals(result.counts)
                && oidHighWater.equals(result.oidHighWater)
                && verificationReport.equals(result.verificationReport);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                sourceDatabaseUuid,
                requestedTarget,
                resolvedTarget,
                sourceIntegrityMode,
                targetIntegrityMode,
                destination,
                counts,
                oidHighWater,
                verificationReport);
    }

    /**
     * Counts imported into the new database.
     *
     * @param schemas retained schema descriptors
     * @param indexes retained index definitions
     * @param objects live restored objects
     */
    public record Counts(int schemas, int indexes, int objects) {
        public Counts {
            if (schemas < 0 || indexes < 0 || objects < 0) {
                throw new IllegalArgumentException("Restore counts cannot be negative");
            }
        }
    }
}
