package org.ozim.db.cli;

import java.util.HexFormat;
import java.util.Locale;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.ResolvedHistoryTarget;
import org.ozim.db.api.history.RestoreResult;
import org.ozim.db.api.integrity.VerificationIssue;
import org.ozim.db.api.integrity.VerificationReport;

/**
 * Deterministic JSON rendering of the CLI reports (ticket 26).
 *
 * <p>The Verification Report rendering is byte-identical to the report object
 * embedded in an Export Document, so {@code verify} stdout and the embedded
 * report of an {@code export} of the same source agree exactly. The Restore
 * Result rendering reuses the export target shape for both the requested
 * selection and the resolved target. Field order is fixed by the contract;
 * there are no timestamps, durations, or free-form messages.</p>
 */
final class Reports {

    private Reports() {
    }

    static String verification(VerificationReport report) {
        StringBuilder out = new StringBuilder(512);
        appendVerification(out, report);
        return out.toString();
    }

    static String restore(RestoreResult result) {
        StringBuilder out = new StringBuilder(1024);
        out.append("{\"schemaVersion\":1,\"kind\":\"OZimDB.RestoreResult\",");
        out.append("\"sourceDatabaseUuid\":");
        appendStringOrNull(out, result.sourceDatabaseUuid().toString());
        out.append(",\"requestedTarget\":");
        appendSelection(out, result.requestedTarget());
        out.append(",\"resolvedTarget\":");
        appendTarget(out, result.resolvedTarget());
        out.append(",\"sourceIntegrityMode\":");
        appendStringOrNull(out, result.sourceIntegrityMode().name());
        out.append(",\"targetIntegrityMode\":");
        appendStringOrNull(out, result.targetIntegrityMode().name());
        out.append(",\"destination\":");
        appendStringOrNull(out, result.destination().toString());
        out.append(",\"counts\":{\"schemas\":").append(result.counts().schemas());
        out.append(",\"indexes\":").append(result.counts().indexes());
        out.append(",\"objects\":").append(result.counts().objects()).append('}');
        out.append(",\"oidHighWater\":\"").append(result.oidHighWater().value()).append('"');
        out.append(",\"verification\":");
        appendVerification(out, result.verificationReport());
        out.append('}');
        return out.toString();
    }

    private static void appendSelection(StringBuilder out, HistoryTarget requested) {
        if (requested instanceof HistoryTarget.AtTransaction atTransaction) {
            out.append("{\"kind\":\"TRANSACTION\",\"transactionId\":\"")
                    .append(atTransaction.transactionId().value())
                    .append("\"}");
        } else {
            out.append("{\"kind\":\"TIMESTAMP\",\"instant\":");
            appendStringOrNull(out, ((HistoryTarget.AtOrBefore) requested).instant().toString());
            out.append('}');
        }
    }

    private static void appendTarget(StringBuilder out, ResolvedHistoryTarget target) {
        out.append("{\"selection\":");
        appendSelection(out, target.requestedTarget());
        out.append(",\"resolvedTransactionId\":\"").append(target.resolvedTransactionId().value()).append('"');
        out.append(",\"commitTimestamp\":");
        appendStringOrNull(out, target.commitTimestamp() == null ? null : target.commitTimestamp().toString());
        out.append(",\"mutationCount\":");
        appendLongOrNull(out, target.mutationCount());
        out.append(",\"mutationDigest\":");
        appendStringOrNull(out, target.mutationDigest() == null ? null : hex(target.mutationDigest()));
        out.append(",\"chainHead\":");
        appendStringOrNull(out, target.chainHead() == null ? null : hex(target.chainHead()));
        out.append(",\"signingKeyId\":");
        appendStringOrNull(out, target.signingKeyId() == null ? null : target.signingKeyId().value());
        out.append(",\"oidHighWater\":\"").append(target.oidHighWater().value()).append("\"}");
    }

    private static void appendVerification(StringBuilder out, VerificationReport report) {
        out.append("{\"schemaVersion\":").append(report.schemaVersion());
        out.append(",\"status\":");
        appendStringOrNull(out, report.status().name());
        out.append(",\"authenticity\":");
        appendStringOrNull(out, report.authenticity().name());
        out.append(",\"integrityMode\":");
        appendStringOrNull(out, report.integrityMode() == null ? null : report.integrityMode().name());
        out.append(",\"databaseUuid\":");
        appendStringOrNull(out, report.databaseUuid() == null ? null : report.databaseUuid().toString());
        out.append(",\"checkpointSequence\":");
        appendLongOrNull(out, report.checkpointSequence());
        out.append(",\"verifiedThroughTransactionId\":");
        appendLongOrNull(
                out,
                report.verifiedThroughTransactionId() == null
                        ? null
                        : report.verifiedThroughTransactionId().value());
        out.append(",\"chainHead\":");
        appendStringOrNull(out, report.chainHead() == null ? null : hex(report.chainHead()));
        out.append(",\"counts\":{\"transactions\":").append(report.counts().transactions());
        out.append(",\"mutationRecords\":").append(report.counts().mutationRecords());
        out.append(",\"segments\":").append(report.counts().segments());
        out.append(",\"checkpoints\":").append(report.counts().checkpoints()).append('}');
        out.append(",\"warnings\":[");
        boolean first = true;
        for (VerificationIssue warning : report.warnings()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            appendIssue(out, warning);
        }
        out.append("],\"ignoredUnpublishedCheckpoints\":[");
        first = true;
        for (String artifact : report.ignoredUnpublishedCheckpoints()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            appendJsonString(out, artifact);
        }
        out.append("],\"firstFailure\":");
        if (report.firstFailure().isEmpty()) {
            out.append("null");
        } else {
            appendIssue(out, report.firstFailure().orElseThrow());
        }
        out.append('}');
    }

    private static void appendIssue(StringBuilder out, VerificationIssue issue) {
        out.append("{\"code\":");
        appendStringOrNull(out, issue.code().name());
        out.append(",\"phase\":");
        appendStringOrNull(out, issue.phase().name());
        out.append(",\"artifact\":");
        appendStringOrNull(out, issue.artifact());
        out.append(",\"byteOffset\":");
        appendLongOrNull(out, issue.byteOffset());
        out.append(",\"segmentSequence\":");
        appendLongOrNull(out, issue.segmentSequence());
        out.append(",\"recordTypeId\":");
        appendLongOrNull(out, issue.recordTypeId());
        out.append(",\"transactionId\":");
        appendLongOrNull(
                out, issue.transactionId() == null ? null : issue.transactionId().value());
        out.append(",\"checkpointSequence\":");
        appendLongOrNull(out, issue.checkpointSequence());
        out.append(",\"keyId\":");
        appendStringOrNull(out, issue.keyId() == null ? null : issue.keyId().value());
        out.append(",\"expected\":");
        appendStringOrNull(out, issue.expected());
        out.append(",\"actual\":");
        appendStringOrNull(out, issue.actual());
        out.append('}');
    }

    private static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }

    private static void appendLongOrNull(StringBuilder out, Long value) {
        if (value == null) {
            out.append("null");
        } else {
            out.append(value.longValue());
        }
    }

    private static void appendStringOrNull(StringBuilder out, String value) {
        if (value == null) {
            out.append("null");
        } else {
            appendJsonString(out, value);
        }
    }

    private static void appendJsonString(StringBuilder out, String value) {
        out.append('"');
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (character < 0x20) {
                        out.append(String.format(Locale.ROOT, "\\u%04x", (int) character));
                    } else {
                        out.append(character);
                    }
                }
            }
        }
        out.append('"');
    }
}
