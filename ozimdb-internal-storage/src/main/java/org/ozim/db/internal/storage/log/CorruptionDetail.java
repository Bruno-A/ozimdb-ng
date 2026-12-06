package org.ozim.db.internal.storage.log;

/**
 * One precise location of a durable-corruption finding.
 *
 * <p>The fields mirror the accepted verification issue shape so the engine can
 * copy them into a {@code VerificationIssue} without inventing data: the
 * artifact is database-relative, byte offsets are absolute, and expected and
 * actual are canonical text.</p>
 *
 * @param artifact the database-relative artifact path, or {@code null}
 * @param byteOffset the absolute byte offset, or {@code null}
 * @param segmentSequence the segment sequence, or {@code null}
 * @param recordTypeId the record type identifier, or {@code null}
 * @param transactionId the transaction identity when known, or {@code null}
 * @param expected the canonical expected text, or {@code null}
 * @param actual the canonical actual text, or {@code null}
 */
public record CorruptionDetail(
        String artifact,
        Long byteOffset,
        Long segmentSequence,
        Integer recordTypeId,
        Long transactionId,
        String expected,
        String actual) {

    /**
     * Returns a copy of this detail at a different byte offset.
     *
     * @param offset the new absolute offset
     * @return the relocated detail
     */
    CorruptionDetail at(long offset) {
        return new CorruptionDetail(artifact, offset, segmentSequence, recordTypeId, transactionId, expected, actual);
    }

    /**
     * Returns a copy of this detail bound to a transaction identity.
     *
     * @param identity the transaction identity
     * @return the rebound detail
     */
    CorruptionDetail withTransaction(long identity) {
        return new CorruptionDetail(
                artifact, byteOffset, segmentSequence, recordTypeId, identity, expected, actual);
    }
}
