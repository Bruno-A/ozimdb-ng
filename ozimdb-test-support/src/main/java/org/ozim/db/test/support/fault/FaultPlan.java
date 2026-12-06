package org.ozim.db.test.support.fault;

import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * The immutable plan of a deterministic fault injection.
 *
 * <p>A plan selects one boundary and the mode injected there. Every other
 * boundary proceeds unchanged, so a test exercises exactly one failure at a
 * time.</p>
 */
public final class FaultPlan {

    private final Map<FaultEvent, InjectionMode> injections;
    private final long partialByteCount;

    private FaultPlan(Map<FaultEvent, InjectionMode> injections, long partialByteCount) {
        this.injections = injections;
        this.partialByteCount = partialByteCount;
    }

    /**
     * Creates a plan that injects nothing.
     *
     * @return the empty plan
     */
    public static FaultPlan none() {
        return new FaultPlan(new EnumMap<>(FaultEvent.class), 0);
    }

    /**
     * Creates a plan that injects the given mode at the given boundary.
     *
     * @param event the boundary to inject at
     * @param mode the injected mode
     * @return the new plan
     */
    public static FaultPlan at(FaultEvent event, InjectionMode mode) {
        return new FaultPlan(new EnumMap<>(FaultEvent.class), 0).with(event, mode);
    }

    /**
     * Returns a plan that also injects the given mode at the given boundary.
     *
     * @param event the boundary to inject at
     * @param mode the injected mode
     * @return the new plan
     */
    public FaultPlan with(FaultEvent event, InjectionMode mode) {
        Map<FaultEvent, InjectionMode> updated = new EnumMap<>(FaultEvent.class);
        updated.putAll(injections);
        updated.put(event, mode);
        return new FaultPlan(updated, partialByteCount);
    }

    /**
     * Returns a plan that stops partial operations at the given byte count.
     *
     * @param count the declared partial byte count
     * @return the new plan
     */
    public FaultPlan withPartialByteCount(long count) {
        return new FaultPlan(new EnumMap<>(injections), count);
    }

    /**
     * Returns the mode injected at the given boundary.
     *
     * @param event the boundary
     * @return the injected mode, or empty when the boundary proceeds unchanged
     */
    public Optional<InjectionMode> modeAt(FaultEvent event) {
        return Optional.ofNullable(injections.get(event));
    }

    /**
     * Returns the declared partial byte count.
     *
     * @return the partial byte count
     */
    public long partialByteCount() {
        return partialByteCount;
    }

    /**
     * Tells whether the plan injects nothing.
     *
     * @return {@code true} when no boundary is selected
     */
    public boolean isEmpty() {
        return injections.isEmpty();
    }
}
