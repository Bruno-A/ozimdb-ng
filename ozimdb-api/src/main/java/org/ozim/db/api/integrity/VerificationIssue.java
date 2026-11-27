package org.ozim.db.api.integrity;

import org.ozim.db.api.TransactionId;

/**
 * One structured verification warning or first failure.
 *
 * <p>The code and phase are always present. Artifact, numeric locations, key ID,
 * and expected/actual text are {@code null} when inapplicable.</p>
 *
 * @param code closed schema-version-1 issue code
 * @param phase phase that observed the issue
 * @param artifact database-relative artifact path, or {@code null}
 * @param byteOffset byte offset within the artifact, or {@code null}
 * @param segmentSequence segment sequence, or {@code null}
 * @param recordTypeId record type ID, or {@code null}
 * @param transactionId transaction identity, or {@code null}
 * @param checkpointSequence checkpoint sequence, or {@code null}
 * @param keyId key identity, or {@code null}
 * @param expected canonical expected text, or {@code null}
 * @param actual canonical actual text, or {@code null}
 */
public record VerificationIssue(
        VerificationIssueCode code,
        VerificationPhase phase,
        String artifact,
        Long byteOffset,
        Long segmentSequence,
        Long recordTypeId,
        TransactionId transactionId,
        Long checkpointSequence,
        KeyId keyId,
        String expected,
        String actual) {
    public VerificationIssue {
        if (code == null || phase == null) {
            throw new IllegalArgumentException("Verification issue code and phase cannot be null");
        }
        requireNonNegative(byteOffset, "Byte offset");
        requireNonNegative(segmentSequence, "Segment sequence");
        requireNonNegative(recordTypeId, "Record type ID");
        requireNonNegative(checkpointSequence, "Checkpoint sequence");
    }

    private static void requireNonNegative(Long value, String label) {
        if (value != null && value < 0) {
            throw new IllegalArgumentException(label + " cannot be negative");
        }
    }
}
