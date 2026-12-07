package org.ozim.db.internal.engine;

import java.nio.file.Path;
import java.util.UUID;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.IntegrityException;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.internal.storage.publication.PublicationException;

/**
 * The engine's translation from internal failures to the public taxonomy.
 *
 * <p>The category of every code is recorded in the Foundation signature
 * addendum; this class is the single place that mapping is applied.</p>
 */
final class EngineFailures {

    private static final String OPEN = "open";
    private static final String CLOSE = "close";

    private EngineFailures() {
    }

    static ConfigurationException invalidDirectory(Path directory, String message) {
        return new ConfigurationException(
                ErrorCode.INVALID_DATABASE_DIRECTORY,
                OPEN,
                new ConfigurationException.Context(directory, null, null, null),
                message,
                null);
    }

    static ConfigurationException creationIncomplete(Path directory, String message, Throwable cause) {
        return new ConfigurationException(
                ErrorCode.CREATION_INCOMPLETE,
                OPEN,
                new ConfigurationException.Context(directory, null, null, null),
                message,
                cause);
    }

    static ConfigurationException integrityMismatch(
            Path directory, IntegrityMode configured, IntegrityMode existing) {
        return new ConfigurationException(
                ErrorCode.INVALID_INTEGRITY_CONFIGURATION,
                OPEN,
                new ConfigurationException.Context(directory, null, null, configured),
                "The database directory is " + existing + " but the configuration requests " + configured,
                null);
    }

    static LifecycleException databaseBusy(Path directory, String message, Throwable cause) {
        return new LifecycleException(
                ErrorCode.DATABASE_BUSY,
                OPEN,
                new LifecycleException.Context(directory, null, null, null, "OPENING", null, null),
                message,
                cause);
    }

    static LifecycleException closeFailed(
            Path directory, UUID databaseUuid, String message, String observations, Throwable cause) {
        return new LifecycleException(
                ErrorCode.CLOSE_FAILED,
                CLOSE,
                new LifecycleException.Context(directory, databaseUuid, null, null, "CLOSING", null, null),
                message + " (observed " + observations + ")",
                cause);
    }

    static LifecycleException databaseClosed(Path directory, UUID databaseUuid, String state) {
        return new LifecycleException(
                ErrorCode.DATABASE_CLOSED,
                OPEN,
                new LifecycleException.Context(directory, databaseUuid, null, null, state, null, null),
                "The database handle is " + state + " and accepts no further work",
                null);
    }

    static DurabilityException ioError(
            DurabilityProfile profile, Path path, String message, Throwable cause) {
        return durability(ErrorCode.IO_ERROR, profile, path, null, null, null, message, cause);
    }

    static DurabilityException corruption(
            DurabilityProfile profile, Path path, Long byteOffset, String expected, String actual, String message, Throwable cause) {
        return durability(
                ErrorCode.CORRUPTION_DETECTED, profile, path, byteOffset, expected, actual, message, cause);
    }

    static DurabilityException publicationFailed(
            DurabilityProfile profile, Path path, String message, Throwable cause) {
        return durability(ErrorCode.PUBLICATION_FAILED, profile, path, null, null, null, message, cause);
    }

    static DurabilityException ambiguous(
            DurabilityProfile profile, Path path, String message, Throwable cause) {
        return durability(ErrorCode.UNKNOWN_PUBLICATION_OUTCOME, profile, path, null, null, null, message, cause);
    }

    static DurabilityException durabilityUnsupported(
            DurabilityProfile profile, Path path, String message, Throwable cause) {
        return durability(ErrorCode.DURABILITY_UNSUPPORTED, profile, path, null, null, null, message, cause);
    }

    static IntegrityException cryptoUnavailable(String artifact, String message, Throwable cause) {
        return new IntegrityException(
                ErrorCode.CRYPTO_UNAVAILABLE, OPEN, new IntegrityException.Context(null, artifact), message, cause);
    }

    static IntegrityException keyConfiguration(KeyId keyId, String artifact, String message) {
        return new IntegrityException(
                ErrorCode.KEY_CONFIGURATION_INVALID,
                OPEN,
                new IntegrityException.Context(keyId, artifact),
                message,
                null);
    }

    static IntegrityException signingFailed(KeyId keyId, String artifact, String message, Throwable cause) {
        return new IntegrityException(
                ErrorCode.SIGNING_FAILED, OPEN, new IntegrityException.Context(keyId, artifact), message, cause);
    }

    static IntegrityException verificationFailed(KeyId keyId, String artifact, String message) {
        return new IntegrityException(
                ErrorCode.VERIFICATION_FAILED,
                OPEN,
                new IntegrityException.Context(keyId, artifact),
                message,
                null);
    }

    static DurabilityException map(
            PublicationException failure, DurabilityProfile profile, Path path, String message) {
        return switch (failure.failure()) {
            case IO_ERROR -> ioError(profile, path, message, failure);
            case AMBIGUOUS_DURABLE_OUTCOME -> ambiguous(profile, path, message, failure);
            case PUBLICATION_FAILED -> publicationFailed(profile, path, message, failure);
            default -> corruption(
                    profile,
                    path,
                    failure.detail() == null ? null : failure.detail().byteOffset(),
                    failure.detail() == null ? null : failure.detail().expected(),
                    failure.detail() == null ? null : failure.detail().actual(),
                    message,
                    failure);
        };
    }

    private static DurabilityException durability(
            ErrorCode code,
            DurabilityProfile profile,
            Path path,
            Long byteOffset,
            String expected,
            String actual,
            String message,
            Throwable cause) {
        return new DurabilityException(
                code,
                OPEN,
                new DurabilityException.Context(profile, path, System.getProperty("os.name"), null, byteOffset, expected, actual),
                message,
                cause);
    }
}
