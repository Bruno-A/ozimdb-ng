package org.ozim.db.internal.schema.codec;

import java.util.List;

/**
 * One durable migration path for a Class ID: the source and target schema
 * versions and the ordered upcaster steps between them.
 *
 * <p>A zero-step path represents built-in automatic compatible evolution.
 * Published paths are additive and immutable; a defective path is bypassed by
 * a new target version, never edited.</p>
 *
 * @param fromVersion the source schema version
 * @param toVersion the target schema version
 * @param steps the ordered steps, possibly empty
 */
public record DurableMigrationPath(int fromVersion, int toVersion, List<DurableMigrationStep> steps) {

    public DurableMigrationPath {
        if (fromVersion <= 0 || toVersion <= fromVersion) {
            throw new IllegalArgumentException("Path versions must be positive and strictly increasing");
        }
        if (steps == null) {
            throw new IllegalArgumentException("Path steps cannot be null");
        }
        steps = List.copyOf(steps);
    }
}
