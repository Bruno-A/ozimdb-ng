package org.ozim.db.api;

import java.nio.file.Path;
import org.ozim.db.api.exception.ConfigurationException;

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
     * @throws ConfigurationException if the configuration cannot be opened
     */
    static Database open(Path directory) {
        return builder(directory).open();
    }

    /**
     * Creates a session attached to this database.
     *
     * @return a new thread-confined session
     */
    Session session();

    /**
     * Closes this database and invalidates its idle sessions.
     */
    @Override
    void close();
}
