package org.ozim.db.internal.engine;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.internal.crypto.integrity.CommitIntegrityExtension;
import org.ozim.db.internal.crypto.integrity.CryptoException;
import org.ozim.db.internal.crypto.integrity.HashChain;
import org.ozim.db.internal.storage.log.LogRecord;
import org.ozim.db.internal.storage.log.LogScan;
import org.ozim.db.internal.storage.log.RecordType;
import org.ozim.db.internal.storage.log.SegmentLayout;

/** Validates the committed recovery path after the authoritative checkpoint. */
final class CommitChainVerifier {

    private static final int PAYLOAD_PREFIX_LENGTH = 4;
    private static final int FIXED_COMMIT_PAYLOAD_LENGTH = PAYLOAD_PREFIX_LENGTH + 8 + 4 + 4 + 32 + 4;

    private CommitChainVerifier() {
    }

    static byte[] verify(
            PublishedAuthority authority,
            LogScan scan,
            IntegrityKeys keys,
            DurabilityProfile profile,
            Path directory) {
        if (authority.integrityMode() == IntegrityMode.NONE) {
            return HashChain.noneHead();
        }
        byte[] head = authority.manifest().chainHead();
        long checkpointTransactionId = authority.checkpoint().header().transactionId();
        for (LogRecord record : scan.records()) {
            if (record.type() != RecordType.COMMIT || record.transactionId() <= checkpointTransactionId) {
                continue;
            }
            head = verifyCommit(authority, record, head, keys, profile, directory);
        }
        return head;
    }

    private static byte[] verifyCommit(
            PublishedAuthority authority,
            LogRecord record,
            byte[] previous,
            IntegrityKeys keys,
            DurabilityProfile profile,
            Path directory) {
        Path artifact = SegmentLayout.fileFor(SegmentLayout.directory(directory), record.segmentSequence());
        byte[] payload = record.payload();
        if (payload.length < FIXED_COMMIT_PAYLOAD_LENGTH) {
            throw corrupt(profile, artifact, record, "a complete commit payload", "a short payload");
        }
        ByteBuffer buffer = ByteBuffer.wrap(payload);
        buffer.position(PAYLOAD_PREFIX_LENGTH);
        long epochSeconds = buffer.getLong();
        int nanoseconds = buffer.getInt();
        int mutationCount = buffer.getInt();
        byte[] mutationDigest = new byte[32];
        buffer.get(mutationDigest);
        int integrityLength = buffer.getInt();
        if (integrityLength != buffer.remaining()) {
            throw corrupt(profile, artifact, record, "an exact integrity length", Integer.toString(integrityLength));
        }
        byte[] integrity = new byte[integrityLength];
        buffer.get(integrity);
        CommitIntegrityExtension.Decoded decoded;
        try {
            decoded = CommitIntegrityExtension.decode(authority.integrityMode(), integrity);
        } catch (CryptoException exception) {
            throw EngineFailures.corruption(
                    profile, artifact, record.byteOffset(), "a valid commit integrity extension",
                    "a malformed extension", "A committed integrity extension is malformed", exception);
        }
        if (!Arrays.equals(previous, decoded.previousChainHead())) {
            throw EngineFailures.corruption(
                    profile, artifact, record.byteOffset(), HexFormat.of().formatHex(previous),
                    HexFormat.of().formatHex(decoded.previousChainHead()),
                    "A committed chain link does not continue the authoritative recovery path", null);
        }
        byte[] expected;
        try {
            expected = HashChain.advance(
                    previous, authority.databaseUuid(), 1, 0, record.transactionId(), epochSeconds,
                    nanoseconds, mutationCount, mutationDigest);
        } catch (CryptoException exception) {
            throw EngineFailures.corruption(
                    profile, artifact, record.byteOffset(), "a computable chain head", "unavailable",
                    "A committed chain head could not be recomputed", exception);
        }
        if (!Arrays.equals(expected, decoded.chainHead())) {
            throw EngineFailures.corruption(
                    profile, artifact, record.byteOffset(), HexFormat.of().formatHex(expected),
                    HexFormat.of().formatHex(decoded.chainHead()),
                    "A committed chain head does not match its canonical preimage", null);
        }
        keys.verifyCommit(
                authority.databaseUuid(), record.transactionId(), expected, decoded.envelope(),
                SegmentLayout.relativeName(record.segmentSequence()));
        return expected;
    }

    private static DurabilityException corrupt(
            DurabilityProfile profile, Path artifact, LogRecord record, String expected, String actual) {
        return EngineFailures.corruption(
                profile, artifact, record.byteOffset(), expected, actual,
                "A committed recovery record is malformed", null);
    }
}
