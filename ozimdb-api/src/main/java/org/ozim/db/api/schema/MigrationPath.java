package org.ozim.db.api.schema;

import java.util.ArrayList;
import java.util.List;

/**
 * Immutable declaration of an ordered schema migration path.
 *
 * <p>Foundation validates only the endpoint identity/versions and non-null
 * steps. Executable adjacency, class identity, and output contracts are checked
 * when the path is registered. The executable steps supplied with a path are
 * bound for the catalog generation that registers them: an evolving
 * registration binds them for its own reads, and after a reopen the same
 * executables are bound again only by an exact re-registration or a startup
 * {@code SchemaDefinition} that carries the retained path exactly. Published
 * path identities are immutable; a supplied path whose steps do not exactly
 * match the retained durable steps fails registration (or the open) before
 * anything is published.</p>
 */
public final class MigrationPath {
    private final ClassId classId;
    private final int fromVersion;
    private final int toVersion;
    private final List<Upcaster> steps;

    private MigrationPath(Builder builder) {
        classId = builder.classId;
        fromVersion = builder.fromVersion;
        toVersion = builder.toVersion;
        steps = List.copyOf(builder.steps);
    }

    public static Builder builder(ClassId classId, int fromVersion, int toVersion) {
        return new Builder(classId, fromVersion, toVersion);
    }

    ClassId classId() {
        return classId;
    }

    int fromVersion() {
        return fromVersion;
    }

    int toVersion() {
        return toVersion;
    }

    List<Upcaster> steps() {
        return steps;
    }

    public static final class Builder {
        private final ClassId classId;
        private final int fromVersion;
        private final int toVersion;
        private final List<Upcaster> steps;

        private Builder(ClassId classId, int fromVersion, int toVersion) {
            if (classId == null) {
                throw new IllegalArgumentException("Migration Class ID cannot be null");
            }
            if (fromVersion <= 0 || toVersion <= 0 || fromVersion >= toVersion) {
                throw new IllegalArgumentException(
                        "Migration versions must be positive and fromVersion must be less than toVersion");
            }
            this.classId = classId;
            this.fromVersion = fromVersion;
            this.toVersion = toVersion;
            steps = new ArrayList<>();
        }

        private Builder(Builder source) {
            classId = source.classId;
            fromVersion = source.fromVersion;
            toVersion = source.toVersion;
            steps = new ArrayList<>(source.steps);
        }

        public Builder step(Upcaster upcaster) {
            if (upcaster == null) {
                throw new IllegalArgumentException("Migration Upcaster cannot be null");
            }
            Builder copy = new Builder(this);
            copy.steps.add(upcaster);
            return copy;
        }

        public MigrationPath build() {
            return new MigrationPath(this);
        }
    }
}
