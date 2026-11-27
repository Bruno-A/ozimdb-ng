package org.ozim.db.api.exception;

import java.nio.file.Path;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.config.DurabilityUnsupportedReason;

/**
 * A durable publication, I/O, or platform-durability failure.
 */
public class DurabilityException extends OzimdbException {
    private final Context context;

    /**
     * Creates a durability failure without structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public DurabilityException(ErrorCode code, String operation, String message, Throwable cause) {
        this(code, operation, null, message, cause);
    }

    /**
     * Creates a durability failure without structured context or cause.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     */
    public DurabilityException(ErrorCode code, String operation, String message) {
        this(code, operation, null, message, null);
    }

    /**
     * Creates a durability failure with structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param context the structured context, or null when inapplicable
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public DurabilityException(
            ErrorCode code, String operation, Context context, String message, Throwable cause) {
        super(code, operation, message, cause);
        this.context = context;
    }

    /**
     * Returns the durability context, if any.
     *
     * @return the structured context, or null
     */
    public Context context() {
        return context;
    }

    /**
     * Immutable durable-publication diagnostics.
     *
     * @param durabilityProfile the active durability profile, when applicable
     * @param path the affected path, when applicable
     * @param osName the operating-system name, when applicable
     * @param unsupportedReason the platform unsupported reason, when applicable
     * @param byteOffset the affected byte offset, when applicable
     * @param expected the expected durable value, when applicable
     * @param actual the observed durable value, when applicable
     */
    public record Context(
            DurabilityProfile durabilityProfile,
            Path path,
            String osName,
            DurabilityUnsupportedReason unsupportedReason,
            Long byteOffset,
            String expected,
            String actual) {

        /** Creates an empty context for failures without structured details. */
        public Context() {
            this(null, null, null, null, null, null, null);
        }

        /** Creates platform-support context. */
        public Context(
                DurabilityProfile durabilityProfile,
                Path path,
                String osName,
                DurabilityUnsupportedReason unsupportedReason) {
            this(durabilityProfile, path, osName, unsupportedReason, null, null, null);
        }
    }
}
