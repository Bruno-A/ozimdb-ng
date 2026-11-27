package org.ozim.db.api.history;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.ozim.db.api.Oid;
import org.ozim.db.api.index.IndexCatalog;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaCatalog;

/**
 * Immutable, class-independent database state reconstructed at one history target.
 *
 * <p>Construction is package-private for the engine-owned factory introduced by a
 * later milestone. The OID-keyed map is defensively copied and immutable.</p>
 */
public final class HistoricalState {
    private final ResolvedHistoryTarget target;
    private final VerificationReport verificationReport;
    private final SchemaCatalog schemas;
    private final IndexCatalog indexes;
    private final Map<Oid, IRObject> objects;
    private final Oid oidHighWater;

    HistoricalState(
            ResolvedHistoryTarget target,
            VerificationReport verificationReport,
            SchemaCatalog schemas,
            IndexCatalog indexes,
            Map<Oid, IRObject> objects,
            Oid oidHighWater) {
        if (target == null || verificationReport == null || schemas == null || indexes == null || oidHighWater == null) {
            throw new IllegalArgumentException(
                    "Target, verification report, catalogs, and OID high-water mark cannot be null");
        }
        this.target = target;
        this.verificationReport = verificationReport;
        this.schemas = schemas;
        this.indexes = indexes;
        this.objects = copyObjects(objects);
        this.oidHighWater = oidHighWater;
    }

    /**
     * Returns the resolved target.
     *
     * @return a non-null resolved target
     */
    public ResolvedHistoryTarget target() {
        return target;
    }

    /**
     * Returns the complete source verification report.
     *
     * @return a non-null report
     */
    public VerificationReport verificationReport() {
        return verificationReport;
    }

    /**
     * Returns the Schema Catalog snapshot visible at the target.
     *
     * @return a non-null catalog
     */
    public SchemaCatalog schemas() {
        return schemas;
    }

    /**
     * Returns the Index Catalog snapshot visible at the target.
     *
     * @return a non-null catalog
     */
    public IndexCatalog indexes() {
        return indexes;
    }

    /**
     * Returns live objects keyed by their preserved OIDs.
     *
     * @return an immutable map
     */
    public Map<Oid, IRObject> objects() {
        return objects;
    }

    /**
     * Returns the next source OID allocator value at the target.
     *
     * @return a positive OID high-water mark
     */
    public Oid oidHighWater() {
        return oidHighWater;
    }

    @Override
    public boolean equals(Object other) {
        return this == other || other instanceof HistoricalState state
                && target.equals(state.target)
                && verificationReport.equals(state.verificationReport)
                && schemas.equals(state.schemas)
                && indexes.equals(state.indexes)
                && objects.equals(state.objects)
                && oidHighWater.equals(state.oidHighWater);
    }

    @Override
    public int hashCode() {
        return Objects.hash(target, verificationReport, schemas, indexes, objects, oidHighWater);
    }

    private static Map<Oid, IRObject> copyObjects(Map<Oid, IRObject> objects) {
        if (objects == null) {
            throw new IllegalArgumentException("Objects cannot be null");
        }
        Map<Oid, IRObject> copy = new LinkedHashMap<>();
        objects.forEach((oid, object) -> {
            if (oid == null || object == null) {
                throw new IllegalArgumentException("Object map keys and values cannot be null");
            }
            copy.put(oid, object);
        });
        return Collections.unmodifiableMap(copy);
    }
}
