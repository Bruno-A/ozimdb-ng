package org.ozim.db.internal.engine;

import org.ozim.db.api.TransactionId;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.integrity.VerificationIssue;
import org.ozim.db.api.integrity.VerificationIssueCode;
import org.ozim.db.api.integrity.VerificationPhase;
import org.ozim.db.api.integrity.VerificationStatus;
import org.ozim.db.internal.crypto.integrity.CryptoException;
import org.ozim.db.internal.storage.log.CorruptionDetail;
import org.ozim.db.internal.storage.log.MutationLogException;
import org.ozim.db.internal.storage.publication.PublicationDetail;
import org.ozim.db.internal.storage.publication.PublicationException;

/**
 * Verification issue construction and the mapping from internal failure
 * taxonomies to the closed version-1 verification issue codes.
 *
 * <p>Trust-resolution failures (untrusted Key ID, fingerprint mismatch, Key ID
 * reuse) carry phase {@code KEY} wherever they are detected; a signature
 * mismatch carries the artifact's phase. Missing trust configuration, invalid
 * key configuration, unavailable crypto, and environmental reads are
 * {@code UNVERIFIABLE}; every definitive artifact defect is {@code INVALID}.
 * A canonical-ordering violation has no dedicated code in the closed set and
 * reports {@code INVALID_FIELD} at the record.</p>
 */
final class VerificationFailures {

    private VerificationFailures() {
    }

    static TransactionId transactionIdOf(long value) {
        return value == 0 ? TransactionId.genesis() : TransactionId.of(value);
    }

    static VerificationStatus statusOf(VerificationIssueCode code) {
        return switch (code) {
            case MISSING_TRUST_CONFIGURATION, INVALID_KEY_CONFIGURATION, CRYPTO_UNAVAILABLE, IO_ERROR ->
                VerificationStatus.UNVERIFIABLE;
            default -> VerificationStatus.INVALID;
        };
    }

    static FirstFailure failure(VerificationIssue issue) {
        return new FirstFailure(statusOf(issue.code()), issue);
    }

    static VerificationIssue issue(
            VerificationIssueCode code,
            VerificationPhase phase,
            String artifact,
            Long byteOffset,
            Long checkpointSeq,
            Long segmentSequence,
            Long recordTypeId,
            Long transactionId,
            KeyId keyId,
            String expected,
            String actual) {
        return new VerificationIssue(
                code,
                phase,
                artifact,
                byteOffset,
                segmentSequence,
                recordTypeId,
                transactionId == null ? null : transactionIdOf(transactionId),
                checkpointSeq,
                keyId,
                expected,
                actual);
    }

    static VerificationIssue issue(
            VerificationIssueCode code,
            VerificationPhase phase,
            String artifact,
            Long byteOffset,
            Long checkpointSeq,
            Long segmentSequence,
            Long recordTypeId,
            Long transactionId,
            String expected,
            String actual) {
        return issue(code, phase, artifact, byteOffset, checkpointSeq, segmentSequence, recordTypeId, transactionId,
                null, expected, actual);
    }

    static VerificationIssue mapPublication(
            PublicationException exception, VerificationPhase phase, String artifact) {
        PublicationDetail detail = exception.detail();
        VerificationIssueCode code;
        switch (exception.failure()) {
            case IO_ERROR, AMBIGUOUS_DURABLE_OUTCOME -> code = VerificationIssueCode.IO_ERROR;
            case CRC_MISMATCH -> code = VerificationIssueCode.CRC_MISMATCH;
            case DIGEST_MISMATCH -> code = VerificationIssueCode.DIGEST_MISMATCH;
            case UNSUPPORTED_VERSION -> code = VerificationIssueCode.UNSUPPORTED_FORMAT;
            case HIGH_WATER_MISMATCH -> code = VerificationIssueCode.HIGH_WATER_MISMATCH;
            case BINDING_MISMATCH -> code = VerificationIssueCode.METADATA_MISMATCH;
            case PUBLICATION_FAILED -> code = VerificationIssueCode.MISSING_ARTIFACT;
            case INVALID_FIELD -> {
                String message = String.valueOf(exception.getMessage());
                code = message.contains("requires") && message.contains("signature")
                        ? VerificationIssueCode.MISSING_SIGNATURE
                        : VerificationIssueCode.INVALID_FIELD;
            }
            default -> code = VerificationIssueCode.INVALID_FIELD;
        }
        return issue(
                code,
                phase,
                detail != null && detail.artifact() != null ? detail.artifact() : artifact,
                detail == null ? null : detail.byteOffset(),
                detail == null ? null : detail.checkpointSequence(),
                null,
                null,
                null,
                detail == null ? null : detail.expected(),
                detail == null ? null : detail.actual());
    }

    static VerificationIssue mapCrypto(
            CryptoException exception,
            VerificationPhase phase,
            String artifact,
            Long byteOffset,
            Long checkpointSeq,
            Long segmentSequence,
            Long recordTypeId,
            Long transactionId,
            KeyId keyId) {
        VerificationIssueCode code;
        switch (exception.failure()) {
            case CRYPTO_UNAVAILABLE -> code = VerificationIssueCode.CRYPTO_UNAVAILABLE;
            case UNSUPPORTED_VERSION -> code = VerificationIssueCode.UNSUPPORTED_FORMAT;
            case UNSUPPORTED_ALGORITHM -> code = VerificationIssueCode.UNSUPPORTED_ALGORITHM;
            default -> code = VerificationIssueCode.INVALID_FIELD;
        }
        return issue(
                code,
                phase,
                artifact,
                byteOffset,
                checkpointSeq,
                segmentSequence,
                recordTypeId,
                transactionId,
                keyId,
                null,
                null);
    }

    static VerificationIssue mapScanFailure(MutationLogException exception) {
        CorruptionDetail detail = exception.detail();
        VerificationIssueCode code;
        VerificationPhase phase;
        switch (exception.failure()) {
            case IO_ERROR -> {
                code = VerificationIssueCode.IO_ERROR;
                phase = VerificationPhase.SEGMENT;
            }
            case CRC_MISMATCH -> {
                code = VerificationIssueCode.CRC_MISMATCH;
                phase = VerificationPhase.RECORD;
            }
            case INVALID_FRAME -> {
                code = VerificationIssueCode.INVALID_FRAME;
                phase = detail != null && detail.recordTypeId() == null
                        ? VerificationPhase.SEGMENT
                        : VerificationPhase.RECORD;
            }
            case INVALID_PAYLOAD_VERSION -> {
                code = VerificationIssueCode.INVALID_PAYLOAD_VERSION;
                phase = VerificationPhase.RECORD;
            }
            case UNKNOWN_CORE_RECORD -> {
                code = VerificationIssueCode.UNKNOWN_CORE_RECORD;
                phase = VerificationPhase.RECORD;
            }
            case TRANSACTION_BOUNDARY_ERROR -> {
                code = VerificationIssueCode.TRANSACTION_BOUNDARY_ERROR;
                phase = VerificationPhase.RECORD;
            }
            case ORDERING_VIOLATION -> {
                code = VerificationIssueCode.INVALID_FIELD;
                phase = VerificationPhase.RECORD;
            }
            case CORRUPTION -> {
                String message = String.valueOf(exception.getMessage());
                if (message.contains("mutation digest")) {
                    code = VerificationIssueCode.DIGEST_MISMATCH;
                    phase = VerificationPhase.COMMIT;
                } else if (message.contains("mutation count") || message.contains("at least one net mutation")) {
                    code = VerificationIssueCode.COUNT_MISMATCH;
                    phase = VerificationPhase.COMMIT;
                } else if (message.contains("contiguous")) {
                    code = VerificationIssueCode.SEQUENCE_MISMATCH;
                    phase = VerificationPhase.SEGMENT;
                } else if (message.contains("header")) {
                    code = VerificationIssueCode.INVALID_FRAME;
                    phase = VerificationPhase.SEGMENT;
                } else {
                    code = VerificationIssueCode.INVALID_FIELD;
                    phase = detail != null && detail.recordTypeId() == null
                            ? VerificationPhase.SEGMENT
                            : VerificationPhase.RECORD;
                }
            }
            default -> {
                code = VerificationIssueCode.INVALID_FIELD;
                phase = VerificationPhase.RECORD;
            }
        }
        return issue(
                code,
                phase,
                detail == null ? null : detail.artifact(),
                detail == null ? null : detail.byteOffset(),
                null,
                detail == null ? null : detail.segmentSequence(),
                detail == null || detail.recordTypeId() == null ? null : detail.recordTypeId().longValue(),
                detail == null || detail.transactionId() == null ? null : detail.transactionId(),
                null,
                detail == null ? null : detail.expected(),
                detail == null ? null : detail.actual());
    }

    /** Control-flow carrier for the first verification failure. */
    static final class FirstFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private final VerificationStatus status;
        private final VerificationIssue issue;

        FirstFailure(VerificationStatus status, VerificationIssue issue) {
            super(null, null, false, false);
            this.status = status;
            this.issue = issue;
        }

        VerificationStatus status() {
            return status;
        }

        VerificationIssue issue() {
            return issue;
        }
    }
}
