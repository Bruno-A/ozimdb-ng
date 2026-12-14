package org.ozim.db.internal.schema.runtime;

import java.util.List;
import java.util.Objects;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.DurableMigrationStep;

/**
 * One supplied migration path together with its executable upcasters.
 *
 * <p>The durable form carries only the stable step identities that cross the
 * durable boundary; the executable list is parallel to those steps and stays
 * in memory, bound to one catalog generation. A zero-step path has an empty
 * executable list and denotes built-in automatic evolution.</p>
 *
 * @param path the durable path identity
 * @param upcasters the executable step parallel to {@code path.steps()}
 */
public record BoundMigrationPath(DurableMigrationPath path, List<Upcaster> upcasters) {

    /**
     * Validates and defensively copies the binding.
     *
     * @throws IllegalArgumentException when either component is null, a step
     *         executable is null, or the executables do not parallel the steps
     */
    public BoundMigrationPath {
        Objects.requireNonNull(path, "Bound migration path cannot be null");
        Objects.requireNonNull(upcasters, "Bound migration upcasters cannot be null");
        upcasters = List.copyOf(upcasters);
        if (upcasters.size() != path.steps().size()) {
            throw new IllegalArgumentException(
                    "Executable upcasters must parallel the durable migration steps exactly");
        }
    }

    /**
     * Returns the executable bound to one durable step.
     *
     * @param step the durable step identity
     * @return the executable upcaster, or {@code null} when this path binds none
     */
    public Upcaster upcasterFor(DurableMigrationStep step) {
        int index = path.steps().indexOf(step);
        return index < 0 ? null : upcasters.get(index);
    }
}
