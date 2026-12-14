package org.ozim.db.internal.schema.runtime;

import java.util.List;
import org.ozim.db.api.Oid;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;

/**
 * Graph-hydration lookup supplied by the reading transaction.
 *
 * <p>The context pins one catalog generation: descriptors, the live runtime
 * binding, the current version, the durable migration paths, and the
 * executable upcasters bound for that generation are all read from the same
 * snapshot, so a schema commit affects only snapshots created after it.</p>
 */
public interface HydrationContext {

    /**
     * Returns one object visible to the reading transaction.
     *
     * @param oid the OID
     * @return the intermediate object, or {@code null} when not visible
     */
    IRObject objectOf(Oid oid);

    /**
     * Returns the retained descriptor of one Class ID and version.
     *
     * @param classId the Class ID
     * @param version the schema version
     * @return the descriptor, or {@code null} when not retained
     */
    SchemaDescriptor descriptorOf(ClassId classId, int version);

    /**
     * Returns the live runtime binding of one Class ID.
     *
     * @param classId the Class ID
     * @return its binding, or {@code null}
     */
    ClassBinding bindingOf(ClassId classId);

    /**
     * Returns the instance already hydrated for one OID in the reading
     * transaction, when the transaction caches managed identity across
     * loads.
     *
     * @param oid the OID
     * @return the cached instance, or {@code null} when none is cached
     */
    default Object cachedInstance(Oid oid) {
        return null;
    }

    /**
     * Returns the migrated intermediate object already produced for one OID
     * in the reading transaction, when the transaction caches it across
     * loads. A cached migrated object at the snapshot's target version is
     * reused without re-executing any upcaster.
     *
     * @param oid the OID
     * @return the cached migrated object, or {@code null} when none is cached
     */
    default IRObject cachedObjectOf(Oid oid) {
        return null;
    }

    /**
     * Returns the schema version current for one Class ID in the pinned
     * catalog generation: the hydration target for stored objects of older
     * versions. {@code 0} when the generation retains no such class.
     *
     * @param classId the Class ID
     * @return the current schema version, or {@code 0}
     */
    int currentVersion(ClassId classId);

    /**
     * Returns the durable migration paths retained for one Class ID in the
     * pinned catalog generation, in canonical order.
     *
     * @param classId the Class ID
     * @return the retained paths, possibly empty
     */
    List<DurableMigrationPath> migrationPathsOf(ClassId classId);

    /**
     * Returns the executable upcaster bound in the pinned catalog generation
     * for one durable migration step of one Class ID.
     *
     * @param classId the Class ID
     * @param step the durable step identity
     * @return the bound executable, or {@code null} when none is bound
     */
    default Upcaster upcasterOf(ClassId classId, DurableMigrationStep step) {
        return null;
    }
}
