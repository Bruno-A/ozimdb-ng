package org.ozim.db.api.exception;

import java.nio.file.Path;
import java.util.List;
import org.ozim.db.api.Oid;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.ResolvedHistoryTarget;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.SchemaType;
import org.ozim.db.api.schema.UpcasterId;

/** Unchecked operational failure of an offline history operation. */
public class OfflineHistoryException extends RuntimeException {
    private final OfflineErrorCode code;
    private final String operation;
    private final Context context;

    public OfflineHistoryException(
            OfflineErrorCode code,
            String operation,
            Context context,
            String message,
            Throwable cause) {
        super(message, cause);
        if (code == null || operation == null || operation.isBlank()) {
            throw new IllegalArgumentException("Offline error code and operation are required");
        }
        this.code = code;
        this.operation = operation;
        this.context = context;
    }

    public OfflineErrorCode code() {
        return code;
    }

    public String operation() {
        return operation;
    }

    public Context context() {
        return context;
    }

    /**
     * Immutable offline history diagnostics; fields are populated when applicable
     * and are otherwise null.
     *
     * @param source the source database path
     * @param requestedTarget the requested historical target
     * @param resolvedTarget the resolved historical target
     * @param output the export output path
     * @param destination the restore destination path
     * @param verificationReport the verification report
     * @param oid the affected object identity
     * @param classId the affected durable class identity
     * @param fieldId the affected durable field identity
     * @param expectedSchemaType the expected schema type
     * @param actualSchemaType the actual schema type
     * @param referenceTargetClassId the reference target class identity
     * @param bindingJavaBinaryName the Java binary name used by a binding
     * @param cyclePath the directed OID cycle
     * @param sourceSchemaVersion the source schema version
     * @param targetSchemaVersion the target schema version
     * @param upcasterId the Upcaster identity
     */
    public record Context(
            Path source,
            HistoryTarget requestedTarget,
            ResolvedHistoryTarget resolvedTarget,
            Path output,
            Path destination,
            VerificationReport verificationReport,
            Oid oid,
            ClassId classId,
            FieldId fieldId,
            SchemaType expectedSchemaType,
            SchemaType actualSchemaType,
            ClassId referenceTargetClassId,
            String bindingJavaBinaryName,
            List<Oid> cyclePath,
            Integer sourceSchemaVersion,
            Integer targetSchemaVersion,
            UpcasterId upcasterId) {

        /** Creates an empty context for offline failures without structured details. */
        public Context() {
            this(null, null, null, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null);
        }

        /** Defensively copies the cycle path while retaining nullable semantics. */
        public Context {
            if (cyclePath != null) {
                cyclePath = List.copyOf(cyclePath);
            }
        }
    }
}
