package org.ozim.db.internal.storage.log;

/**
 * One interpreted record of the mutation log, with its exact location.
 *
 * @param type the record type
 * @param flags the record flags
 * @param transactionId the transaction identity carried by the envelope
 * @param payload the exact payload bytes, including the version prefix
 * @param segmentSequence the segment that holds the record
 * @param byteOffset the absolute byte offset of the record in its segment
 */
public record LogRecord(
        RecordType type, int flags, long transactionId, byte[] payload, long segmentSequence, long byteOffset) {

    /**
     * Validates and copies the record.
     */
    public LogRecord {
        if (type == null) {
            throw new IllegalArgumentException("Record type cannot be null");
        }
        if (payload == null) {
            throw new IllegalArgumentException("Payload cannot be null");
        }
        if (byteOffset < 0) {
            throw new IllegalArgumentException("A byte offset cannot be negative");
        }
        payload = payload.clone();
    }

    @Override
    public byte[] payload() {
        return payload.clone();
    }

    /**
     * Tells whether the record carries the skippable-optional flag.
     *
     * @return {@code true} when flag bit 0 is set
     */
    public boolean isSkippableOptional() {
        return (flags & StorageFormat.FLAG_SKIPPABLE_OPTIONAL) != 0;
    }
}
