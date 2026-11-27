package org.ozim.db.api.schema;

/**
 * Pure deterministic transformation of one object between adjacent schema
 * versions.
 *
 * <p>Implementations must not access a database, session, clock, randomness, or
 * external I/O. Registration validates executable version and output contracts
 * before publishing a migration path.</p>
 */
public interface Upcaster {
    UpcasterId id();
    ClassId classId();
    int fromVersion();
    int toVersion();
    IRObject upgrade(IRObject source);
}
