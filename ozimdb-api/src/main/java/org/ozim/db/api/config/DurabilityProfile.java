package org.ozim.db.api.config;

/**
 * The durable namespace publication profile supported by OZimDB.
 *
 * <p>The MVP exposes only {@link #strictLocal()} and has no public constructor.</p>
 */
public final class DurabilityProfile {
    private static final DurabilityProfile STRICT_LOCAL = new DurabilityProfile();

    private DurabilityProfile() {
    }

    /**
     * Returns the strict local-directory durability profile.
     *
     * @return the singleton strict local profile
     */
    public static DurabilityProfile strictLocal() {
        return STRICT_LOCAL;
    }

    @Override
    public String toString() {
        return "strictLocal";
    }
}
