package org.ozim.db.internal.engine;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.ozim.db.api.Oid;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.ResolvedHistoryTarget;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.integrity.VerificationIssue;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.schema.FieldDescriptor;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.storage.publication.Manifest;

/**
 * The canonical Export Document version 1 assembly: fixed field order,
 * catalog encoding, and the embedded Verification Report, delegating the
 * closed type and value grammars to {@link HistoricalExportValues}.
 */
final class HistoricalExportDocument {

    /** A durable value has no canonical JSON representation. */
    static final class Unrepresentable extends RuntimeException {

        private static final long serialVersionUID = 1L;

        Unrepresentable(String message) {
            super(message);
        }
    }

    private HistoricalExportDocument() {
    }

    static byte[] write(
            Path source,
            Manifest manifest,
            VerificationReport report,
            OfflineReconstruction.Result result) {
        StringBuilder out = new StringBuilder(4096);
        out.append("{\"schemaVersion\":1,\"kind\":\"OZimDB.HistoricalState\",\"source\":{");
        appendStringField(out, "databaseUuid", manifest.databaseUuid().toString());
        out.append(",\"integrityMode\":");
        appendStringOrNull(out, manifest.integrityMode().name());
        out.append("},\"target\":");
        appendTarget(out, result.target());
        out.append(",\"verification\":");
        appendVerification(out, report);
        out.append(",\"schemas\":");
        appendSchemas(out, result);
        out.append(",\"indexes\":");
        appendIndexes(out, result);
        out.append(",\"objects\":");
        appendObjects(out, result);
        out.append("}\n");
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void appendTarget(StringBuilder out, ResolvedHistoryTarget target) {
        out.append("{\"selection\":");
        HistoryTarget requested = target.requestedTarget();
        if (requested instanceof HistoryTarget.AtTransaction atTransaction) {
            out.append("{\"kind\":\"TRANSACTION\",\"transactionId\":\"")
                    .append(atTransaction.transactionId().value())
                    .append("\"}");
        } else {
            Instant instant = ((HistoryTarget.AtOrBefore) requested).instant();
            out.append("{\"kind\":\"TIMESTAMP\",\"instant\":");
            appendJsonString(out, instant.toString());
            out.append('}');
        }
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
        appendLongOrNull(out, issue.transactionId() == null ? null : issue.transactionId().value());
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

    private static void appendSchemas(StringBuilder out, OfflineReconstruction.Result result) {
        out.append("{\"descriptors\":[");
        boolean first = true;
        for (Map.Entry<org.ozim.db.api.schema.ClassId, Map<Integer, org.ozim.db.api.schema.SchemaDescriptor>> entry
                : result.descriptors().entrySet()) {
            for (org.ozim.db.api.schema.SchemaDescriptor descriptor : entry.getValue().values()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                appendDescriptor(out, descriptor);
            }
        }
        out.append("],\"bindings\":[");
        first = true;
        for (DurableCatalogBinding binding : result.catalogBindings().values()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            out.append("{\"classId\":\"").append(binding.classId().value()).append("\",\"schemaVersion\":")
                    .append(binding.targetVersion()).append(",\"javaBinaryName\":");
            appendStringOrNull(out, binding.javaBinaryName());
            out.append('}');
        }
        out.append("],\"migrationPaths\":[");
        first = true;
        for (Map.Entry<org.ozim.db.api.schema.ClassId, List<DurableMigrationPath>> entry
                : result.migrationPaths().entrySet()) {
            for (DurableMigrationPath path : entry.getValue()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                out.append("{\"classId\":\"").append(entry.getKey().value()).append("\",\"fromVersion\":")
                        .append(path.fromVersion()).append(",\"toVersion\":").append(path.toVersion())
                        .append(",\"steps\":[");
                boolean firstStep = true;
                for (DurableMigrationStep step : path.steps()) {
                    if (!firstStep) {
                        out.append(',');
                    }
                    firstStep = false;
                    out.append("{\"upcasterId\":");
                    appendJsonString(out, step.upcasterId());
                    out.append(",\"fromVersion\":").append(step.fromVersion())
                            .append(",\"toVersion\":").append(step.toVersion()).append('}');
                }
                out.append("]}");
            }
        }
        out.append("]}");
    }

    private static void appendDescriptor(
            StringBuilder out, org.ozim.db.api.schema.SchemaDescriptor descriptor) {
        out.append("{\"classId\":\"").append(descriptor.classId().value()).append("\",\"schemaVersion\":")
                .append(descriptor.schemaVersion()).append(",\"superclassClassId\":");
        appendStringOrNull(
                out, descriptor.superclassClassId() == null ? null : descriptor.superclassClassId().value() + "");
        out.append(",\"javaBinaryName\":");
        appendStringOrNull(out, descriptor.javaBinaryName());
        out.append(",\"fields\":[");
        boolean first = true;
        for (FieldDescriptor field : descriptor.fields()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            out.append("{\"fieldId\":\"").append(field.fieldId().value()).append("\",\"name\":");
            appendJsonString(out, field.name());
            out.append(",\"type\":");
            out.append(HistoricalExportValues.typeNode(field.type()));
            out.append(",\"adapterId\":");
            appendStringOrNull(out, field.adapterId() == null ? null : field.adapterId().value());
            out.append(",\"adapterVersion\":");
            if (field.adapterId() == null) {
                out.append("null");
            } else {
                out.append(field.adapterVersion());
            }
            out.append(",\"enumNames\":");
            if (field.enumNames().isEmpty()) {
                out.append("null");
            } else {
                out.append('[');
                boolean firstName = true;
                for (String name : field.enumNames()) {
                    if (!firstName) {
                        out.append(',');
                    }
                    firstName = false;
                    appendJsonString(out, name);
                }
                out.append(']');
            }
            out.append('}');
        }
        out.append("]}");
    }

    private static void appendIndexes(StringBuilder out, OfflineReconstruction.Result result) {
        out.append('[');
        boolean first = true;
        for (IndexDescriptor index : result.indexes().values()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            out.append("{\"indexId\":\"").append(index.indexId().value()).append("\",\"classId\":\"")
                    .append(index.classId().value()).append("\",\"kind\":");
            appendJsonString(out, index.kind().name());
            out.append(",\"fieldIds\":[");
            boolean firstField = true;
            for (org.ozim.db.api.schema.FieldId fieldId : index.fieldIds()) {
                if (!firstField) {
                    out.append(',');
                }
                firstField = false;
                out.append('"').append(fieldId.value()).append('"');
            }
            out.append("],\"unique\":false,\"tokenizerId\":");
            appendStringOrNull(out, index.tokenizerId() == null ? null : index.tokenizerId().value());
            out.append('}');
        }
        out.append(']');
    }

    private static void appendObjects(StringBuilder out, OfflineReconstruction.Result result) {
        out.append('[');
        boolean first = true;
        for (Map.Entry<Oid, IRObject> entry : result.objects().entrySet()) {
            if (!first) {
                out.append(',');
            }
            first = false;
            IRObject object = entry.getValue();
            out.append("{\"oid\":\"").append(entry.getKey().value()).append("\",\"classId\":\"")
                    .append(object.classId().value()).append("\",\"schemaVersion\":")
                    .append(object.schemaVersion()).append(",\"fields\":[");
            List<Map.Entry<org.ozim.db.api.schema.FieldId, IRValue>> fields =
                    new ArrayList<>(object.fields().entrySet());
            fields.sort(Map.Entry.comparingByKey());
            boolean firstField = true;
            for (Map.Entry<org.ozim.db.api.schema.FieldId, IRValue> field : fields) {
                if (!firstField) {
                    out.append(',');
                }
                firstField = false;
                out.append("{\"fieldId\":\"").append(field.getKey().value()).append("\",\"value\":");
                out.append(HistoricalExportValues.valueNode(field.getValue()));
                out.append('}');
            }
            out.append("]}");
        }
        out.append(']');
    }

    static void appendStringField(StringBuilder out, String name, String value) {
        out.append('"').append(name).append("\":");
        appendJsonString(out, value);
    }

    static void appendStringOrNull(StringBuilder out, String value) {
        if (value == null) {
            out.append("null");
        } else {
            appendJsonString(out, value);
        }
    }

    static void appendLongOrNull(StringBuilder out, Long value) {
        if (value == null) {
            out.append("null");
        } else {
            out.append(value.longValue());
        }
    }

    static void appendJsonString(StringBuilder out, String value) {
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
                    } else if (Character.isHighSurrogate(character)) {
                        if (index + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(index + 1))) {
                            throw new HistoricalExportDocument.Unrepresentable("unpaired surrogate in a string value");
                        }
                        out.append(character);
                    } else if (Character.isLowSurrogate(character)) {
                        throw new HistoricalExportDocument.Unrepresentable("unpaired surrogate in a string value");
                    } else {
                        out.append(character);
                    }
                }
            }
        }
        out.append('"');
    }

    static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }
}
