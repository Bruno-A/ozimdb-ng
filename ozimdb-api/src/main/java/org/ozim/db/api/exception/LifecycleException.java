package org.ozim.db.api.exception;

import java.nio.file.Path;
import java.util.UUID;
import org.ozim.db.api.TransactionId;

/**
 * A database or session lifecycle failure.
 */
public class LifecycleException extends OzimdbException {
    private final Context context;

    /**
     * Creates a lifecycle failure without structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public LifecycleException(ErrorCode code, String operation, String message, Throwable cause) {
        this(code, operation, null, message, cause);
    }

    /**
     * Creates a lifecycle failure without structured context or cause.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     */
    public LifecycleException(ErrorCode code, String operation, String message) {
        this(code, operation, null, message, null);
    }

    /**
     * Creates a lifecycle failure with structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param context the structured context, or null when inapplicable
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public LifecycleException(
            ErrorCode code, String operation, Context context, String message, Throwable cause) {
        super(code, operation, message, cause);
        this.context = context;
    }

    /**
     * Returns the lifecycle context, if any.
     *
     * @return the structured context, or null
     */
    public Context context() {
        return context;
    }

    /**
     * Immutable database and session lifecycle details.
     *
     * @param directory the database directory, when applicable
     * @param databaseUuid the durable database identity, when applicable
     * @param sessionId the runtime session identity, when applicable
     * @param transactionId the transaction identity, when applicable
     * @param databaseState the observed database state, when applicable
     * @param sessionState the observed session state, when applicable
     * @param transactionState the observed transaction state, when applicable
     */
    public record Context(
            Path directory,
            UUID databaseUuid,
            UUID sessionId,
            TransactionId transactionId,
            String databaseState,
            String sessionState,
            String transactionState) {

        /** Creates an empty context for failures without structured details. */
        public Context() {
            this(null, null, null, null, null, null, null);
        }

        /** Creates transaction-only lifecycle context. */
        public Context(TransactionId transactionId, String transactionState) {
            this(null, null, null, transactionId, null, null, transactionState);
        }
    }
}
