package org.ozim.db.internal.engine;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;
import org.ozim.db.internal.schema.runtime.BoundMigrationPath;

/**
 * The write transaction's staged executable upcasters.
 *
 * <p>Executables are staged separately from the durable catalog staging: a
 * rename-only or exact re-registration that removes staged durable paths
 * never unbinds executables. A later registration for the same Class ID
 * replaces the executables it supplies for those steps and leaves the rest
 * of the transaction's bindings (and the committed state's) intact. Lookup
 * reads staged bindings first, then the committed state's; a rollback
 * discards the whole staging area with the transaction.</p>
 */
final class StagedUpcasters {

    private final DatabaseState base;
    private final Map<ClassId, Map<DurableMigrationStep, Upcaster>> staged = new TreeMap<>();

    StagedUpcasters(DatabaseState base) {
        this.base = base;
    }

    /** Stages the executables of one registration, replacing per-step bindings it supplies. */
    void stage(ClassId classId, List<BoundMigrationPath> boundPaths) {
        if (boundPaths.isEmpty()) {
            return;
        }
        Map<DurableMigrationStep, Upcaster> byStep =
                staged.computeIfAbsent(classId, key -> new LinkedHashMap<>());
        for (BoundMigrationPath bound : boundPaths) {
            for (DurableMigrationStep step : bound.path().steps()) {
                Upcaster upcaster = bound.upcasterFor(step);
                if (upcaster != null) {
                    byStep.put(step, upcaster);
                }
            }
        }
    }

    /** Returns the staged or committed executable bound for one durable step. */
    Upcaster lookup(ClassId classId, DurableMigrationStep step) {
        Map<DurableMigrationStep, Upcaster> stagedForClass = staged.get(classId);
        if (stagedForClass != null) {
            Upcaster upcaster = stagedForClass.get(step);
            if (upcaster != null) {
                return upcaster;
            }
        }
        return base.upcasterOf(classId, step);
    }

    /** Returns the committed executable registry after merging the staged bindings. */
    Map<ClassId, Map<DurableMigrationStep, Upcaster>> applied() {
        Map<ClassId, Map<DurableMigrationStep, Upcaster>> merged = new TreeMap<>();
        base.upcasters().forEach((classId, byStep) ->
                merged.put(classId, new LinkedHashMap<>(byStep)));
        staged.forEach((classId, byStep) ->
                merged.computeIfAbsent(classId, key -> new LinkedHashMap<>()).putAll(byStep));
        return merged;
    }
}
