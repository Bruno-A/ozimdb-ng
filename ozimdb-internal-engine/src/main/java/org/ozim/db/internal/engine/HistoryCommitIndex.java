package org.ozim.db.internal.engine;

import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.ResolvedHistoryTarget;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.internal.crypto.integrity.CommitIntegrityExtension;
import org.ozim.db.internal.crypto.integrity.CryptoException;
import org.ozim.db.internal.crypto.integrity.HashChain;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;
import org.ozim.db.internal.storage.log.LogRecord;
import org.ozim.db.internal.storage.log.LogScan;

/**
 * The committed-transaction metadata of one verified source: every commit's
 * timestamp, mutation count and digest, chain head, signing key, and the OID
 * and index high-water marks after it, read from the read-only log scan.
 *
 * <p>Resolution compares commit metadata only: a transaction target resolves
 * exactly (genesis {@code 0} included, aborted and beyond-head identities
 * rejected), and a timestamp target selects the greatest
 * {@code (commit timestamp, transaction ID)} pair at or before the instant,
 * so a non-monotonic wall clock cannot skew the outcome. High-water marks are
 * the greatest ever committed identities (deleted objects included), so the
 * resolved OID high-water is the next allocator value after the target.</p>
 */
final class HistoryCommitIndex {

    private static final int PAYLOAD_PREFIX_LENGTH = 4;
    private static final int FIXED_COMMIT_LENGTH = PAYLOAD_PREFIX_LENGTH + 8 + 4 + 4 + 32 + 4;

    /** One committed transaction's resolution metadata. */
    record Commit(
            long transactionId,
            Instant timestamp,
            long mutationCount,
            byte[] mutationDigest,
            byte[] chainHead,
            KeyId signingKeyId,
            long oidHighWaterAfter,
            long indexHighWaterAfter) {

        Commit {
            mutationDigest = mutationDigest == null ? null : mutationDigest.clone();
            chainHead = chainHead == null ? null : chainHead.clone();
        }

        @Override
        public byte[] mutationDigest() {
            return mutationDigest == null ? null : mutationDigest.clone();
        }

        @Override
        public byte[] chainHead() {
            return chainHead == null ? null : chainHead.clone();
        }
    }

    /** The requested target names no committed transaction. */
    static final class TargetNotFound extends RuntimeException {

        private static final long serialVersionUID = 1L;

        TargetNotFound(String message) {
            super(message);
        }
    }

    private final List<Commit> commits;

    HistoryCommitIndex(LogScan scan, IntegrityMode mode) {
        this.commits = build(scan, mode);
    }

    boolean isCommitted(long transactionId) {
        return commit(transactionId).isPresent();
    }

    Optional<Commit> commit(long transactionId) {
        return commits.stream().filter(commit -> commit.transactionId() == transactionId).findFirst();
    }

    /** The greatest committed OID at or before the transaction, {@code 0} at genesis. */
    long greatestOidAt(long transactionId) {
        if (transactionId == 0) {
            return 0;
        }
        return commit(transactionId).map(commit -> commit.oidHighWaterAfter() - 1).orElse(0L);
    }

    /** The greatest committed Index ID at or before the transaction, {@code 0} at genesis. */
    long greatestIndexAt(long transactionId) {
        if (transactionId == 0) {
            return 0;
        }
        return commit(transactionId).map(Commit::indexHighWaterAfter).orElse(0L);
    }

    /**
     * Resolves one history target against the commit metadata.
     *
     * @param requested the requested selector
     * @param databaseUuid the verified source identity, for the genesis chain head
     * @param mode the verified source integrity mode
     * @return the resolved target
     * @throws TargetNotFound when a transaction target is aborted, unknown, or beyond the head
     */
    ResolvedHistoryTarget resolve(HistoryTarget requested, UUID databaseUuid, IntegrityMode mode) {
        if (requested instanceof HistoryTarget.AtTransaction atTransaction) {
            long transactionId = atTransaction.transactionId().value();
            if (transactionId == 0) {
                return genesis(requested, databaseUuid, mode);
            }
            Commit commit = commit(transactionId)
                    .orElseThrow(() -> new TargetNotFound(
                            "Transaction " + transactionId + " is not a committed transaction of the source"));
            return resolved(requested, commit);
        }
        Instant instant = ((HistoryTarget.AtOrBefore) requested).instant();
        Commit best = null;
        for (Commit commit : commits) {
            if (commit.timestamp().isAfter(instant)) {
                continue;
            }
            if (best == null
                    || commit.timestamp().compareTo(best.timestamp()) > 0
                    || (commit.timestamp().equals(best.timestamp())
                            && commit.transactionId() > best.transactionId())) {
                best = commit;
            }
        }
        return best == null ? genesis(requested, databaseUuid, mode) : resolved(requested, best);
    }

    private static ResolvedHistoryTarget genesis(HistoryTarget requested, UUID databaseUuid, IntegrityMode mode) {
        return new ResolvedHistoryTarget(
                requested,
                TransactionId.genesis(),
                null,
                null,
                null,
                mode == IntegrityMode.NONE ? null : HashChain.genesis(databaseUuid),
                null,
                Oid.of(1));
    }

    private static ResolvedHistoryTarget resolved(HistoryTarget requested, Commit commit) {
        return new ResolvedHistoryTarget(
                requested,
                TransactionId.of(commit.transactionId()),
                commit.timestamp(),
                commit.mutationCount(),
                commit.mutationDigest(),
                commit.chainHead(),
                commit.signingKeyId(),
                Oid.of(commit.oidHighWaterAfter()));
    }

    private static List<Commit> build(LogScan scan, IntegrityMode mode) {
        List<Commit> commits = new ArrayList<>();
        long greatestOid = 0;
        long greatestIndex = 0;
        long pendingOid = 0;
        long pendingIndex = 0;
        for (LogRecord record : scan.records()) {
            switch (record.type()) {
                case TRANSACTION_BEGIN -> {
                    pendingOid = 0;
                    pendingIndex = 0;
                }
                case OBJECT_PUT -> pendingOid = Math.max(pendingOid, putIdentity(record));
                case INDEX_DEFINE -> pendingIndex = Math.max(pendingIndex, defineIdentity(record).value());
                case ABORT -> {
                    pendingOid = 0;
                    pendingIndex = 0;
                }
                case COMMIT -> {
                    greatestOid = Math.max(greatestOid, pendingOid);
                    greatestIndex = Math.max(greatestIndex, pendingIndex);
                    commits.add(parseCommit(record, mode, greatestOid + 1, greatestIndex));
                    pendingOid = 0;
                    pendingIndex = 0;
                }
                default -> {
                    // SCHEMA_DEFINE and OBJECT_DELETE carry no allocator identity.
                }
            }
        }
        return List.copyOf(commits);
    }

    private static Commit parseCommit(LogRecord record, IntegrityMode mode, long oidHighWaterAfter,
            long indexHighWaterAfter) {
        byte[] payload = record.payload();
        if (payload.length < FIXED_COMMIT_LENGTH) {
            throw new LogReplay.ReplayCorruption(
                    "A committed transaction carries a short commit payload: " + record.transactionId());
        }
        ByteBuffer buffer = ByteBuffer.wrap(payload);
        buffer.position(PAYLOAD_PREFIX_LENGTH);
        long epochSeconds = buffer.getLong();
        int nanoseconds = buffer.getInt();
        long mutationCount = Integer.toUnsignedLong(buffer.getInt());
        byte[] digest = new byte[32];
        buffer.get(digest);
        int integrityLength = buffer.getInt();
        byte[] chainHead = null;
        KeyId signingKeyId = null;
        if (mode != IntegrityMode.NONE) {
            if (integrityLength < 0 || integrityLength > buffer.remaining()) {
                throw new LogReplay.ReplayCorruption(
                        "A committed transaction carries a malformed integrity extension: "
                                + record.transactionId());
            }
            byte[] integrity = new byte[integrityLength];
            buffer.get(integrity);
            try {
                CommitIntegrityExtension.Decoded decoded = CommitIntegrityExtension.decode(mode, integrity);
                chainHead = decoded.chainHead();
                if (decoded.envelope() != null) {
                    signingKeyId = decoded.envelope().keyId();
                }
            } catch (CryptoException exception) {
                throw new LogReplay.ReplayCorruption(
                        "A committed transaction's integrity extension cannot be decoded: "
                                + record.transactionId(),
                        exception);
            }
        }
        return new Commit(
                record.transactionId(),
                Instant.ofEpochSecond(epochSeconds, nanoseconds),
                mutationCount,
                digest,
                chainHead,
                signingKeyId,
                oidHighWaterAfter,
                indexHighWaterAfter);
    }

    private static long putIdentity(LogRecord record) {
        try {
            // Validates the payload prefix and identity fields; the OID itself
            // is the length-prefixed identity the codec writes after the prefix.
            SchemaValueCodec.decodeObjectPutIdentity(record.payload());
        } catch (SchemaValueCodecException exception) {
            throw new LogReplay.ReplayCorruption(
                    "A committed OBJECT_PUT identity is malformed: " + exception.getMessage(), exception);
        }
        return ByteBuffer.wrap(record.payload()).getLong(4);
    }

    private static org.ozim.db.api.index.IndexId defineIdentity(LogRecord record) {
        try {
            return SchemaValueCodec.decodeIndexDefinePayload(record.payload()).indexId();
        } catch (SchemaValueCodecException exception) {
            throw new LogReplay.ReplayCorruption(
                    "A committed INDEX_DEFINE payload is malformed: " + exception.getMessage(), exception);
        }
    }
}
