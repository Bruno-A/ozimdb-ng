package org.ozim.db.internal.schema.codec;

import org.ozim.db.api.Oid;
import org.ozim.db.api.schema.IRObject;

/**
 * One decoded object replacement.
 *
 * @param oid the object identity
 * @param object the decoded schema version and field values
 */
public record DecodedObject(Oid oid, IRObject object) {
}
