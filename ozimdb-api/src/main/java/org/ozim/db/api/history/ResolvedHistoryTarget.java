package org.ozim.db.api.history;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.integrity.KeyId;

/**
 * Immutable resolution of a requested {@link HistoryTarget}.
 *
 * <p>Genesis has no commit timestamp, mutation count, mutation digest, or signing
 * Key ID. Its Chain Head is the Genesis Hash in chained modes and {@code null} in
 * NONE mode. The OID high-water mark is the next allocator value and is positive,
 * including the genesis value {@code 1}.</p>
 *
 * @param requestedTarget the original selector
 * @param resolvedTransactionId the selected transaction
 * @param commitTimestamp commit time, or {@code null} for genesis
 * @param mutationCount committed mutation count, or {@code null} for genesis
 * @param mutationDigest mutation digest, or {@code null} for genesis
 * @param chainHead Chain Head, or {@code null} in NONE mode
 * @param signingKeyId signing Key ID, or {@code null} when absent
 * @param oidHighWater next source OID allocator value
 */
public record ResolvedHistoryTarget(
        HistoryTarget requestedTarget,
        TransactionId resolvedTransactionId,
        Instant commitTimestamp,
        Long mutationCount,
        byte[] mutationDigest,
        byte[] chainHead,
        KeyId signingKeyId,
        Oid oidHighWater) {
    public ResolvedHistoryTarget {
        if (requestedTarget == null || resolvedTransactionId == null || oidHighWater == null) {
            throw new IllegalArgumentException(
                    "Requested target, resolved transaction, and OID high-water mark cannot be null");
        }
        if (resolvedTransactionId.value() == 0
                && (commitTimestamp != null
                    || mutationCount != null
                    || mutationDigest != null
                    || signingKeyId != null)) {
            throw new IllegalArgumentException("Genesis cannot carry commit-only metadata");
        }
        if (mutationCount != null && mutationCount < 0) {
            throw new IllegalArgumentException("Mutation count cannot be negative");
        }
        mutationDigest = mutationDigest == null ? null : mutationDigest.clone();
        chainHead = chainHead == null ? null : chainHead.clone();
    }

    /**
     * Returns a defensive copy of the mutation digest.
     *
     * @return digest bytes, or {@code null} for genesis
     */
    @Override
    public byte[] mutationDigest() {
        return mutationDigest == null ? null : mutationDigest.clone();
    }

    /**
     * Returns a defensive copy of the Chain Head.
     *
     * @return Chain Head bytes, or {@code null} in NONE mode
     */
    @Override
    public byte[] chainHead() {
        return chainHead == null ? null : chainHead.clone();
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof ResolvedHistoryTarget target
                && requestedTarget.equals(target.requestedTarget)
                && resolvedTransactionId.equals(target.resolvedTransactionId)
                && Objects.equals(commitTimestamp, target.commitTimestamp)
                && Objects.equals(mutationCount, target.mutationCount)
                && Arrays.equals(mutationDigest, target.mutationDigest)
                && Arrays.equals(chainHead, target.chainHead)
                && Objects.equals(signingKeyId, target.signingKeyId)
                && oidHighWater.equals(target.oidHighWater);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                requestedTarget,
                resolvedTransactionId,
                commitTimestamp,
                mutationCount,
                Arrays.hashCode(mutationDigest),
                Arrays.hashCode(chainHead),
                signingKeyId,
                oidHighWater);
    }
}
