package org.ozim.db.api.exception;

import org.ozim.db.api.integrity.KeyId;

/**
 * A cryptographic configuration, signing, or verification failure.
 */
public class IntegrityException extends OzimdbException {
    private final Context context;

    /**
     * Creates an integrity failure without structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public IntegrityException(ErrorCode code, String operation, String message, Throwable cause) {
        this(code, operation, null, message, cause);
    }

    /**
     * Creates an integrity failure without structured context or cause.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     */
    public IntegrityException(ErrorCode code, String operation, String message) {
        this(code, operation, null, message, null);
    }

    /**
     * Creates an integrity failure with structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param context the structured context, or null when inapplicable
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public IntegrityException(
            ErrorCode code, String operation, Context context, String message, Throwable cause) {
        super(code, operation, message, cause);
        this.context = context;
    }

    /**
     * Returns the integrity context, if any.
     *
     * @return the structured context, or null
     */
    public Context context() {
        return context;
    }

    /**
     * Immutable integrity diagnostics.
     *
     * @param keyId the key identity, when applicable
     * @param artifact the affected artifact, when applicable
     */
    public record Context(KeyId keyId, String artifact) {
        /** Creates an empty context for failures without structured details. */
        public Context() {
            this(null, null);
        }
    }
}
