package org.ozim.db.internal.engine;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.ozim.db.api.Oid;

/**
 * The database-wide ownership of exact managed Java instances.
 *
 * <p>Ownership is tracked by reference identity, never by domain equality.
 * An entry is published when an instance is hydrated or when the write
 * transaction that captured it commits; a rolled-back capture publishes
 * nothing. While an entry lives, the instance cannot be adopted by another
 * write transaction or session: only the owning session may reattach it,
 * and only through an explicit OID-based update. Closing the owning
 * session releases its entries, and a committed delete removes the entry
 * of its OID. Reuse inside the capturing transaction itself is decided by
 * that transaction's identity map, not by this registry.</p>
 */
final class AttachmentRegistry {

    /**
     * One owned instance and the session that owns it.
     *
     * @param session the owning session
     * @param oid the OID the instance is attached under
     */
    record Attachment(EngineSession session, Oid oid) {
    }

    private final IdentityHashMap<Object, Attachment> attachments = new IdentityHashMap<>();

    synchronized Attachment get(Object instance) {
        return attachments.get(instance);
    }

    synchronized void register(EngineSession session, Object instance, Oid oid) {
        attachments.put(instance, new Attachment(session, oid));
    }

    synchronized void registerAll(EngineSession session, Map<Object, Oid> entries) {
        entries.forEach((instance, oid) -> attachments.put(instance, new Attachment(session, oid)));
    }

    synchronized void releaseSession(EngineSession session) {
        List<Object> owned = new ArrayList<>();
        attachments.forEach((instance, attachment) -> {
            if (attachment.session() == session) {
                owned.add(instance);
            }
        });
        owned.forEach(attachments::remove);
    }

    synchronized void removeByOid(Oid oid) {
        List<Object> owned = new ArrayList<>();
        attachments.forEach((instance, attachment) -> {
            if (attachment.oid().equals(oid)) {
                owned.add(instance);
            }
        });
        owned.forEach(attachments::remove);
    }
}
