package org.ozim.db.api.internal;

import org.ozim.db.api.Database;
import org.ozim.db.api.DatabaseBuilder;

/**
 * The sole explicit service through which the public API resolves the storage engine.
 *
 * <p>This type is not compatibility API. It is qualified-exported only to
 * {@code ozimdb.internal.engine}, and consumers never name it: they require the
 * {@code ozimdb} aggregate instead. Exactly one provider must be resolvable when
 * a database is opened. Zero or several providers fail with
 * {@link org.ozim.db.api.exception.ErrorCode#INVALID_CONFIGURATION}.</p>
 *
 * <p>User adapters, tokenizers, Upcasters, integrity providers, and schema or
 * index definitions are registered explicitly and never use service discovery.</p>
 */
public interface EngineProvider {

    /**
     * Creates a database for an already validated configuration.
     *
     * @param builder the validated builder whose configuration the engine owns
     * @return the open database
     */
    Database create(DatabaseBuilder builder);
}
