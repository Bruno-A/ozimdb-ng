package org.ozim.db.internal.engine;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.ozim.db.api.Oid;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;

/**
 * The final-overlay referential-integrity scan of one write transaction.
 *
 * <p>Every live object of the final overlay is scanned in deterministic OID
 * order; direct fields, inherited fields, array elements, list and set
 * elements, map keys and values, and present {@code Optional} values all
 * count as references. Objects deleted in the same transaction are absent
 * from the live overlay, so their outgoing references are ignored and a
 * mutually referenced cycle can be deleted as a unit. The first live
 * reference to a deleted OID fails the commit attempt without touching the
 * transaction, so the caller can remove the reference and retry.</p>
 */
final class ReferentialIntegrity {

    private ReferentialIntegrity() {
    }

    static void requireNoDeletedReferences(
            Map<Oid, IRObject> liveObjects,
            Set<Oid> deletedOids,
            EngineDatabase database,
            TransactionId transactionId) {
        if (deletedOids.isEmpty()) {
            return;
        }
        for (Oid source : new TreeSet<>(liveObjects.keySet())) {
            IRObject object = liveObjects.get(source);
            for (IRValue value : object.fields().values()) {
                Oid target = firstDeletedReference(value, deletedOids);
                if (target != null) {
                    throw EngineFailures.referentialIntegrity(
                            database.directory(), database.databaseUuid(), transactionId, source, target);
                }
            }
        }
    }

    private static Oid firstDeletedReference(IRValue value, Set<Oid> deletedOids) {
        if (value instanceof IRValue.OidReference reference) {
            return deletedOids.contains(reference.oid()) ? reference.oid() : null;
        }
        Iterable<IRValue> children = childrenOf(value);
        if (children == null) {
            return null;
        }
        for (IRValue child : children) {
            Oid found = firstDeletedReference(child, deletedOids);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static Iterable<IRValue> childrenOf(IRValue value) {
        if (value instanceof IRValue.ArrayValue array) {
            return array.values();
        }
        if (value instanceof IRValue.ListValue list) {
            return list.values();
        }
        if (value instanceof IRValue.SetValue set) {
            return set.values();
        }
        if (value instanceof IRValue.MapValue map) {
            return map.values().entrySet().stream()
                    .flatMap(entry -> java.util.stream.Stream.of(entry.getKey(), entry.getValue()))
                    .toList();
        }
        if (value instanceof IRValue.OptionalValue optional) {
            return java.util.List.of(optional.value());
        }
        return null;
    }
}
