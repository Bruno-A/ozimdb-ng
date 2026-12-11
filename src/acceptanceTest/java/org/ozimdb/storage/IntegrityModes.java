package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * The Integrity Modes and the evidence each of them requires.
 *
 * <p>The Durable Core gate wants every applicable row proven in all three
 * modes, so a suite runs its fixture in each of them and asserts the same
 * outcome. This class owns the vocabulary: the three modes, the loop over
 * them, and the commit-extension layout the Integrity Format contract fixes
 * for each mode.</p>
 */
final class IntegrityModes {

    /** The three Integrity Modes the Durable Core gate requires. */
    static final List<IntegrityMode> ALL =
            List.of(IntegrityMode.NONE, IntegrityMode.HASH_CHAIN, IntegrityMode.SIGNED_HASH_CHAIN);

    /** The Key ID the mutation-log fixture key carries. */
    static final String KEY_ID = "test-key-1";

    /** The UTF-8 byte length of the fixture Key ID. */
    static final int KEY_ID_LENGTH = KEY_ID.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;

    /** The exact chained-mode commit-extension length. */
    static final int CHAINED_EXTENSION_LENGTH = 70;

    /** The exact signed-mode commit-extension length excluding the Key ID bytes. */
    static final int SIGNED_EXTENSION_LENGTH = 178;

    /** The exact signature-envelope length excluding the Key ID bytes. */
    static final int ENVELOPE_LENGTH = 108;

    private IntegrityModes() {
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
     * Checks one outcome in every Integrity Mode.
     *
     * <p>A failure names the mode it happened in, so a suite that runs its
     * cases in three modes still reports which one broke.</p>
     *
     * @param results the captured output of every mode
     * @param check the assertion of one mode
     */
    static void each(Map<IntegrityMode, ModulePathProcess.Result> results, ModeCheck check) {
        results.forEach((mode, result) -> check(mode, result, check));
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
                check(mode, result, check);
            }
        });
    }

    /**
     * Checks one outcome in the signed Integrity Mode.
     *
     * <p>A signature exists only in {@code SIGNED_HASH_CHAIN}, so a signature
     * assertion does not apply to the other two modes.</p>
     *
     * @param results the captured output of every mode
     * @param check the assertion of the signed mode
     */
    static void eachSigned(Map<IntegrityMode, ModulePathProcess.Result> results, ModeCheck check) {
        results.forEach((mode, result) -> {
            if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                check(mode, result, check);
            }
        });
    }

    private static void check(
            IntegrityMode mode, ModulePathProcess.Result result, ModeCheck check) {
        try {
            check.check(mode, result);
        } catch (AssertionError failure) {
            throw new AssertionError("In " + mode + ": " + failure.getMessage(), failure);
        }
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
