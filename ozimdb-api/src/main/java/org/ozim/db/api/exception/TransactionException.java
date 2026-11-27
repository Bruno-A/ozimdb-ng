package org.ozim.db.api.exception;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.schema.ClassId;

/**
 * A deterministic transaction failure that permits repair before retry.
 */
public class TransactionException extends OzimdbException {
    private final Context context;

    /**
     * Creates a transaction failure without structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public TransactionException(ErrorCode code, String operation, String message, Throwable cause) {
        this(code, operation, null, message, cause);
    }

    /**
     * Creates a transaction failure without structured context or cause.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     */
    public TransactionException(ErrorCode code, String operation, String message) {
        this(code, operation, null, message, null);
    }

    /**
     * Creates a transaction failure with structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param context the structured context, or null when inapplicable
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public TransactionException(
            ErrorCode code, String operation, Context context, String message, Throwable cause) {
        super(code, operation, message, cause);
        this.context = context;
    }

    /**
     * Returns the transaction context, if any.
     *
     * @return the structured context, or null
     */
    public Context context() {
        return context;
    }

    /**
     * Immutable transaction identity, state, and repair details.
     *
     * @param directory the database directory, when applicable
     * @param databaseUuid the durable database identity, when applicable
     * @param sessionId the runtime session identity, when applicable
     * @param transactionId the transaction identity, when applicable
     * @param databaseState the observed database state, when applicable
     * @param sessionState the observed session state, when applicable
     * @param transactionState the observed transaction state, when applicable
     * @param oid the affected object identity, when applicable
     * @param expectedClassId the expected class identity, when applicable
     * @param actualClassId the actual class identity, when applicable
     * @param referencePath the reference path involved in a failure, when applicable
     */
    public record Context(
            Path directory,
            UUID databaseUuid,
            UUID sessionId,
            TransactionId transactionId,
            String databaseState,
            String sessionState,
            String transactionState,
            Oid oid,
            ClassId expectedClassId,
            ClassId actualClassId,
            List<Oid> referencePath) {

        /** Creates an empty context for failures without structured details. */
        public Context() {
            this(null, null, null, null, null, null, null, null, null, null, null);
        }

        /** Creates transaction-only lifecycle context. */
        public Context(TransactionId transactionId, String transactionState) {
            this(null, null, null, transactionId, null, null, transactionState,
                    null, null, null, null);
        }

        /** Defensively copies the reference path while retaining nullable semantics. */
        public Context {
            if (referencePath != null) {
                referencePath = List.copyOf(referencePath);
            }
        }
    }
}
