package org.ozimdb.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs one mutation-log fixture scenario in every Integrity Mode.
 *
 * <p>The fixture takes the Integrity Mode under test, so one scenario proves the
 * same outcome in {@code NONE}, {@code HASH_CHAIN}, and
 * {@code SIGNED_HASH_CHAIN}. The mode is the third fixture argument, and every
 * mode runs in its own scratch directory.</p>
 */
final class LogFixtureModes {

    private LogFixtureModes() {
    }

    /**
     * Runs one scenario in every Integrity Mode.
     *
     * @param scenario the scenario name
     * @param root the scratch root, one directory per mode
     * @return the captured output of every mode
     * @throws IOException if the child process cannot start
     * @throws InterruptedException if the child process is interrupted
     */
    static Map<IntegrityMode, ModulePathProcess.Result> run(String scenario, Path root)
            throws IOException, InterruptedException {
        Map<IntegrityMode, ModulePathProcess.Result> results = new EnumMap<>(IntegrityMode.class);
        for (IntegrityMode mode : IntegrityModes.ALL) {
            results.put(mode, LogFixtureModule.run(scenario, root.resolve(mode.name()), mode));
        }
        return results;
    }
}
