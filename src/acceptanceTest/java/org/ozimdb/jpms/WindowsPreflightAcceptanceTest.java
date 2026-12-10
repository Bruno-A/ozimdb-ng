package org.ozimdb.jpms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.ozimdb.buildsupport.NamedModules;
import org.junit.jupiter.api.io.TempDir;

/**
 * Proves that the Windows strict-open preflight fails closed.
 *
 * <p>Windows has no portable directory synchronization in Java 17, so the
 * strict local durability profile is unavailable there. The failure must happen
 * before the database directory is created, before the Directory Lease is
 * acquired, before any durability capability probe runs, and before any
 * authoritative artifact is written.</p>
 *
 * <p>The platform is simulated by overriding the operating-system name of a
 * child JVM. The file system stays the real one, so the absence of side
 * effects remains a meaningful assertion.</p>
 */
class WindowsPreflightAcceptanceTest {

    private static final String APPLICATION_MODULE = "ozimdb.test.application";
    private static final String APPLICATION_CLASS = "org.ozimdb.test.application.Application";

    @TempDir
    Path workspace;

    @Test
    void windowsStrictOpenFailsWithDurabilityUnsupportedBeforeAnySideEffect()
            throws IOException, InterruptedException {
        Path application = compileApplication(true);

        Path parent = Files.createDirectory(workspace.resolve("database-parent"));
        Path directory = parent.resolve("database");
        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        modulePath.add(application);

        ModulePathProcess.Result result = ModulePathProcess.run(
                modulePath,
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(directory.toString()),
                List.of("-Dos.name=Windows 11"));

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("durability", result.property("outcome"), result.output());
        assertEquals("DURABILITY_UNSUPPORTED", result.property("code"), result.output());
        assertEquals("Windows 11", result.property("context.osName"), result.output());
        assertEquals("WINDOWS_DIRECTORY_SYNC_UNAVAILABLE", result.property("context.reason"), result.output());
        assertEquals("strictLocal", result.property("context.profile"), result.output());
        assertEquals(directory.toString(), result.property("context.path"), result.output());

        assertFalse(Files.exists(directory),
                "the platform preflight must run before the database directory is created");
        assertEquals("0", result.property("parent.entries"),
                "the platform preflight must run before any file is written: " + result.output());
    }

    @Test
    void thePlatformPreflightRunsBeforeTheProviderIsResolved()
            throws IOException, InterruptedException {
        Path application = compileApplication(false);

        Path parent = Files.createDirectory(workspace.resolve("database-parent"));
        Path directory = parent.resolve("database");
        ModulePathProcess.Result result = ModulePathProcess.run(
                List.of(NamedModules.artifact("ozimdb-api"), application),
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(directory.toString()),
                List.of("-Dos.name=Windows 11"));

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("durability", result.property("outcome"),
                "the platform preflight must precede the provider resolution: " + result.output());
        assertEquals("DURABILITY_UNSUPPORTED", result.property("code"), result.output());
        assertFalse(Files.exists(directory), "no database directory may be created");
    }

    @Test
    void theSupportedPlatformPassesThePreflight() throws IOException, InterruptedException {
        Path application = compileApplication(true);

        Path directory = workspace.resolve("database");
        List<Path> modulePath = new ArrayList<>(NamedModules.allArtifacts());
        modulePath.add(application);

        ModulePathProcess.Result result = ModulePathProcess.run(
                modulePath,
                List.of(),
                APPLICATION_MODULE,
                APPLICATION_CLASS,
                List.of(directory.toString()),
                List.of("-Dos.name=Linux"));

        assertEquals(0, result.exitCode(), result.output());
        assertEquals("true", result.property("scenario.ok"), result.output());
        assertEquals("opened", result.property("outcome"),
                "the supported platform must reach the engine provider: " + result.output());
        assertTrue(Files.isDirectory(directory), "the supported platform creates the database directory");
    }

    private Path compileApplication(boolean aggregate) throws IOException {
        return ModularFixture.compile(workspace, APPLICATION_MODULE,
                Map.of(
                        "module-info.java", FixtureSources.applicationModuleInfo(aggregate),
                        "org/ozimdb/test/application/Application.java", FixtureSources.applicationClass()),
                NamedModules.allArtifacts());
    }
}
