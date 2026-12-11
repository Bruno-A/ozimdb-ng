package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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
 *
 * <p>This class also owns the commit-extension layout the Integrity Format
 * contract fixes for each mode, because the extension is the mutation log's own
 * record of the mode.</p>
 */
final class LogFixtureModes {

    /** The Key ID the mutation-log fixture key carries. */
    static final String KEY_ID = "test-key-1";

    /** The UTF-8 byte length of the fixture Key ID. */
    static final int KEY_ID_LENGTH = KEY_ID.getBytes(StandardCharsets.UTF_8).length;

    /** The exact chained-mode commit-extension length. */
    static final int CHAINED_EXTENSION_LENGTH = 70;

    /** The exact signed-mode commit-extension length excluding the Key ID bytes. */
    static final int SIGNED_EXTENSION_LENGTH = 178;

    /** The exact signature-envelope length excluding the Key ID bytes. */
    static final int ENVELOPE_LENGTH = 108;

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
            throws Exception {
        return IntegrityModes.runAll(mode ->
                LogFixtureModule.run(scenario, root.resolve(mode.name()), mode));
    }

    /**
     * Returns the exact commit-extension length the Integrity Format contract
     * fixes for one mode.
     *
     * @param mode the integrity mode under test
     * @return the extension length in bytes
     */
    static int expectedExtensionLength(IntegrityMode mode) {
        return switch (mode) {
            case NONE -> 0;
            case HASH_CHAIN -> CHAINED_EXTENSION_LENGTH;
            case SIGNED_HASH_CHAIN -> SIGNED_EXTENSION_LENGTH + KEY_ID_LENGTH;
        };
    }

    /**
     * Asserts that one committed transaction carries the extension its mode
     * requires.
     *
     * @param mode the integrity mode under test
     * @param transaction the committed transaction
     */
    static void assertModeExtension(IntegrityMode mode, SegmentView.Transaction transaction) {
        byte[] payload = transaction.terminal().payload();
        int expected = expectedExtensionLength(mode);
        assertEquals(expected, (int) LogBytes.u32(payload, 52),
                "The commit carries the extension length its mode requires");
        assertEquals(56 + expected, payload.length,
                "The commit payload ends with the extension bytes");
    }
}
