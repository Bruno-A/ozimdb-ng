package org.ozim.db.internal.engine;

import java.nio.file.Path;
import java.util.UUID;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.EntityNotFoundException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.IntegrityException;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.exception.TransactionException;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;
import org.ozim.db.internal.storage.log.MutationLogException;
import org.ozim.db.internal.storage.log.MutationLogFailure;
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
                "The database handle is " + state + " and accepts no further work; "
                        + "close it and reopen the directory to reconcile the durable state",
                null);
    }

    /**
     * Re-reports the definitive failure that failed a database handle.
     *
     * <p>A failed handle is not closed, so it never reports
     * {@link ErrorCode#DATABASE_CLOSED}; the caller sees the same definitive
     * code it saw for the original failure, with the handle state attached.</p>
     *
     * @param directory the database directory
     * @param databaseUuid the database identity
     * @param cause the definitive failure that failed the handle
     * @return the re-reported failure
     */
    static RuntimeException failed(Path directory, UUID databaseUuid, RuntimeException cause) {
        String action = " The database handle failed and accepts no further work; "
                + "close it and reopen the directory to reconcile the durable state";
        if (cause instanceof TransactionException transaction) {
            TransactionException.Context context = transaction.context();
            return new TransactionException(
                    transaction.code(),
                    transaction.operation(),
                    new TransactionException.Context(
                            directory,
                            databaseUuid,
                            null,
                            context == null ? null : context.transactionId(),
                            "FAILED",
                            null,
                            "FAILED",
                            null,
                            null,
                            null,
                            null),
                    transaction.getMessage() + action,
                    cause);
        }
        if (cause instanceof DurabilityException durability) {
            DurabilityException.Context context = durability.context();
            return new DurabilityException(
                    durability.code(),
                    durability.operation(),
                    new DurabilityException.Context(
                            context == null ? null : context.durabilityProfile(),
                            directory,
                            context == null ? null : context.osName(),
                            context == null ? null : context.unsupportedReason(),
                            context == null ? null : context.byteOffset(),
                            context == null ? null : context.expected(),
                            context == null ? null : context.actual()),
                    durability.getMessage() + action,
                    cause);
        }
        return cause;
    }

    static LifecycleException activeTransactions(Path directory, UUID databaseUuid, int count, String state) {
        return new LifecycleException(
                ErrorCode.ACTIVE_TRANSACTIONS,
                CLOSE,
                new LifecycleException.Context(directory, databaseUuid, null, null, state, null, null),
                "The database still has " + count + " active transaction(s); close them before closing the database",
                null);
    }

    static LifecycleException sessionClosed(Path directory, UUID databaseUuid) {
        return new LifecycleException(
                ErrorCode.SESSION_CLOSED,
                OPEN,
                new LifecycleException.Context(directory, databaseUuid, null, null, "OPEN", "CLOSED", null),
                "The session is closed and starts no further transaction",
                null);
    }

    static LifecycleException sessionActiveTransactions(Path directory, UUID databaseUuid, int count) {
        return new LifecycleException(
                ErrorCode.ACTIVE_TRANSACTIONS,
                CLOSE,
                new LifecycleException.Context(directory, databaseUuid, null, null, "OPEN", "OPEN", null),
                "The session still has " + count + " active transaction(s); close them before closing the session",
                null);
    }

    static LifecycleException transactionClosed(
            Path directory, UUID databaseUuid, TransactionId transactionId, String state) {
        return new LifecycleException(
                ErrorCode.TRANSACTION_CLOSED,
                "transaction",
                new LifecycleException.Context(directory, databaseUuid, null, transactionId, "OPEN", null, state),
                "The transaction is already " + state + " and accepts no further work",
                null);
    }

    static LifecycleException writerTimeout(
            Path directory, UUID databaseUuid, java.time.Duration timeout) {
        return new LifecycleException(
                ErrorCode.WRITER_TIMEOUT,
                "write",
                new LifecycleException.Context(directory, databaseUuid, null, null, "OPEN", null, null),
                "No serialized writer slot became available within " + timeout,
                null);
    }

    static LifecycleException threadConfinementViolation(
            Path directory,
            UUID databaseUuid,
            String databaseState,
            TransactionId transactionId,
            String scope,
            String operation,
            String ownerThread,
            String currentThread) {
        return new LifecycleException(
                ErrorCode.THREAD_CONFINEMENT_VIOLATION,
                operation,
                new LifecycleException.Context(
                        directory, databaseUuid, null, transactionId, databaseState, null, null),
                "The " + scope + " is thread-confined to " + ownerThread
                        + "; call " + operation + " from that thread instead of " + currentThread,
                null);
    }

    static EntityNotFoundException entityNotFound(String operation, Oid oid, Class<?> requestedType) {
        return new EntityNotFoundException(
                ErrorCode.ENTITY_NOT_FOUND,
                operation,
                new EntityNotFoundException.Context(oid, requestedType),
                "No managed object is visible under OID " + oid,
                null);
    }

    static EntityNotFoundException entityTypeMismatch(String operation, Oid oid, Class<?> requestedType) {
        return new EntityNotFoundException(
                ErrorCode.TYPE_MISMATCH,
                operation,
                new EntityNotFoundException.Context(oid, requestedType),
                "The object " + oid + " does not identify the requested type " + requestedType.getTypeName(),
                null);
    }

    static TransactionException operationTypeMismatch(
            Path directory,
            UUID databaseUuid,
            TransactionId transactionId,
            Oid oid,
            ClassId expected,
            ClassId actual) {
        return new TransactionException(
                ErrorCode.TYPE_MISMATCH,
                "update",
                new TransactionException.Context(
                        directory, databaseUuid, null, transactionId, null, null, "ACTIVE", oid,
                        expected, actual, null),
                "The replacement identifies Class ID " + actual
                        + " but the object is Class ID " + expected
                        + "; update preserves the existing root OID and Class ID",
                null);
    }

    static TransactionException ambiguousAttachment(
            String operation,
            Path directory,
            UUID databaseUuid,
            TransactionId transactionId,
            Oid oid,
            String detail) {
        return new TransactionException(
                ErrorCode.AMBIGUOUS_ATTACHMENT,
                operation,
                new TransactionException.Context(
                        directory, databaseUuid, null, transactionId, null, null, "ACTIVE", oid, null, null, null),
                "The object is already attached under OID " + oid + "; " + detail,
                null);
    }

    static TransactionException referentialIntegrity(
            Path directory, UUID databaseUuid, TransactionId transactionId, Oid source, Oid target) {
        return new TransactionException(
                ErrorCode.REFERENTIAL_INTEGRITY_VIOLATION,
                "commit",
                new TransactionException.Context(
                        directory, databaseUuid, null, transactionId, null, null, "ACTIVE", target,
                        null, null, java.util.List.of(source, target)),
                "Deleting OID " + target + " would leave OID " + source
                        + " referencing it in the final overlay; remove every live reference "
                        + "or delete the referencing object in the same transaction, then retry commit",
                null);
    }

    static TransactionException transactionPoisoned(
            Path directory, UUID databaseUuid, TransactionId transactionId, String state, Throwable cause) {
        return new TransactionException(
                ErrorCode.TRANSACTION_POISONED,
                "transaction",
                new TransactionException.Context(
                        directory, databaseUuid, null, transactionId, state, null, state,
                        null, null, null, null),
                "The transaction outcome is unresolved; close and reopen the database before further durable work",
                cause);
    }

    static TransactionException transactionRollbackOnly(TransactionId transactionId) {
        return transactionRollbackOnly(transactionId, null);
    }

    static TransactionException transactionRollbackOnly(TransactionId transactionId, Throwable cause) {
        return new TransactionException(
                ErrorCode.TRANSACTION_POISONED,
                "transaction",
                new TransactionException.Context(transactionId, "ROLLBACK_ONLY"),
                "The transaction is rollback-only after a graph-capture failure; call rollback()",
                cause);
    }

    static SchemaException classNotRegistered(String operation, Class<?> type) {
        return new SchemaException(
                ErrorCode.CLASS_NOT_REGISTERED,
                operation,
                new SchemaException.Context(
                        null, null, null, null, null, null, null, null, null, null, null, null, null,
                        null, null, type, null, null, null, null, null, null),
                "The Java type " + type.getTypeName() + " has no runtime schema binding in this database handle",
                null);
    }

    static SchemaException invalidSchemaDefinition(
            String operation, ClassId classId, FieldId fieldId, String message) {
        return new SchemaException(
                ErrorCode.INVALID_SCHEMA_DEFINITION,
                operation,
                new SchemaException.Context(null, classId, fieldId),
                message,
                null);
    }

    static SchemaException codecEncodeFailure(SchemaValueCodecException failure) {
        return new SchemaException(
                ErrorCode.FIELD_ACCESS_FAILED,
                "commit",
                new SchemaException.Context(),
                "A captured value cannot be encoded in its canonical form: " + failure.getMessage(),
                failure);
    }

    static DurabilityException codecCorruption(
            SchemaValueCodecException failure, DurabilityProfile profile, Path path, String message) {
        Long byteOffset = failure.detail() == null ? null : failure.detail().byteOffset();
        String expected = failure.detail() == null ? null : failure.detail().expected();
        String actual = failure.detail() == null ? null : failure.detail().actual();
        return corruption(profile, path, byteOffset, expected, actual, message + ": " + failure.getMessage(), failure);
    }

    static DurabilityException replayCorruption(
            LogReplay.ReplayCorruption failure, DurabilityProfile profile, Path path) {
        return corruption(profile, path, null, null, null, failure.getMessage(), failure);
    }

    static DurabilityException mapLogFailure(
            MutationLogException failure, DurabilityProfile profile, Path path, String message) {
        return switch (failure.failure()) {
            case IO_ERROR -> ioError(profile, path, message + ": " + failure.getMessage(), failure);
            case AMBIGUOUS_DURABLE_OUTCOME -> ambiguous(profile, path, message + ": " + failure.getMessage(), failure);
            default -> corruption(
                    profile,
                    path,
                    failure.detail() == null ? null : failure.detail().byteOffset(),
                    failure.detail() == null ? null : failure.detail().expected(),
                    failure.detail() == null ? null : failure.detail().actual(),
                    message + ": " + failure.getMessage(),
                    failure);
        };
    }

    static RuntimeException mapTransactionFailure(
            MutationLogException failure,
            DurabilityProfile profile,
            Path path,
            TransactionId transactionId,
            String message) {
        return switch (failure.failure()) {
            case EMPTY_TRANSACTION -> new TransactionException(
                    ErrorCode.EMPTY_TRANSACTION,
                    "commit",
                    new TransactionException.Context(transactionId, "ABORTED"),
                    message + ": " + failure.getMessage(),
                    failure);
            case ROLLBACK_FAILED -> new TransactionException(
                    ErrorCode.ROLLBACK_FAILED,
                    "rollback",
                    new TransactionException.Context(transactionId, "ACTIVE"),
                    message + ": " + failure.getMessage(),
                    failure);
            case COMMIT_FAILED -> new TransactionException(
                    ErrorCode.COMMIT_FAILED,
                    "commit",
                    new TransactionException.Context(transactionId, "ACTIVE"),
                    message + ": " + failure.getMessage(),
                    failure);
            case PUBLICATION_FAILED -> ambiguous(profile, path, message + ": " + failure.getMessage(), failure);
            case AMBIGUOUS_DURABLE_OUTCOME -> ambiguous(profile, path, message + ": " + failure.getMessage(), failure);
            case IO_ERROR -> ioError(profile, path, message + ": " + failure.getMessage(), failure);
            default -> corruption(
                    profile,
                    path,
                    failure.detail() == null ? null : failure.detail().byteOffset(),
                    failure.detail() == null ? null : failure.detail().expected(),
                    failure.detail() == null ? null : failure.detail().actual(),
                    message + ": " + failure.getMessage(),
                    failure);
        };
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
