package org.ozim.db.internal.storage.log;

import java.time.Instant;

/**
 * The terminal input of a committed transaction.
 *
 * <p>The commit timestamp is engine-assigned wall-clock time. The integrity
 * bytes are the mode-specific extension the integrity format owns; storage
 * carries them opaquely and enforces only that {@code NONE} carries none.</p>
 *
 * @param epochSeconds the commit instant epoch seconds
 * @param nanoseconds the commit instant nanoseconds, {@code 0..999999999}
 * @param integrityBytes the mode-specific integrity extension
 */
public record CommitRequest(long epochSeconds, int nanoseconds, byte[] integrityBytes) {

    /**
     * Validates and copies the request.
     *
     * @throws IllegalArgumentException when the nanoseconds are out of range or
     *     the integrity bytes are null
     */
    public CommitRequest {
        if (nanoseconds < 0 || nanoseconds > 999_999_999) {
            throw new IllegalArgumentException("Commit nanoseconds are 0..999999999 but were " + nanoseconds);
        }
        if (integrityBytes == null) {
            throw new IllegalArgumentException("Integrity bytes cannot be null");
        }
        integrityBytes = integrityBytes.clone();
    }

    /**
     * Creates a request from an instant.
     *
     * @param commitTimestamp the engine-assigned commit timestamp
     * @param integrityBytes the mode-specific integrity extension
     * @return the request
     * @throws IllegalArgumentException if the timestamp or the integrity bytes
     *     are null
     */
    public static CommitRequest of(Instant commitTimestamp, byte[] integrityBytes) {
        if (commitTimestamp == null) {
            throw new IllegalArgumentException("Commit timestamp cannot be null");
        }
        return new CommitRequest(commitTimestamp.getEpochSecond(), commitTimestamp.getNano(), integrityBytes);
    }

    @Override
    public byte[] integrityBytes() {
        return integrityBytes.clone();
    }
}
