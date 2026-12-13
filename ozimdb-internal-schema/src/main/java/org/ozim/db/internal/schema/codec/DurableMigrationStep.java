package org.ozim.db.internal.schema.codec;

/**
 * One durable upcaster step of a migration path: the stable upcaster ID and
 * the adjacent schema versions it upgrades between.
 *
 * <p>Executable upcaster code is application-owned and never persisted; only
 * this identity crosses the durable boundary.</p>
 *
 * @param upcasterId the stable upcaster ID text
 * @param fromVersion the source schema version of the step
 * @param toVersion the target schema version of the step
 */
public record DurableMigrationStep(String upcasterId, int fromVersion, int toVersion) {

    public DurableMigrationStep {
        if (upcasterId == null || upcasterId.isBlank()) {
            throw new IllegalArgumentException("Upcaster ID cannot be null or blank");
        }
        if (fromVersion <= 0 || toVersion <= fromVersion) {
            throw new IllegalArgumentException("Step versions must be positive and strictly increasing");
        }
    }
}
