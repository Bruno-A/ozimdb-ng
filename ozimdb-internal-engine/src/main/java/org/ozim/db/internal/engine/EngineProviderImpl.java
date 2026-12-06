package org.ozim.db.internal.engine;

import org.ozim.db.api.Database;
import org.ozim.db.api.DatabaseBuilder;
import org.ozim.db.api.internal.EngineProvider;
import org.ozim.db.api.internal.ReflectiveTarget;
import org.ozim.db.internal.schema.accessor.PackageMarker;

/**
 * The single engine provider of OZimDB.
 *
 * <p>The API resolves this provider through its only service bootstrap. The
 * provider performs the engine-owned static preflight on the resolved
 * configuration and hands the durable work to the storage engine.</p>
 */
public final class EngineProviderImpl implements EngineProvider, ReflectiveTarget {

    @Override
    public Database create(DatabaseBuilder builder) {
        EngineConfiguration configuration = EngineConfiguration.from(builder);
        throw new UnsupportedOperationException(
                "The OZimDB engine resolved the configuration for directory " + configuration.directory()
                        + " with durability profile " + configuration.durabilityProfile()
                        + " and integrity mode " + configuration.integrityMode()
                        + ", but durable database creation is implemented by the Durable Core milestone.");
    }

    @Override
    public Module reflectiveTargetModule() {
        return PackageMarker.class.getModule();
    }
}
