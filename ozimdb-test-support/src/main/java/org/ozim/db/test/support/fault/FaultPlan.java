package org.ozim.db.test.support.fault;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * The immutable plan of a deterministic fault injection.
 *
 * <p>A plan selects one boundary and the mode injected there. Every other
 * boundary proceeds unchanged, so a test exercises exactly one failure at a
 * time.</p>
 *
 * <p>A boundary is reached more than once during one database lifetime: a
 * segment is forced once for its header, once for the reservation, once for
 * the mutation data, and once for the terminal. A plan therefore selects the
 * occurrence it targets, and the occurrence is counted per artifact, so the
 * second force of the first segment is a different boundary from the second
 * force of the manifest.</p>
 *
 * <p>A plan may also restrict an injection to the artifacts whose path text
 * contains a fragment. The fragment distinguishes the artifacts of one
 * publication, for example the temporary checkpoint file from the retained
 * generation.</p>
 */
public final class FaultPlan {

    /**
     * One planned injection at one boundary.
     *
     * @param mode the injected mode
     * @param artifactFragment the artifact path fragment the injection is limited to,
     *     or {@code null} for every artifact
     * @param fromOccurrence the first occurrence to inject, counted per artifact
     */
    public record Injection(InjectionMode mode, String artifactFragment, int fromOccurrence) {

        /**
         * Creates an injection.
         *
         * @param mode the injected mode
         * @param artifactFragment the artifact path fragment, or {@code null} for every artifact
         * @param fromOccurrence the first occurrence to inject, counted per artifact
         * @throws NullPointerException when the mode is null
         * @throws IllegalArgumentException when the first occurrence is negative
         */
        public Injection {
            Objects.requireNonNull(mode, "Injection mode cannot be null");
            if (fromOccurrence < 0) {
                throw new IllegalArgumentException("The first injected occurrence cannot be negative");
            }
        }

        /**
         * Tells whether the injection applies to the given artifact.
         *
         * @param artifact the artifact path text
         * @return {@code true} when the injection is limited to this artifact or to no artifact
         */
        public boolean matches(String artifact) {
            return artifactFragment == null || (artifact != null && artifact.contains(artifactFragment));
        }
    }

    private final Map<FaultEvent, Injection> injections;
    private final PartialLength partialLength;

    private FaultPlan(Map<FaultEvent, Injection> injections, PartialLength partialLength) {
        this.injections = injections;
        this.partialLength = partialLength;
    }

    /**
     * Creates a plan that injects nothing.
     *
     * @return the empty plan
     */
    public static FaultPlan none() {
        return new FaultPlan(new EnumMap<>(FaultEvent.class), PartialLength.declaredBytes(0));
    }

    /**
     * Creates a plan that injects the given mode at the given boundary.
     *
     * @param event the boundary to inject at
     * @param mode the injected mode
     * @return the new plan
     */
    public static FaultPlan at(FaultEvent event, InjectionMode mode) {
        return new FaultPlan(new EnumMap<>(FaultEvent.class), PartialLength.declaredBytes(0)).with(event, mode);
    }

    /**
     * Returns a plan that also injects the given mode at the given boundary.
     *
     * @param event the boundary to inject at
     * @param mode the injected mode
     * @return the new plan
     */
    public FaultPlan with(FaultEvent event, InjectionMode mode) {
        Objects.requireNonNull(event, "Fault event cannot be null");
        Objects.requireNonNull(mode, "Injection mode cannot be null");
        return atOccurrence(event, new Injection(mode, null, 0));
    }

    /**
     * Returns a plan that injects at the given boundary only from the given
     * occurrence onwards.
     *
     * <p>The occurrence is counted per artifact, so the same plan selects the
     * second force of every artifact it touches.</p>
     *
     * @param event the boundary to inject at
     * @param occurrence the first occurrence to inject, counted per artifact
     * @return the new plan
     * @throws IllegalArgumentException when the occurrence is negative
     */
    public FaultPlan fromOccurrence(FaultEvent event, int occurrence) {
        return atOccurrence(event, new Injection(modeOf(event), fragmentOf(event), occurrence));
    }

    /**
     * Returns a plan that injects at the given boundary only on the artifacts
     * whose path text contains the given fragment.
     *
     * @param event the boundary to inject at
     * @param artifactFragment the artifact path fragment
     * @return the new plan
     * @throws IllegalArgumentException when the fragment is empty
     */
    public FaultPlan onArtifact(FaultEvent event, String artifactFragment) {
        return onArtifact(event, artifactFragment, 0);
    }

    /**
     * Returns a plan that injects at the given boundary only on the artifacts
     * whose path text contains the given fragment, and only from the given
     * occurrence onwards.
     *
     * @param event the boundary to inject at
     * @param artifactFragment the artifact path fragment
     * @param occurrence the first occurrence to inject, counted per artifact
     * @return the new plan
     * @throws IllegalArgumentException when the fragment is empty or the occurrence is negative
     */
    public FaultPlan onArtifact(FaultEvent event, String artifactFragment, int occurrence) {
        Objects.requireNonNull(event, "Fault event cannot be null");
        if (artifactFragment == null || artifactFragment.isEmpty()) {
            throw new IllegalArgumentException("An artifact fragment is required");
        }
        if (occurrence < 0) {
            throw new IllegalArgumentException("The first injected occurrence cannot be negative");
        }
        return atOccurrence(event, new Injection(modeOf(event), artifactFragment, occurrence));
    }

    /**
     * Returns a plan that stops partial operations at the given byte count.
     *
     * @param count the declared partial byte count
     * @return the new plan
     */
    public FaultPlan withPartialByteCount(long count) {
        return new FaultPlan(new EnumMap<>(injections), PartialLength.declaredBytes(count));
    }

    /**
     * Returns a plan that stops partial operations one byte before the end.
     *
     * <p>The crash matrix requires the {@code length - 1} partial byte count
     * next to the zero-byte count, because a frame that is one byte short is
     * not the same failure as a frame that was never written.</p>
     *
     * @return the new plan
     */
    public FaultPlan withPartialLengthMinusOne() {
        return new FaultPlan(new EnumMap<>(injections), PartialLength.lengthMinusOne());
    }

    /**
     * Returns the mode injected at the given boundary.
     *
     * @param event the boundary
     * @return the injected mode, or empty when the boundary proceeds unchanged
     */
    public Optional<InjectionMode> modeAt(FaultEvent event) {
        Injection injection = injections.get(event);
        return injection == null ? Optional.empty() : Optional.of(injection.mode());
    }

    /**
     * Returns the injection planned at the given boundary.
     *
     * @param event the boundary
     * @return the planned injection, or empty when the boundary proceeds unchanged
     */
    public Optional<Injection> injectionAt(FaultEvent event) {
        return Optional.ofNullable(injections.get(event));
    }

    /**
     * Returns the declared length of a partial operation.
     *
     * @return the partial length
     */
    public PartialLength partialLength() {
        return partialLength;
    }

    /**
     * Tells whether the plan injects nothing.
     *
     * @return {@code true} when no boundary is selected
     */
    public boolean isEmpty() {
        return injections.isEmpty();
    }

    private InjectionMode modeOf(FaultEvent event) {
        Injection current = injections.get(event);
        return current == null ? InjectionMode.BEFORE : current.mode();
    }

    private String fragmentOf(FaultEvent event) {
        Injection current = injections.get(event);
        return current == null ? null : current.artifactFragment();
    }

    private FaultPlan atOccurrence(FaultEvent event, Injection injection) {
        Map<FaultEvent, Injection> updated = new EnumMap<>(FaultEvent.class);
        updated.putAll(injections);
        updated.put(event, injection);
        return new FaultPlan(updated, partialLength);
    }
}
