package org.ozim.db.internal.storage.seam;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The narrow seam-decoration registry the deterministic fault driver uses.
 *
 * <p>ADR 0014 authorises exactly one test-side injection point for the seam the
 * engine builds. It lives next to the seam contract because both real consumers
 * of this package, the engine and the decorating fault driver, already read it;
 * the decorator vocabulary itself still lives in {@code ozimdb.test.support}, so
 * no production module ever reads a test type.</p>
 *
 * <p>The registry is process-global. A test installs a decorator before an open
 * and clears it afterwards; a second install before the clear fails loudly so
 * two tests can never share one decorator by accident. With no installed
 * decorator the engine uses the plain local seam.</p>
 */
public final class DurableStorageInjection {

    /**
     * Decorates the seam instance the engine builds.
     */
    @FunctionalInterface
    public interface Decorator {

        /**
         * Returns the seam the engine must use.
         *
         * @param seam the plain local seam
         * @return the decorated seam
         */
        DurableStorage decorate(DurableStorage seam);
    }

    private static final AtomicReference<Decorator> DECORATOR = new AtomicReference<>();

    private DurableStorageInjection() {
    }

    /**
     * Installs the decorator of the next engine open.
     *
     * @param decorator the decorator
     * @throws IllegalArgumentException when the decorator is null
     * @throws IllegalStateException when a decorator is already installed
     */
    public static void install(Decorator decorator) {
        Objects.requireNonNull(decorator, "A seam decorator is required");
        if (!DECORATOR.compareAndSet(null, decorator)) {
            throw new IllegalStateException("A durable-storage decorator is already installed");
        }
    }

    /**
     * Clears the installed decorator.
     *
     * @throws IllegalStateException when no decorator is installed
     */
    public static void clear() {
        if (DECORATOR.getAndSet(null) == null) {
            throw new IllegalStateException("No durable-storage decorator is installed");
        }
    }

    /**
     * Tells whether a decorator is installed.
     *
     * @return {@code true} while a decorator is installed
     */
    public static boolean isInstalled() {
        return DECORATOR.get() != null;
    }

    /**
     * Decorates the seam instance one engine open must use.
     *
     * @param seam the plain local seam
     * @return the plain seam, or its decorated form
     * @throws IllegalArgumentException when the seam is null
     * @throws IllegalStateException when the installed decorator returns null
     */
    public static DurableStorage decorate(DurableStorage seam) {
        Objects.requireNonNull(seam, "A seam is required");
        Decorator decorator = DECORATOR.get();
        if (decorator == null) {
            return seam;
        }
        DurableStorage decorated = decorator.decorate(seam);
        if (decorated == null) {
            throw new IllegalStateException("The installed seam decorator returned null");
        }
        return decorated;
    }
}
