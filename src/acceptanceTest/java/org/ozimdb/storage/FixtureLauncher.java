package org.ozimdb.storage;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.ozimdb.buildsupport.NamedModules;
import org.ozimdb.jpms.ModulePaths;
import org.ozimdb.jpms.ModularFixture;

/**
 * Compiles and runs one acceptance fixture scenario outside the test suite.
 *
 * <p>The fixture sources live inside the acceptance suite as inline text
 * blocks, so the only way to run one is through a JUnit run. This launcher
 * does the same work directly, which is what the
 * {@code runFixture} Gradle task drives: it compiles the inline sources
 * against the built jars and runs the scenario in a child JVM on the real
 * module path, exactly as the acceptance harness does.</p>
 *
 * <p>Usage: {@code FixtureLauncher <fixture> <workspace> [arguments...]}. The
 * workspace becomes the first argument of the fixture, so the fixture sees the
 * same argument shape it sees in a test. A fixture whose first argument is a
 * database directory instead receives {@code <workspace>/database}, which does
 * not exist yet: open creates the database directory, but its parent must
 * already exist, and an existing empty directory is not a valid database
 * directory.</p>
 */
public final class FixtureLauncher {

    /**
     * One runnable fixture.
     *
     * @param mainClass the fixture main class
     * @param sources the inline sources of the fixture
     * @param databaseDirectory whether the fixture's first argument is a database directory
     *        ({@code <workspace>/database}) rather than the workspace root itself
     */
    private record Fixture(
            String mainClass,
            java.util.function.Supplier<Map<String, String>> sources,
            boolean databaseDirectory) {

        private Fixture(
                String mainClass, java.util.function.Supplier<Map<String, String>> sources) {
            this(mainClass, sources, false);
        }
    }

    private static final Map<String, Fixture> FIXTURES = fixtures();

    private FixtureLauncher() {
    }

    /**
     * Compiles and runs one fixture scenario.
     *
     * @param args the fixture name, the workspace directory, and the fixture arguments
     * @throws Exception when the fixture cannot be compiled or run
     */
    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            throw new IllegalArgumentException(
                    "Usage: FixtureLauncher <fixture> <workspace> [arguments...]");
        }
        String name = args[0];
        Fixture fixture = FIXTURES.get(name);
        if (fixture == null) {
            throw new IllegalArgumentException("Unknown fixture " + name + "; known: " + FIXTURES.keySet());
        }
        Path workspace = Path.of(args[1]);
        Files.createDirectories(workspace);
        Path classes = ModularFixture.compileClasses(
                workspace.resolve("fixture"), name, fixture.sources().get(), NamedModules.allArtifacts());

        List<String> command = new ArrayList<>();
        command.add(javaExecutable());
        command.add("--module-path");
        command.add(ModulePaths.join(NamedModules.allArtifacts()));
        command.add("--add-modules");
        command.add("ALL-MODULE-PATH");
        command.add("--class-path");
        command.add(classes.toString());
        command.add(fixture.mainClass());
        command.add(fixture.databaseDirectory()
                ? workspace.resolve("database").toString()
                : workspace.toString());
        command.addAll(Arrays.asList(args).subList(2, args.length));

        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8);
        int exitCode = process.waitFor();
        System.out.print(output);
        if (exitCode != 0) {
            throw new IllegalStateException("The " + name + " fixture failed with exit code " + exitCode);
        }
    }

    private static Map<String, Fixture> fixtures() {
        Map<String, Fixture> fixtures = new LinkedHashMap<>();
        fixtures.put("checkpoint", new Fixture(
                CheckpointFixture.MAIN, CheckpointFixtureSources::sources, true));
        fixtures.put("creation", new Fixture(
                CreationFixture.MAIN, CreationFixtureSources::sources, true));
        fixtures.put("crash", new Fixture(
                CrashMatrixFixture.MAIN, CrashMatrixFixtureSources::sources));
        fixtures.put("lease", new Fixture(
                LeaseFixture.MAIN, LeaseFixtureSources::sources, true));
        fixtures.put("recovery", new Fixture(
                RecoveryFixture.MAIN, RecoveryFixtureSources::sources, true));
        fixtures.put("swmr", new Fixture(
                SwmrFixture.MAIN, SwmrFixtureSources::sources, true));
        fixtures.put("tracer", new Fixture(
                TracerFixture.MAIN, TracerFixtureSources::sources, true));
        fixtures.put("graphschema", new Fixture(
                GraphSchemaFixture.MAIN, GraphSchemaFixtureSources::sources, true));
        fixtures.put("hydration", new Fixture(
                HydrationFixture.MAIN, HydrationFixtureSources::sources, true));
        fixtures.put("graphintegrity", new Fixture(
                GraphIntegrityFixture.MAIN, GraphIntegrityFixtureSources::sources, true));
        fixtures.put("omissionfidelity", new Fixture(
                OmissionFidelityFixture.MAIN, OmissionFidelityFixtureSources::sources, true));
        return Map.copyOf(fixtures);
    }

    private static String javaExecutable() {
        String configured = System.getProperty("ozimdb.javaExecutable");
        if (configured != null && !configured.isBlank()) {
            return configured;
        }
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }
}
