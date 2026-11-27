package org.ozim.db.api.exception;

import java.util.List;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.index.IndexKind;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.schema.FieldId;

/**
 * A deterministic query construction, binding, or index failure.
 */
public class QueryException extends OzimdbException {
    private final Context context;

    /**
     * Creates a query failure without structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public QueryException(ErrorCode code, String operation, String message, Throwable cause) {
        this(code, operation, null, message, cause);
    }

    /**
     * Creates a query failure without structured context or cause.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     */
    public QueryException(ErrorCode code, String operation, String message) {
        this(code, operation, null, message, null);
    }

    /**
     * Creates a query failure with structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param context the structured context, or null when inapplicable
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public QueryException(
            ErrorCode code, String operation, Context context, String message, Throwable cause) {
        super(code, operation, message, cause);
        this.context = context;
    }

    /**
     * Returns the query context, if any.
     *
     * @return the structured context, or null
     */
    public Context context() {
        return context;
    }

    /**
     * Immutable query, accessor, snapshot, and index diagnostics.
     *
     * @param requestedType the requested query type, when applicable
     * @param fieldName the field name, when applicable
     * @param fieldId the durable field identity, when applicable
     * @param callsiteModule the accessor callsite module, when applicable
     * @param callsitePackage the accessor callsite package, when applicable
     * @param qualifiedOpenTarget the required qualified-open target, when applicable
     * @param accessorImplementationClass the generated accessor implementation class
     * @param accessorMethod the accessor implementation method
     * @param accessorSignature the accessor implementation signature
     * @param accessorInvocationKind the accessor invocation kind
     * @param instantiatedType the accessor's instantiated type
     * @param captureCount the accessor capture count
     * @param ownerClass the exact accessor owner class
     * @param ownerModule the exact accessor owner module
     * @param ownerClassLoader the exact accessor owner class loader
     * @param indexId the index identity, when applicable
     * @param indexKind the index kind, when applicable
     * @param fieldIds the ordered index fields, when applicable
     * @param tokenizerId the full-text tokenizer identity, when applicable
     * @param schemaVersion the captured schema version, when applicable
     * @param snapshotTransactionId the captured snapshot transaction
     * @param rebuildDropReason the index rebuild or drop reason, when applicable
     */
    public record Context(
            Class<?> requestedType,
            String fieldName,
            FieldId fieldId,
            Module callsiteModule,
            String callsitePackage,
            String qualifiedOpenTarget,
            Class<?> accessorImplementationClass,
            String accessorMethod,
            String accessorSignature,
            String accessorInvocationKind,
            Class<?> instantiatedType,
            Integer captureCount,
            Class<?> ownerClass,
            Module ownerModule,
            ClassLoader ownerClassLoader,
            IndexId indexId,
            IndexKind indexKind,
            List<FieldId> fieldIds,
            TokenizerId tokenizerId,
            Integer schemaVersion,
            TransactionId snapshotTransactionId,
            String rebuildDropReason) {

        /** Creates an empty context for failures without structured details. */
        public Context() {
            this(null, null, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null);
        }

        /** Creates type-and-field query context. */
        public Context(Class<?> requestedType, FieldId fieldId) {
            this(requestedType, null, fieldId, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null);
        }

        /** Defensively copies the ordered fields while retaining nullable semantics. */
        public Context {
            if (fieldIds != null) {
                fieldIds = List.copyOf(fieldIds);
            }
        }
    }
}
