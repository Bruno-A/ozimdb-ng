package org.ozim.db.api;

import java.nio.file.Path;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.IntegrityException;
import org.ozim.db.api.exception.LifecycleException;
import org.ozim.db.api.exception.SchemaException;
import org.ozim.db.api.exception.TransactionException;

/**
 * A thread-safe handle to one open OZimDB database.
 *
 * <p>Closing a database is idempotent. A close refuses to proceed while transactions
 * are active and invalidates idle sessions after the database has closed.</p>
 */
public interface Database extends AutoCloseable {
    /**
     * Creates an immutable builder for a database directory without accessing it.
     *
     * @param directory the database directory
     * @return a new builder
     * @throws IllegalArgumentException if {@code directory} is null
     */
    static DatabaseBuilder builder(Path directory) {
        return new DatabaseBuilder(directory);
    }

    /**
     * Opens a database with the contract defaults.
     *
     * <p>This is equivalent to {@code builder(directory).open()}.</p>
     *
     * @param directory the database directory
     * @return an open database
     * @throws IllegalArgumentException if {@code directory} is null
     * @throws ConfigurationException with {@link ErrorCode#INVALID_CONFIGURATION} when validation fails or no single
     *         engine provider is resolvable, with {@link ErrorCode#INVALID_DATABASE_DIRECTORY} when the target path is
     *         unusable, with {@link ErrorCode#CREATION_INCOMPLETE} when a genesis pair is partial or unprovable, and
     *         with {@link ErrorCode#INVALID_INTEGRITY_CONFIGURATION} when the configured mode differs from the
     *         existing database
     * @throws LifecycleException with {@link ErrorCode#DATABASE_BUSY} when a live Directory Lease is held
     * @throws DurabilityException with {@link ErrorCode#DURABILITY_UNSUPPORTED} when the platform cannot provide the
     *         required durability, or with {@link ErrorCode#IO_ERROR}, {@link ErrorCode#CORRUPTION_DETECTED},
     *         {@link ErrorCode#PUBLICATION_FAILED}, or {@link ErrorCode#UNKNOWN_PUBLICATION_OUTCOME} on a storage
     *         failure
     * @throws IntegrityException with {@link ErrorCode#CRYPTO_UNAVAILABLE},
     *         {@link ErrorCode#KEY_CONFIGURATION_INVALID}, {@link ErrorCode#SIGNING_FAILED}, or
     *         {@link ErrorCode#VERIFICATION_FAILED} in signed mode
     * @throws SchemaException with {@link ErrorCode#MODULE_NOT_OPEN} when a declared module-opening package is not
     *         open to {@code ozimdb.api}
     */
    static Database open(Path directory) {
        return builder(directory).open();
    }

    /**
     * Creates a session attached to this database.
     *
     * @return a new thread-confined session
     * @throws LifecycleException with {@link ErrorCode#DATABASE_CLOSED} after the database has closed
     * @throws TransactionException with {@link ErrorCode#TRANSACTION_POISONED} after an
     *         ambiguous durable outcome; close and reopen the database to reconcile it
     */
    Session session();

    /**
     * Closes this database and invalidates its idle sessions.
     *
     * <p>The call is idempotent. It retains the diagnostic {@code LOCK} file and
     * reports a failure only when the lease cleanup cannot be proved.</p>
     *
     * @throws LifecycleException with {@link ErrorCode#ACTIVE_TRANSACTIONS} while a read or write transaction is
     *         active, and with {@link ErrorCode#CLOSE_FAILED} when lease cleanup cannot be proven
     */
    @Override
    void close();
}
