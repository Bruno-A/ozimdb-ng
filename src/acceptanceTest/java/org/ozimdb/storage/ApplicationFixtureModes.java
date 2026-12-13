package org.ozimdb.storage;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs one class-path application fixture scenario in every Integrity Mode.
 *
 * <p>The application fixtures read the integrity mode from their options, so
 * one scenario proves the same outcome in {@code NONE}, {@code HASH_CHAIN}, and
 * {@code SIGNED_HASH_CHAIN}. Every mode gets its own directory, because a
 * database created in one mode is not a database the next mode may open.</p>
 */
final class ApplicationFixtureModes {

    private ApplicationFixtureModes() {
    }

    /**
     * Runs one scenario in one Integrity Mode.
     *
     * @param workspace the workspace the fixture compiles into
     * @param root the directory root, one directory per mode
     * @param mode the integrity mode under test
     * @param runner the fixture runner of one scenario
     * @param options the scenario options every mode shares
     * @return the captured fixture output
     */
    static ModulePathProcess.Result run(
            Path workspace,
            Path root,
            IntegrityMode mode,
            FixtureRunner runner,
            String... options) {
        Path directory = root.resolve(mode.name());
        try {
            Files.createDirectories(directory);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        return invoke(workspace, directory, mode, runner, options);
    }

    /**
     * Runs one scenario in one Integrity Mode and creates no directory.
     *
     * <p>A case that proves a missing directory stays missing must not have
     * its directory created.</p>
     *
     * @param workspace the workspace the fixture compiles into
     * @param root the directory root, one directory per mode
     * @param mode the integrity mode under test
     * @param runner the fixture runner of one scenario
     * @param options the scenario options every mode shares
     * @return the captured fixture output
     */
    static ModulePathProcess.Result runWithoutDirectory(
            Path workspace,
            Path root,
            IntegrityMode mode,
            FixtureRunner runner,
            String... options) {
        return invoke(workspace, root.resolve(mode.name()), mode, runner, options);
    }

    private static ModulePathProcess.Result invoke(
            Path workspace,
            Path directory,
            IntegrityMode mode,
            FixtureRunner runner,
            String... options) {
        List<String> arguments = new ArrayList<>(List.of(options));
        arguments.add("mode=" + mode.name());
        ModulePathProcess.Result result = runner.run(workspace, directory, arguments.toArray(new String[0]));
        org.junit.jupiter.api.Assertions.assertEquals(
                mode.name(),
                result.property("mode.name"),
                "The fixture must echo the integrity mode it actually ran (mode=" + mode.name() + ")");
        return result;
    }

    /**
     * Runs one scenario in every Integrity Mode.
     *
     * @param workspace the workspace the fixture compiles into
     * @param root the directory root, one directory per mode
     * @param runner the fixture runner of one scenario
     * @param options the scenario options every mode shares
     * @return the captured output of every mode
     */
    static Map<IntegrityMode, ModulePathProcess.Result> runAll(
            Path workspace,
            Path root,
            FixtureRunner runner,
            String... options) {
        try {
            return IntegrityModes.runAll(mode -> run(workspace, root, mode, runner, options));
        } catch (RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IllegalStateException("The fixture could not run in every Integrity Mode", failure);
        }
    }

    /**
     * The runner of one class-path application fixture scenario.
     */
    @FunctionalInterface
    interface FixtureRunner {

        /**
         * Runs the scenario in one directory.
         *
         * @param workspace the workspace the fixture compiles into
         * @param directory the directory of this mode
         * @param options the scenario options, including the integrity mode
         * @return the captured fixture output
         */
        ModulePathProcess.Result run(Path workspace, Path directory, String... options);
    }
}
