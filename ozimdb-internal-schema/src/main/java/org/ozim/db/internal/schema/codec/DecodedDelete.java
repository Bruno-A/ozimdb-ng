package org.ozim.db.internal.schema.codec;

import org.ozim.db.api.Oid;
import org.ozim.db.api.schema.ClassId;

/**
 * One decoded object deletion.
 *
 * @param oid the object identity
 * @param classId the object Class ID
 * @param schemaVersion the last persisted schema version
 */
public record DecodedDelete(Oid oid, ClassId classId, int schemaVersion) {
}
