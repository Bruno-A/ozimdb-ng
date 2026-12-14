package org.ozim.db.api.schema;

import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;

/**
 * Pure deterministic transformation of one object between adjacent schema
 * versions.
 *
 * <p>Implementations must not access a database, session, clock, randomness, or
 * external I/O. The engine validates the returned object after every step,
 * before the next step or any Java construction: it must keep the Class ID,
 * carry the step's target schema version, and exactly match the target
 * schema's fields and value types. A step that throws, returns {@code null},
 * or returns an object that does not exactly match its target schema fails the
 * affected hydration with {@link SchemaException} /
 * {@link ErrorCode#MIGRATION_FAILED}; a step with no bound executable fails
 * with {@link ErrorCode#UPCASTER_MISSING}.</p>
 */
public interface Upcaster {
    UpcasterId id();
    ClassId classId();
    int fromVersion();
    int toVersion();
    IRObject upgrade(IRObject source);
}
