package org.ozim.db.internal.engine;

import java.nio.file.Path;
import org.ozim.db.api.Database;
import org.ozim.db.api.DatabaseBuilder;
import org.ozim.db.api.history.OfflineHistory;
import org.ozim.db.api.history.OfflineOptions;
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
        return DatabaseOpen.open(EngineConfiguration.from(builder));
    }

    @Override
    public OfflineHistory openOffline(Path source, OfflineOptions options) {
        return EngineOfflineHistory.open(source, options, this);
    }

    @Override
    public Module reflectiveTargetModule() {
        return PackageMarker.class.getModule();
    }
}
