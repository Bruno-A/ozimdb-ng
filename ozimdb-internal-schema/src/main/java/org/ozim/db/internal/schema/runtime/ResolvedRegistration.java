package org.ozim.db.internal.schema.runtime;

import java.util.List;
import java.util.Objects;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;

/**
 * The outcome of one registration resolution.
 *
 * <p>The durable migration paths are the ones this registration publishes;
 * the bound paths carry the executable upcasters supplied with the
 * declaration, including the exact re-registration and startup rebind cases
 * that publish nothing durable. Executable binding is therefore independent
 * of durable publication: a rename-only rebind never unbinds executables by
 * removing staged durable paths.</p>
 *
 * @param descriptor the resolved descriptor (the retained one unless a new
 *        version is published)
 * @param binding the reconstructed runtime binding
 * @param outcome the durable publication outcome
 * @param migrationPaths the durable migration paths to publish, empty unless
 *        a new descriptor version is published
 * @param boundPaths the executable migration paths supplied by the declaration
 */
public record ResolvedRegistration(
        SchemaDescriptor descriptor,
        ClassBinding binding,
        SchemaRuntime.Outcome outcome,
        List<DurableMigrationPath> migrationPaths,
        List<BoundMigrationPath> boundPaths) {

    /**
     * Validates the outcome and defensively copies the path lists. A
     * convenience constructor without bound paths serves registrations that
     * supply no migration executables.
     *
     * @param descriptor the resolved descriptor
     * @param binding the reconstructed runtime binding
     * @param outcome the durable publication outcome
     * @param migrationPaths the durable migration paths to publish
     */
    public ResolvedRegistration(
            SchemaDescriptor descriptor,
            ClassBinding binding,
            SchemaRuntime.Outcome outcome,
            List<DurableMigrationPath> migrationPaths) {
        this(descriptor, binding, outcome, migrationPaths, List.of());
    }

    /**
     * Validates and defensively copies the outcome.
     *
     * @throws IllegalArgumentException when a component is null or durable
     *         paths accompany an outcome that publishes no descriptor
     */
    public ResolvedRegistration {
        Objects.requireNonNull(descriptor, "Resolved descriptor cannot be null");
        Objects.requireNonNull(binding, "Resolved binding cannot be null");
        Objects.requireNonNull(outcome, "Resolved outcome cannot be null");
        migrationPaths = migrationPaths == null ? List.of() : List.copyOf(migrationPaths);
        boundPaths = boundPaths == null ? List.of() : List.copyOf(boundPaths);
        if (outcome != SchemaRuntime.Outcome.NEW_DESCRIPTOR && !migrationPaths.isEmpty()) {
            throw new IllegalArgumentException("Only a new descriptor publishes migration paths");
        }
    }
}
