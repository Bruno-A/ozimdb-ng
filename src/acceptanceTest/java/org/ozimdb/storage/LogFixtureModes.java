package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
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

    /** The three Integrity Modes the Durable Core gate requires. */
    private static final List<IntegrityMode> MODES =
            List.of(IntegrityMode.NONE, IntegrityMode.HASH_CHAIN, IntegrityMode.SIGNED_HASH_CHAIN);

    /** The Key ID the fixture key carries. */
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
        for (IntegrityMode mode : MODES) {
            results.put(mode, LogFixtureModule.run(scenario, root.resolve(mode.name()), mode));
        }
        return results;
    }

    /**
     * Checks one outcome in every Integrity Mode.
     *
     * @param results the captured output of every mode
     * @param check the assertion of one mode
     */
    static void each(Map<IntegrityMode, ModulePathProcess.Result> results, ModeCheck check) {
        results.forEach(check::check);
    }

    /**
     * Checks one outcome in the two chained Integrity Modes.
     *
     * <p>{@code NONE} carries no chain at all, so a chain assertion does not
     * apply to it; this helper runs the check in the modes where the chain
     * exists instead of skipping a mode inside the check.</p>
     *
     * @param results the captured output of every mode
     * @param check the assertion of one chained mode
     */
    static void eachChained(Map<IntegrityMode, ModulePathProcess.Result> results, ModeCheck check) {
        results.forEach((mode, result) -> {
            if (mode != IntegrityMode.NONE) {
                check.check(mode, result);
            }
        });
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
                "The commit carries the extension length its mode requires in " + mode);
        assertEquals(56 + expected, payload.length,
                "The commit payload ends with the extension bytes in " + mode);
    }

    /**
     * The assertion of one Integrity Mode.
     *
     * @param mode the integrity mode under test
     * @param result the captured fixture output
     */
    @FunctionalInterface
    interface ModeCheck {

        /**
         * Checks the outcome of one mode.
         *
         * @param mode the integrity mode under test
         * @param result the captured fixture output
         */
        void check(IntegrityMode mode, ModulePathProcess.Result result);
    }
}
