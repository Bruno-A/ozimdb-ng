package org.ozim.db.api.internal;

import java.nio.file.Path;
import java.util.Locale;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.config.DurabilityUnsupportedReason;
import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.ErrorCode;

/**
 * The static platform preflight that runs before any filesystem side effect.
 *
 * <p>Java 17 has no portable way to synchronize a directory entry on Windows,
 * so the strict local durability profile is unavailable there. The preflight
 * fails closed before the database directory is created, before the Directory
 * Lease is acquired, before any durability capability probe runs, and before
 * any authoritative artifact is written. OZimDB never requests elevation and
 * never uses a volume-wide flush as a workaround.</p>
 *
 * <p>This type is not compatibility API. It is qualified-exported only to
 * {@code ozimdb.internal.engine}.</p>
 */
public final class PlatformPreflight {

    private PlatformPreflight() {
    }

    /**
     * Fails when the active durability profile cannot be honored on this platform.
     *
     * @param profile the active durability profile
     * @param directory the database directory reported in failure context
     * @throws DurabilityException with {@link ErrorCode#DURABILITY_UNSUPPORTED}
     *         when the platform cannot provide the required durability
     */
    public static void requireSupportedPlatform(DurabilityProfile profile, Path directory) {
        String osName = System.getProperty("os.name");
        if (!isWindows(osName)) {
            return;
        }
        throw new DurabilityException(
                ErrorCode.DURABILITY_UNSUPPORTED,
                "open",
                new DurabilityException.Context(
                        profile,
                        directory,
                        osName,
                        DurabilityUnsupportedReason.WINDOWS_DIRECTORY_SYNC_UNAVAILABLE),
                "The strict local durability profile is unavailable on " + osName
                        + " because Java 17 cannot synchronize a directory entry there.",
                null);
    }

    private static boolean isWindows(String osName) {
        return osName != null && osName.toLowerCase(Locale.ROOT).startsWith("windows");
    }
}
