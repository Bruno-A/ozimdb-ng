package org.ozim.db.test.support.fault;

import java.nio.file.Path;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.integrity.IntegrityMode;

/**
 * The artifact and offset at which a durable boundary was reached.
 *
 * <p>A point is immutable and describes where the operation happened: the
 * artifact path, the byte offset or length involved, the transaction identity
 * when it is known, and the integrity mode in force.</p>
 */
public record FaultPoint(
        Path artifact,
        Long byteOffset,
        Long length,
        TransactionId transactionId,
        IntegrityMode integrityMode) {

    /**
     * Creates a point without a known transaction identity.
     *
     * @param artifact the affected artifact
     * @param byteOffset the affected byte offset, or {@code null}
     * @param length the affected length, or {@code null}
     * @param integrityMode the integrity mode in force
     */
    public FaultPoint(Path artifact, Long byteOffset, Long length, IntegrityMode integrityMode) {
        this(artifact, byteOffset, length, null, integrityMode);
    }

    /**
     * Creates a point without an integrity mode.
     *
     * @param artifact the affected artifact
     * @param byteOffset the affected byte offset, or {@code null}
     * @param length the affected length, or {@code null}
     */
    public FaultPoint(Path artifact, Long byteOffset, Long length) {
        this(artifact, byteOffset, length, null, null);
    }
}
