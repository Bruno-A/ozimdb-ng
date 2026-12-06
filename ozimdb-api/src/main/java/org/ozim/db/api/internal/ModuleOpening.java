package org.ozim.db.api.internal;

import java.util.Map;
import java.util.Set;
import org.ozim.db.api.config.ModuleOpeningPolicy;
import org.ozim.db.api.exception.ConfigurationException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.SchemaException;

/**
 * The API-mediated application of a module-opening policy.
 *
 * <p>An application declares the packages it exposes to OZimDB and names the
 * packages it wants opened. The API never asks the application to use JVM
 * opening flags. It validates that every declared package is already open to
 * {@code ozimdb.api} and then delegates {@code Module.addOpens} to the internal
 * schema module, which owns hydration and accessor normalization.</p>
 *
 * <p>Unnamed modules require no opening and are accepted as a no-op. A package
 * that is not open to {@code ozimdb.api}, whether the opening is missing or
 * aimed at another module, fails with {@link ErrorCode#MODULE_NOT_OPEN} and an
 * actionable {@code opens <package> to ozimdb.api} diagnostic.</p>
 *
 * <p>Module openings are JVM-global and irreversible. That limitation is
 * documented even though policy selection is per database.</p>
 *
 * <p>This type is not compatibility API. It is qualified-exported only to
 * {@code ozimdb.internal.engine}.</p>
 */
public final class ModuleOpening {

    private ModuleOpening() {
    }

    /**
     * Applies a module-opening policy through the resolved engine provider.
     *
     * @param policy the declared policy
     * @param provider the resolved engine provider
     * @throws SchemaException with {@link ErrorCode#MODULE_NOT_OPEN} when a
     *         declared package is not open to {@code ozimdb.api}
     * @throws ConfigurationException with {@link ErrorCode#INVALID_CONFIGURATION}
     *         when the resolved provider exposes no reflective target module
     */
    public static void apply(ModuleOpeningPolicy policy, EngineProvider provider) {
        Map<Module, Set<String>> openings = ApiInternals.openings(policy);
        if (openings.isEmpty()) {
            return;
        }

        Module target = reflectiveTarget(provider);
        if (target == null) {
            throw new ConfigurationException(
                    ErrorCode.INVALID_CONFIGURATION,
                    "open",
                    new ConfigurationException.Context(),
                    "The resolved OZimDB engine provider exposes no reflective target module, so the "
                            + "declared module-opening policy cannot be applied.",
                    null);
        }

        Module apiModule = ModuleOpening.class.getModule();
        for (Map.Entry<Module, Set<String>> opening : openings.entrySet()) {
            Module owner = opening.getKey();
            if (owner == null || !owner.isNamed()) {
                continue;
            }
            for (String packageName : opening.getValue()) {
                openToTarget(owner, packageName, target, apiModule);
            }
        }
    }

    private static void openToTarget(Module owner, String packageName, Module target, Module apiModule) {
        if (!isOpenTo(owner, packageName, apiModule)) {
            throw notOpen(owner, packageName);
        }
        try {
            owner.addOpens(packageName, target);
        } catch (IllegalCallerException | IllegalArgumentException exception) {
            throw notOpen(owner, packageName);
        }
    }

    private static boolean isOpenTo(Module owner, String packageName, Module apiModule) {
        try {
            return owner.isOpen(packageName, apiModule);
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private static SchemaException notOpen(Module owner, String packageName) {
        String ownerName = owner.getName();
        return new SchemaException(
                ErrorCode.MODULE_NOT_OPEN,
                "open",
                new SchemaException.Context(null, null, null, null, null, null, null, null, null, null, null,
                        null, null, null, null, null, owner, null, null, null, null, null),
                "The package " + packageName + " of module " + ownerName + " is not open to ozimdb.api. "
                        + "Declare opens " + packageName + " to ozimdb.api in that module.",
                null);
    }

    private static Module reflectiveTarget(EngineProvider provider) {
        if (provider instanceof ReflectiveTarget reflectiveTarget) {
            Module module = reflectiveTarget.reflectiveTargetModule();
            return module == null ? null : module;
        }
        return null;
    }
}
