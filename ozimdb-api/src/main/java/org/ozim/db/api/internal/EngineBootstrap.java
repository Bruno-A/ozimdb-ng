package org.ozim.db.api.internal;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.ErrorCode;

/**
 * Resolves the single engine provider that backs every database open.
 *
 * <p>This is the one and only service bootstrap in OZimDB. The provider is
 * located with an explicit {@link ServiceLoader} lookup made from
 * {@code ozimdb.api}, which declares {@code uses} for the service. Exactly one
 * provider must be resolvable: zero or several providers fail with
 * {@link ErrorCode#INVALID_CONFIGURATION} and an actionable message.</p>
 *
 * <p>This type is not compatibility API. It is qualified-exported only to
 * {@code ozimdb.internal.engine}.</p>
 */
public final class EngineBootstrap {

    private EngineBootstrap() {
    }

    /**
     * Resolves exactly one engine provider.
     *
     * @param directory the database directory reported in failure context
     * @return the single resolvable provider
     * @throws ConfigurationException with {@link ErrorCode#INVALID_CONFIGURATION}
     *         when no provider or several providers are resolvable
     */
    public static EngineProvider requireExactlyOne(Path directory) {
        List<EngineProvider> providers = loadProviders(directory);
        if (providers.size() == 1) {
            return providers.get(0);
        }
        if (providers.isEmpty()) {
            throw invalidConfiguration(directory,
                    "No OZimDB engine provider is resolvable. A consumer must require the ozimdb aggregate "
                            + "module so that exactly one engine provider is available.");
        }
        throw invalidConfiguration(directory,
                "Several OZimDB engine providers are resolvable (" + describe(providers)
                        + "). Exactly one engine provider is required.");
    }

    private static List<EngineProvider> loadProviders(Path directory) {
        List<EngineProvider> providers = new ArrayList<>();
        try {
            for (EngineProvider provider : ServiceLoader.load(
                    EngineProvider.class, EngineProvider.class.getClassLoader())) {
                if (provider != null) {
                    providers.add(provider);
                }
            }
        } catch (ServiceConfigurationError error) {
            throw invalidConfiguration(directory, "The OZimDB engine provider could not be loaded.", error);
        }
        return providers;
    }

    private static String describe(List<EngineProvider> providers) {
        List<String> names = new ArrayList<>(providers.size());
        for (EngineProvider provider : providers) {
            names.add(provider.getClass().getName());
        }
        names.sort(String::compareTo);
        return String.join(", ", names);
    }

    private static ConfigurationException invalidConfiguration(Path directory, String message) {
        return invalidConfiguration(directory, message, null);
    }

    private static ConfigurationException invalidConfiguration(
            Path directory, String message, Throwable cause) {
        return new ConfigurationException(
                ErrorCode.INVALID_CONFIGURATION,
                "open",
                new ConfigurationException.Context(directory, null, null),
                message,
                cause);
    }
}
