package org.ozim.db.internal.schema.codec;

import org.ozim.db.api.schema.ClassId;

/**
 * The descriptor lookup key carried by one {@code OBJECT_PUT} payload.
 *
 * <p>An object record names the retained descriptor that decodes it. Reading
 * the identity first lets a reader select that descriptor without duplicating
 * the value grammar; the complete decode then validates the identity again
 * against the supplied descriptor.</p>
 *
 * @param classId the object Class ID
 * @param schemaVersion the object schema version
 * @param fieldCount the declared field count
 */
public record DecodedObjectIdentity(ClassId classId, int schemaVersion, int fieldCount) {
}
