package org.ozim.db.api.exception;

import java.nio.file.Path;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.index.TokenizerId;
import org.ozim.db.api.integrity.IntegrityMode;

/**
 * A deterministic failure of database configuration or builder registration.
 */
public class ConfigurationException extends OzimdbException {
    private final Context context;

    /**
     * Creates a configuration failure without structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public ConfigurationException(ErrorCode code, String operation, String message, Throwable cause) {
        this(code, operation, null, message, cause);
    }

    /**
     * Creates a configuration failure without structured context or cause.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param message the human-readable message
     */
    public ConfigurationException(ErrorCode code, String operation, String message) {
        this(code, operation, null, message, null);
    }

    /**
     * Creates a configuration failure with structured context.
     *
     * @param code the stable error code
     * @param operation the failing operation
     * @param context the structured context, or null when inapplicable
     * @param message the human-readable message
     * @param cause the original cause, or null
     */
    public ConfigurationException(
            ErrorCode code, String operation, Context context, String message, Throwable cause) {
        super(code, operation, message, cause);
        this.context = context;
    }

    /**
     * Returns the configuration context, if any.
     *
     * @return the structured context, or null
     */
    public Context context() {
        return context;
    }

    /**
     * Immutable configuration details; fields are populated only when applicable.
     *
     * @param directory the database directory, when applicable
     * @param adapterId the conflicting adapter identity, when applicable
     * @param tokenizerId the conflicting tokenizer identity, when applicable
     * @param integrityMode the integrity mode, when applicable
     */
    public record Context(
            Path directory,
            AdapterId adapterId,
            TokenizerId tokenizerId,
            IntegrityMode integrityMode) {

        /** Creates an empty context for failures without structured details. */
        public Context() {
            this(null, null, null, null);
        }

        /** Creates builder-registration context without an integrity mode. */
        public Context(Path directory, AdapterId adapterId, TokenizerId tokenizerId) {
            this(directory, adapterId, tokenizerId, null);
        }
    }
}
