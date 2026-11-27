package org.ozim.db.api.exception;

import org.ozim.db.api.Oid;

/**
 * A failure to resolve a managed object for a requested Java type.
 */
public class EntityNotFoundException extends OzimdbException {
    private final Context context;

    /**
     * Creates an entity lookup failure without structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public EntityNotFoundException(ErrorCode code, String operation, String message, Throwable cause) {
        this(code, operation, null, message, cause);
    }

    /**
     * Creates an entity lookup failure without structured context or cause.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     */
    public EntityNotFoundException(ErrorCode code, String operation, String message) {
        this(code, operation, null, message, null);
    }

    /**
     * Creates an entity lookup failure with structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param context the structured context, or null when inapplicable
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public EntityNotFoundException(
            ErrorCode code, String operation, Context context, String message, Throwable cause) {
        super(code, operation, message, cause);
        this.context = context;
    }

    /**
     * Returns the entity lookup context, if any.
     *
     * @return the structured context, or null
     */
    public Context context() {
        return context;
    }

    /**
     * Immutable lookup details.
     *
     * @param oid the requested managed object identity
     * @param requestedType the requested Java type
     */
    public record Context(Oid oid, Class<?> requestedType) {
        /** Creates an empty context for failures without lookup details. */
        public Context() {
            this(null, null);
        }
    }
}
