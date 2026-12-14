package org.ozim.db.internal.engine;

import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;

/**
 * The session-ownership fence of one write transaction: an instance owned by
 * an earlier transaction or another session is never adopted under a new OID,
 * and reattachment happens only through an explicit {@code update(OID, instance)}
 * in its owning session. Extracted from {@code EngineWriteTransaction} so the
 * transaction class stays under the source-size ceiling while the index
 * staging of ticket 20 lands beside it.
 */
final class WriteAttachmentGuard {

    private WriteAttachmentGuard() {
    }

    static void requireNotOwnedElsewhere(
            EngineDatabase database, EngineSession session, TransactionId transactionId,
            Object instance, String operation) {
        AttachmentRegistry.Attachment attachment = database.attachments().get(instance);
        if (attachment == null) {
            return;
        }
        throw EngineFailures.ambiguousAttachment(
                operation,
                database.directory(), database.databaseUuid(), transactionId, attachment.oid(),
                attachment.session() == session
                        ? "it is owned by this session under an earlier transaction; "
                                + "reattach it only through an explicit update(OID, instance)"
                        : "it is owned by another session; "
                                + "an owned instance is never adopted under a new OID");
    }

    static void requireUpdateAttachable(
            EngineDatabase database, EngineSession session, TransactionId transactionId,
            Object replacement, Oid oid) {
        AttachmentRegistry.Attachment attachment = database.attachments().get(replacement);
        if (attachment == null) {
            return;
        }
        if (attachment.session() != session) {
            throw EngineFailures.ambiguousAttachment(
                    "update", database.directory(), database.databaseUuid(), transactionId, attachment.oid(),
                    "it is owned by another session; update through OID only in its owning session");
        }
        if (!attachment.oid().equals(oid)) {
            throw EngineFailures.ambiguousAttachment(
                    "update", database.directory(), database.databaseUuid(), transactionId, attachment.oid(),
                    "it is owned by this session under another OID");
        }
    }
}
