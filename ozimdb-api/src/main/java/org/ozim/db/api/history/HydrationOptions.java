package org.ozim.db.api.history;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.ozim.db.api.adapter.AdapterId;
import org.ozim.db.api.adapter.TypeAdapter;
import org.ozim.db.api.config.ModuleOpeningPolicy;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.schema.SchemaBindings;
import org.ozim.db.api.schema.Upcaster;

/**
 * Immutable runtime-only options for materializing a Historical State.
 *
 * <p>Raw reconstruction never uses these options. Java materialization requires
 * explicit schema bindings for every reachable class and field; no ambient
 * class-loading or service discovery is performed.</p>
 */
public final class HydrationOptions {
    private final ClassLoader classLoader;
    private final SchemaBindings schemaBindings;
    private final List<Upcaster> upcasters;
    private final List<TypeAdapter<?>> adapters;
    private final ModuleOpeningPolicy moduleOpening;

    private HydrationOptions(
            ClassLoader classLoader,
            SchemaBindings schemaBindings,
            List<Upcaster> upcasters,
            List<TypeAdapter<?>> adapters,
            ModuleOpeningPolicy moduleOpening) {
        this.classLoader = classLoader;
        this.schemaBindings = schemaBindings;
        this.upcasters = Builder.copyCollection(upcasters, "Upcasters");
        this.adapters = Builder.copyCollection(adapters, "Adapters");
        this.moduleOpening = moduleOpening;
    }

    /**
     * Creates a builder with empty bindings, extension collections, and module
     * opening policy, and with no explicit class loader.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder(
                null,
                SchemaBindings.builder().build(),
                List.of(),
                List.of(),
                ModuleOpeningPolicy.builder().build());
    }

    /**
     * Returns the explicit materialization class loader supplied by the caller.
     *
     * <p>Materialization does not use this loader to locate classes and it has
     * no effect on materialization outcomes: {@link SchemaBindings} carry exact
     * {@code Class} objects already loaded by the caller's loader, and no class
     * is loaded by name. The value is retained alongside the bindings for
     * callers that track their materialization loader.</p>
     *
     * @return the loader, or {@code null} when no explicit loader is supplied
     */
    ClassLoader classLoader() {
        return classLoader;
    }

    /**
     * Returns the explicit Runtime Java Bindings.
     *
     * @return non-null bindings, empty by default
     */
    SchemaBindings schemaBindings() {
        return schemaBindings;
    }

    /**
     * Returns the ordered executable Upcaster snapshot.
     *
     * @return an immutable list
     */
    List<Upcaster> upcasters() {
        return upcasters;
    }

    /**
     * Returns the ordered explicit value-adapter snapshot.
     *
     * @return an immutable list
     */
    List<TypeAdapter<?>> adapters() {
        return adapters;
    }

    /**
     * Returns the API-mediated module-opening policy.
     *
     * @return a non-null policy, empty by default
     */
    ModuleOpeningPolicy moduleOpening() {
        return moduleOpening;
    }

    /**
     * Immutable builder for {@link HydrationOptions}.
     */
    public static final class Builder {
        private final ClassLoader classLoader;
        private final SchemaBindings schemaBindings;
        private final List<Upcaster> upcasters;
        private final List<TypeAdapter<?>> adapters;
        private final ModuleOpeningPolicy moduleOpening;

        private Builder(
                ClassLoader classLoader,
                SchemaBindings schemaBindings,
                List<Upcaster> upcasters,
                List<TypeAdapter<?>> adapters,
                ModuleOpeningPolicy moduleOpening) {
            this.classLoader = classLoader;
            this.schemaBindings = schemaBindings;
            this.upcasters = copyCollection(upcasters, "Upcasters");
            this.adapters = copyCollection(adapters, "Adapters");
            this.moduleOpening = moduleOpening;
        }

        /**
         * Supplies an explicit class loader.
         *
         * <p>The loader is retained on the built options but is not consulted
         * during materialization and locates no classes: schema bindings carry
         * exact {@code Class} objects, so supplying a loader neither changes
         * which classes materialize nor validates that they were loaded by it.</p>
         *
         * @param classLoader a non-null loader
         * @return a new immutable builder
         * @throws IllegalArgumentException if {@code classLoader} is null
         */
        public Builder classLoader(ClassLoader classLoader) {
            if (classLoader == null) {
                throw new IllegalArgumentException("Class loader cannot be null");
            }
            return new Builder(classLoader, schemaBindings, upcasters, adapters, moduleOpening);
        }

        /**
         * Supplies explicit Runtime Java Bindings.
         *
         * @param bindings non-null bindings
         * @return a new immutable builder
         * @throws IllegalArgumentException if {@code bindings} is null
         */
        public Builder schemaBindings(SchemaBindings bindings) {
            if (bindings == null) {
                throw new IllegalArgumentException("Schema bindings cannot be null");
            }
            return new Builder(classLoader, bindings, upcasters, adapters, moduleOpening);
        }

        /**
         * Supplies an ordered Upcaster snapshot.
         *
         * @param upcasters a non-null collection containing non-null Upcasters
         * @return a new immutable builder
         * @throws IllegalArgumentException if the collection or an element is null
         */
        public Builder upcasters(Collection<Upcaster> upcasters) {
            return new Builder(
                    classLoader,
                    schemaBindings,
                    copyCollection(upcasters, "Upcasters"),
                    adapters,
                    moduleOpening);
        }

        /**
         * Supplies an ordered explicit value-adapter snapshot.
         *
         * @param adapters a non-null collection containing non-null adapters
         * @return a new immutable builder
         * @throws IllegalArgumentException if the collection, an element, or adapter
         *         metadata is null or invalid
         * @throws ConfigurationException with {@link ErrorCode#DUPLICATE_ADAPTER}
         *         when two adapters have the same identity
         */
        public Builder adapters(Collection<TypeAdapter<?>> adapters) {
            List<TypeAdapter<?>> snapshot = copyCollection(adapters, "Adapters");
            Set<AdapterId> identities = new HashSet<>();
            for (TypeAdapter<?> adapter : snapshot) {
                AdapterId id = adapter.id();
                if (id == null) {
                    throw new IllegalArgumentException("Adapter ID cannot be null");
                }
                if (adapter.version() <= 0) {
                    throw new IllegalArgumentException("Adapter version must be positive");
                }
                if (!identities.add(id)) {
                    throw new ConfigurationException(
                            ErrorCode.DUPLICATE_ADAPTER,
                            "adapters",
                            new ConfigurationException.Context(null, id, null, null),
                            "Duplicate adapter ID: " + id,
                            null);
                }
            }
            return new Builder(classLoader, schemaBindings, upcasters, snapshot, moduleOpening);
        }

        /**
         * Supplies the API-mediated module-opening policy.
         *
         * @param policy a non-null policy
         * @return a new immutable builder
         * @throws IllegalArgumentException if {@code policy} is null
         */
        public Builder moduleOpening(ModuleOpeningPolicy policy) {
            if (policy == null) {
                throw new IllegalArgumentException("Module opening policy cannot be null");
            }
            return new Builder(classLoader, schemaBindings, upcasters, adapters, policy);
        }

        /**
         * Builds immutable hydration options with defensive collection copies.
         *
         * @return the immutable options
         */
        public HydrationOptions build() {
            return new HydrationOptions(classLoader, schemaBindings, upcasters, adapters, moduleOpening);
        }

        private static <T> List<T> copyCollection(Collection<T> values, String label) {
            if (values == null) {
                throw new IllegalArgumentException(label + " cannot be null");
            }
            List<T> copy = new ArrayList<>(values);
            for (T value : copy) {
                if (value == null) {
                    throw new IllegalArgumentException(label + " cannot contain null");
                }
            }
            return Collections.unmodifiableList(copy);
        }
    }
}
