package org.ozim.db.api.integrity;

/**
 * The integrity policy fixed when a database is created.
 *
 * <p>{@link #NONE} stores no commit chain, {@link #HASH_CHAIN} provides internal
 * tamper evidence, and {@link #SIGNED_HASH_CHAIN} additionally authenticates
 * signed artifacts under externally trusted keys.</p>
 */
public enum IntegrityMode {
    NONE,
    HASH_CHAIN,
    SIGNED_HASH_CHAIN
}
