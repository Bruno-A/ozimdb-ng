package org.ozimdb.storage;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * The three Integrity Modes and the loop that runs a fixture in each of them.
 *
 * <p>The Durable Core gate wants every applicable row proven in all three
 * modes, so a suite runs its fixture in each of them and asserts the same
 * outcome. This class owns the vocabulary: the modes, the loop over them, and
 * the checks that scope an assertion to the modes it applies to. A failure
 * names the mode it happened in, so a suite that runs its cases in three modes
 * still reports which one broke.</p>
 */
final class IntegrityModes {

    /** The three Integrity Modes the Durable Core gate requires. */
    static final List<IntegrityMode> ALL =
            List.of(IntegrityMode.NONE, IntegrityMode.HASH_CHAIN, IntegrityMode.SIGNED_HASH_CHAIN);

    private IntegrityModes() {
    }

    /**
     * Runs one thing in every Integrity Mode.
     *
     * @param runner the work of one mode
     * @param <T> the result of one mode
     * @return the result of every mode
     * @throws Exception when the work of one mode fails
     */
    static <T> Map<IntegrityMode, T> runAll(ModeRunner<T> runner) throws Exception {
        Map<IntegrityMode, T> results = new EnumMap<>(IntegrityMode.class);
        for (IntegrityMode mode : ALL) {
            results.put(mode, runner.run(mode));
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
     * The work of one Integrity Mode.
     *
     * @param <T> the result of one mode
     */
    @FunctionalInterface
    interface ModeRunner<T> {

        /**
         * Runs the work of one mode.
         *
         * @param mode the integrity mode under test
         * @return the result of the mode
         * @throws Exception when the work fails
         */
        T run(IntegrityMode mode) throws Exception;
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
