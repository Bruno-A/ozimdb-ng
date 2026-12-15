package org.ozim.db.internal.engine;

import static org.ozim.db.internal.engine.VerificationFailures.failure;
import static org.ozim.db.internal.engine.VerificationFailures.issue;
import static org.ozim.db.internal.engine.VerificationFailures.mapCrypto;
import static org.ozim.db.internal.engine.VerificationFailures.mapPublication;
import static org.ozim.db.internal.engine.VerificationFailures.mapScanFailure;
import static org.ozim.db.internal.engine.VerificationFailures.transactionIdOf;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.integrity.Authenticity;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.VerificationIssue;
import org.ozim.db.api.integrity.VerificationIssueCode;
import org.ozim.db.api.integrity.VerificationPhase;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.integrity.VerificationStatus;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.internal.crypto.integrity.CommitIntegrityExtension;
import org.ozim.db.internal.crypto.integrity.CommitSignaturePreimage;
import org.ozim.db.internal.crypto.integrity.CryptoException;
import org.ozim.db.internal.crypto.integrity.HashChain;
import org.ozim.db.internal.crypto.integrity.SignatureEnvelope;
import org.ozim.db.internal.storage.log.LogRecord;
import org.ozim.db.internal.storage.log.LogScan;
import org.ozim.db.internal.storage.log.MutationLog;
import org.ozim.db.internal.storage.log.MutationLogConfig;
import org.ozim.db.internal.storage.log.MutationLogException;
import org.ozim.db.internal.storage.log.RecordType;
import org.ozim.db.internal.storage.log.SegmentLayout;
import org.ozim.db.internal.storage.log.TailState;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.CheckpointLayout;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.publication.PublicationDetail;
import org.ozim.db.internal.storage.publication.PublicationException;
import org.ozim.db.internal.storage.publication.PublicationNames;
import org.ozim.db.internal.storage.seam.NioDurableStorage;

/**
 * Complete-history integrity verification of one quiescent database directory.
 *
 * <p>The traversal order is the accepted one: configuration and crypto
 * availability, the authoritative Manifest (structure, signature, optional
 * expected Database UUID), the referenced checkpoint (structure, CRCs, SHA-256,
 * signature, counts, high-water marks, Manifest binding), then mutation
 * segments in ascending sequence whose transactions are validated in log
 * order — commit digest and count (by the log scan), chain link, chain head,
 * and signature — with the reconstructed chain head compared to the Manifest
 * when the checkpoint transaction is reached. The first failure stops all
 * further counting and is reported with its exact location; a short
 * incomplete final record and an inconsistent {@code LOCK} file are warnings,
 * never failures. Verification is strictly read-only. Key trust and issue
 * taxonomy mapping live in {@link HistoryEnvelopeVerifier} and
 * {@link VerificationFailures}.</p>
 */
final class FullHistoryVerifier {

    private static final int PAYLOAD_PREFIX_LENGTH = 4;
    private static final int FIXED_COMMIT_PAYLOAD_LENGTH = PAYLOAD_PREFIX_LENGTH + 8 + 4 + 4 + 32 + 4;

    private final Path directory;
    private final OfflineOptions options;
    private final DirectoryLease lease;
    private final HistoryEnvelopeVerifier envelopes = new HistoryEnvelopeVerifier();

    private Manifest manifest;
    private LogScan scan;

    private IntegrityMode mode;
    private UUID databaseUuid;
    private Long checkpointSequence;
    private TransactionId verifiedThrough;
    private byte[] reportHead;
    private byte[] currentHead;
    private long checkpointTransactionId;
    private boolean checkpointReached;

    private long transactions;
    private long mutationRecords;
    private long segments;
    private long checkpoints;

    private final List<VerificationIssue> warnings = new ArrayList<>();
    private List<String> ignoredCheckpoints = List.of();

    FullHistoryVerifier(Path directory, OfflineOptions options) {
        this(directory, options, null);
    }

    FullHistoryVerifier(Path directory, OfflineOptions options, DirectoryLease lease) {
        this.directory = directory.toAbsolutePath().normalize();
        this.options = options;
        this.lease = lease;
    }

    /** The decoded authoritative Manifest, valid after a {@code VALID} verification. */
    Manifest manifest() {
        return manifest;
    }

    /** The read-only log scan, valid after a {@code VALID} verification. */
    LogScan scan() {
        return scan;
    }

    /** The configured key-trust state, valid after a {@code VALID} verification. */
    HistoryEnvelopeVerifier envelopes() {
        return envelopes;
    }

    VerificationReport verify() {
        VerificationStatus failureStatus = null;
        VerificationIssue failure = null;
        try {
            run();
        } catch (VerificationFailures.FirstFailure abort) {
            failureStatus = abort.status();
            failure = abort.issue();
        }
        VerificationStatus status = failure == null ? VerificationStatus.VALID : failureStatus;
        Authenticity authenticity = status == VerificationStatus.VALID && mode == IntegrityMode.SIGNED_HASH_CHAIN
                ? Authenticity.VERIFIED
                : Authenticity.NOT_PROVIDED;
        return ApiInternals.verificationReport(
                status,
                authenticity,
                mode,
                databaseUuid,
                checkpointSequence,
                verifiedThrough,
                mode == IntegrityMode.NONE ? null : reportHead,
                new VerificationReport.Counts(transactions, mutationRecords, segments, checkpoints),
                warnings,
                ignoredCheckpoints,
                Optional.ofNullable(failure));
    }

    private void run() {
        manifest = loadManifest();
        mode = manifest.integrityMode();
        databaseUuid = manifest.databaseUuid();
        checkpointSequence = manifest.checkpointSequence();
        envelopes.configureTrust(mode, ApiInternals.verificationKeys(options));
        requireExpectedUuid(manifest);
        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
            envelopes.verifyManifestSignature(manifest);
        }
        Checkpoint checkpoint = loadCheckpoint(manifest);
        checkpointTransactionId = checkpoint.header().transactionId();
        checkpoints = 1;
        ignoredCheckpoints = HistorySourceInventory.ignoredCheckpoints(directory, manifest, envelopes);
        runRecordTraversal(manifest);
    }

    private Manifest loadManifest() {
        byte[] encoded = readArtifact(
                directory.resolve(PublicationNames.MANIFEST), PublicationNames.MANIFEST, VerificationPhase.MANIFEST);
        try {
            return Manifest.decode(encoded, PublicationNames.MANIFEST);
        } catch (PublicationException exception) {
            throw failure(mapPublication(exception, VerificationPhase.MANIFEST, PublicationNames.MANIFEST));
        }
    }

    private Checkpoint loadCheckpoint(Manifest manifest) {
        String artifact = CheckpointLayout.relativeName(manifest.checkpointSequence());
        byte[] encoded = readArtifact(
                CheckpointLayout.fileFor(CheckpointLayout.directory(directory), manifest.checkpointSequence()),
                artifact,
                VerificationPhase.CHECKPOINT);
        Checkpoint checkpoint;
        try {
            checkpoint = Checkpoint.decode(encoded, artifact);
        } catch (PublicationException exception) {
            VerificationIssue mapped = mapPublication(exception, VerificationPhase.CHECKPOINT, artifact);
            if (mapped.checkpointSequence() == null) {
                mapped = new VerificationIssue(
                        mapped.code(),
                        mapped.phase(),
                        mapped.artifact(),
                        mapped.byteOffset(),
                        mapped.segmentSequence(),
                        mapped.recordTypeId(),
                        mapped.transactionId(),
                        manifest.checkpointSequence(),
                        mapped.keyId(),
                        mapped.expected(),
                        mapped.actual());
            }
            throw failure(mapped);
        }
        try {
            manifest.requireBinds(checkpoint);
        } catch (PublicationException exception) {
            PublicationDetail detail = exception.detail();
            throw failure(issue(
                    VerificationIssueCode.METADATA_MISMATCH,
                    VerificationPhase.CHECKPOINT,
                    artifact,
                    null,
                    manifest.checkpointSequence(),
                    null,
                    null,
                    null,
                    detail == null ? null : detail.expected(),
                    detail == null ? null : detail.actual()));
        }
        if (!checkpoint.header().databaseUuid().equals(manifest.databaseUuid())) {
            throw failure(issue(
                    VerificationIssueCode.METADATA_MISMATCH,
                    VerificationPhase.CHECKPOINT,
                    artifact,
                    null,
                    manifest.checkpointSequence(),
                    null,
                    null,
                    null,
                    manifest.databaseUuid().toString(),
                    checkpoint.header().databaseUuid().toString()));
        }
        if (checkpoint.header().integrityMode() != manifest.integrityMode()) {
            throw failure(issue(
                    VerificationIssueCode.METADATA_MISMATCH,
                    VerificationPhase.CHECKPOINT,
                    artifact,
                    null,
                    manifest.checkpointSequence(),
                    null,
                    null,
                    null,
                    manifest.integrityMode().name(),
                    checkpoint.header().integrityMode().name()));
        }
        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
            envelopes.verifyCheckpointSignature(checkpoint, artifact);
        }
        try {
            CheckpointReplay.replay(checkpoint);
        } catch (LogReplay.ReplayCorruption exception) {
            VerificationIssueCode code = VerificationIssueCode.INVALID_FIELD;
            String message = String.valueOf(exception.getMessage());
            if (message.contains("counts do not match")) {
                code = VerificationIssueCode.COUNT_MISMATCH;
            } else if (message.contains("high-water")) {
                code = VerificationIssueCode.HIGH_WATER_MISMATCH;
            }
            throw failure(issue(
                    code,
                    VerificationPhase.CHECKPOINT,
                    artifact,
                    null,
                    manifest.checkpointSequence(),
                    null,
                    null,
                    null,
                    null,
                    null));
        }
        return checkpoint;
    }

    private void requireExpectedUuid(Manifest manifest) {
        UUID expected = ApiInternals.expectedDatabaseUuid(options);
        if (expected != null && !expected.equals(manifest.databaseUuid())) {
            throw failure(issue(
                    VerificationIssueCode.DATABASE_UUID_MISMATCH,
                    VerificationPhase.MANIFEST,
                    PublicationNames.MANIFEST,
                    null,
                    manifest.checkpointSequence(),
                    null,
                    null,
                    null,
                    expected.toString(),
                    manifest.databaseUuid().toString()));
        }
    }

    private void runRecordTraversal(Manifest manifest) {
        if (mode != IntegrityMode.NONE) {
            currentHead = HashChain.genesis(databaseUuid);
        }
        if (checkpointTransactionId == 0) {
            if (mode != IntegrityMode.NONE) {
                verifyCheckpointChainHead(manifest, currentHead);
                reportHead = currentHead;
            }
            verifiedThrough = TransactionId.genesis();
            checkpointReached = true;
        }
        MutationLogConfig config = MutationLogConfig.builder(
                        SegmentLayout.directory(directory), databaseUuid, mode, new NioDurableStorage())
                .build();
        LogScan scan;
        MutationLogException scanFailure = null;
        try {
            scan = MutationLog.inspect(config);
        } catch (MutationLogException exception) {
            scanFailure = exception;
            scan = exception.partialScan();
        }
        this.scan = scan;
        processRecords(scan == null ? List.of() : scan.records(), manifest);
        if (scanFailure != null) {
            segments = scan == null ? 0 : scan.verifiedSegmentCount();
            throw failure(mapScanFailure(scanFailure));
        }
        segments = scan.verifiedSegmentCount();
        requireCheckpointReached(manifest);
        if (scan.tailState() != TailState.CLEAN || scan.unresolvedTransaction() != null) {
            long tailOffset = scan.completeActiveSegmentLength();
            if (scan.unresolvedTransaction() != null) {
                long reserved = scan.unresolvedTransaction().transactionId();
                for (LogRecord record : scan.records()) {
                    if (record.type() == RecordType.TRANSACTION_BEGIN && record.transactionId() == reserved) {
                        tailOffset = record.byteOffset();
                        break;
                    }
                }
            }
            warnings.add(issue(
                    VerificationIssueCode.RECOVERABLE_CRASH_TAIL,
                    VerificationPhase.RECORD,
                    SegmentLayout.relativeName(scan.activeSegmentSequence()),
                    tailOffset,
                    null,
                    scan.activeSegmentSequence(),
                    null,
                    scan.unresolvedTransaction() == null
                            ? null
                            : scan.unresolvedTransaction().transactionId(),
                    null,
                    null,
                    null));
        }
        VerificationIssue lockWarning;
        if (lease != null) {
            byte[] lockBytes;
            try {
                lockBytes = lease.read();
            } catch (IOException exception) {
                lockBytes = null;
            }
            lockWarning = HistorySourceInventory.lockWarningBytes(databaseUuid, lockBytes);
        } else {
            lockWarning = HistorySourceInventory.lockWarning(directory, databaseUuid);
        }
        if (lockWarning != null) {
            warnings.add(lockWarning);
        }
    }

    private void processRecords(List<LogRecord> records, Manifest manifest) {
        long pendingMutations = 0;
        for (LogRecord record : records) {
            switch (record.type()) {
                case TRANSACTION_BEGIN -> {
                    // The scan has already validated the reservation boundary.
                }
                case SCHEMA_DEFINE, INDEX_DEFINE, INDEX_DROP, OBJECT_PUT, OBJECT_DELETE -> pendingMutations++;
                case ABORT -> {
                    mutationRecords += pendingMutations;
                    pendingMutations = 0;
                }
                case COMMIT -> {
                    try {
                        pendingMutations = verifyCommit(record, pendingMutations, manifest);
                    } catch (VerificationFailures.FirstFailure abort) {
                        segments = Math.max(segments, record.segmentSequence() - 1);
                        throw abort;
                    }
                }
            }
        }
    }

    private long verifyCommit(LogRecord record, long pendingMutations, Manifest manifest) {
        String artifact = SegmentLayout.relativeName(record.segmentSequence());
        long transactionId = record.transactionId();
        if (mode == IntegrityMode.NONE) {
            applyCommit(transactionId, pendingMutations, manifest, null);
            return 0;
        }
        byte[] payload = record.payload();
        if (payload.length < FIXED_COMMIT_PAYLOAD_LENGTH) {
            throw failure(commitIssue(
                    VerificationIssueCode.INVALID_FRAME, record, artifact, null, null));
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
            throw failure(commitIssue(
                    VerificationIssueCode.INVALID_FRAME, record, artifact, null, null));
        }
        byte[] integrity = new byte[integrityLength];
        buffer.get(integrity);
        CommitIntegrityExtension.Decoded decoded;
        try {
            decoded = CommitIntegrityExtension.decode(mode, integrity);
        } catch (CryptoException exception) {
            throw failure(mapCrypto(
                    exception,
                    VerificationPhase.COMMIT,
                    artifact,
                    record.byteOffset(),
                    null,
                    record.segmentSequence(),
                    (long) record.type().id(),
                    transactionId,
                    null));
        }
        if (!Arrays.equals(currentHead, decoded.previousChainHead())) {
            throw failure(commitIssue(
                    VerificationIssueCode.CHAIN_LINK_MISMATCH,
                    record,
                    artifact,
                    HexFormat.of().formatHex(currentHead),
                    HexFormat.of().formatHex(decoded.previousChainHead())));
        }
        byte[] expectedHead;
        try {
            expectedHead = HashChain.advance(
                    currentHead, databaseUuid, 1, 0, transactionId, epochSeconds, nanoseconds, mutationCount,
                    mutationDigest);
        } catch (CryptoException exception) {
            throw failure(mapCrypto(
                    exception,
                    VerificationPhase.CHAIN,
                    artifact,
                    record.byteOffset(),
                    null,
                    record.segmentSequence(),
                    (long) record.type().id(),
                    transactionId,
                    null));
        }
        if (!Arrays.equals(expectedHead, decoded.chainHead())) {
            throw failure(commitIssue(
                    VerificationIssueCode.CHAIN_HEAD_MISMATCH,
                    record,
                    artifact,
                    HexFormat.of().formatHex(expectedHead),
                    HexFormat.of().formatHex(decoded.chainHead())));
        }
        if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
            SignatureEnvelope envelope = decoded.envelope();
            if (envelope == null) {
                throw failure(commitIssue(
                        VerificationIssueCode.MISSING_SIGNATURE, record, artifact, null, null));
            }
            byte[] preimage = CommitSignaturePreimage.build(
                    databaseUuid, transactionId, expectedHead, envelope.keyId(), envelope.publicKeyFingerprint());
            envelopes.checkEnvelope(
                    envelope,
                    preimage,
                    VerificationPhase.COMMIT,
                    artifact,
                    record.byteOffset(),
                    null,
                    record.segmentSequence(),
                    (long) record.type().id(),
                    transactionId);
        }
        currentHead = expectedHead;
        applyCommit(transactionId, pendingMutations, manifest, expectedHead);
        return 0;
    }

    private VerificationIssue commitIssue(
            VerificationIssueCode code, LogRecord record, String artifact, String expected, String actual) {
        VerificationPhase phase = code == VerificationIssueCode.CHAIN_LINK_MISMATCH
                        || code == VerificationIssueCode.CHAIN_HEAD_MISMATCH
                ? VerificationPhase.CHAIN
                : VerificationPhase.COMMIT;
        return issue(
                code,
                phase,
                artifact,
                record.byteOffset(),
                null,
                record.segmentSequence(),
                (long) record.type().id(),
                record.transactionId(),
                null,
                expected,
                actual);
    }

    private void applyCommit(long transactionId, long pendingMutations, Manifest manifest, byte[] headAfter) {
        if (transactionId == checkpointTransactionId) {
            if (mode != IntegrityMode.NONE) {
                verifyCheckpointChainHead(manifest, headAfter);
            }
            checkpointReached = true;
        }
        transactions++;
        mutationRecords += pendingMutations;
        verifiedThrough = transactionIdOf(transactionId);
        reportHead = headAfter;
    }

    private void verifyCheckpointChainHead(Manifest manifest, byte[] reconstructed) {
        if (!Arrays.equals(manifest.chainHead(), reconstructed)) {
            throw failure(issue(
                    VerificationIssueCode.CHAIN_HEAD_MISMATCH,
                    VerificationPhase.CHAIN,
                    PublicationNames.MANIFEST,
                    null,
                    manifest.checkpointSequence(),
                    null,
                    null,
                    null,
                    HexFormat.of().formatHex(reconstructed),
                    HexFormat.of().formatHex(manifest.chainHead())));
        }
    }

    private void requireCheckpointReached(Manifest manifest) {
        if (checkpointReached || checkpointTransactionId == 0) {
            return;
        }
        long reached = verifiedThrough == null ? 0 : verifiedThrough.value();
        VerificationIssueCode code = mode == IntegrityMode.NONE
                ? VerificationIssueCode.SEQUENCE_MISMATCH
                : VerificationIssueCode.CHAIN_HEAD_MISMATCH;
        String expected = mode == IntegrityMode.NONE
                ? Long.toString(checkpointTransactionId)
                : HexFormat.of().formatHex(manifest.chainHead());
        String actual = mode == IntegrityMode.NONE
                ? Long.toString(reached)
                : HexFormat.of().formatHex(currentHead);
        throw failure(issue(
                code,
                VerificationPhase.CHAIN,
                PublicationNames.MANIFEST,
                null,
                manifest.checkpointSequence(),
                null,
                null,
                null,
                expected,
                actual));
    }

    private byte[] readArtifact(Path file, String artifact, VerificationPhase phase) {
        try {
            return Files.readAllBytes(file);
        } catch (NoSuchFileException exception) {
            throw failure(issue(
                    VerificationIssueCode.MISSING_ARTIFACT,
                    phase,
                    artifact,
                    null,
                    checkpointSequence,
                    null,
                    null,
                    null,
                    "the artifact",
                    "absent"));
        } catch (IOException exception) {
            throw failure(issue(
                    VerificationIssueCode.IO_ERROR,
                    phase,
                    artifact,
                    null,
                    checkpointSequence,
                    null,
                    null,
                    null,
                    "readable bytes",
                    "unreadable"));
        }
    }
}
