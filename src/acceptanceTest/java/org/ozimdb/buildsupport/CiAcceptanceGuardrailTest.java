package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class CiAcceptanceGuardrailTest {

    @Test
    void pullRequestsRunTheCleanAcceptanceGateOnJava17() throws IOException {
        Path workflow = repositoryDirectory().resolve(".github/workflows/acceptance.yml");
        assertTrue(Files.isRegularFile(workflow), "Missing acceptance CI workflow: " + workflow);
        String content = Files.readString(workflow);

        assertTrue(content.contains("pull_request:"), "Acceptance CI must run for pull requests");
        assertTrue(content.contains("java-version: '17'"), "Acceptance CI must use Java 17");
        assertTrue(content.contains("gradle/actions/setup-gradle@"),
                "Acceptance CI must configure Gradle caching");
        assertTrue(content.contains("./gradlew clean acceptance"),
                "Acceptance CI must run the canonical clean acceptance gate");
    }

    @Test
    void windowsCiProvesTheDocumentedPostureOnTheSuitesThatNeedNoDurableOpen() throws IOException {
        Path workflow = repositoryDirectory().resolve(".github/workflows/acceptance.yml");
        String content = Files.readString(workflow);

        assertTrue(content.contains("windows-acceptance:"),
                "Acceptance CI must carry the Windows posture job");
        assertTrue(content.contains("runs-on: windows-latest"),
                "The Windows posture job must run on a real Windows host");
        assertTrue(content.contains(".\\gradlew.bat acceptanceTest"),
                "The Windows posture job must compile and run through the wrapper");
        // API, schema, query, crypto, and codec suites that need no strict durable open.
        for (String suite : List.of(
                "org.ozimdb.api.CoreDatabaseBuilderAcceptanceTest",
                "org.ozim.db.api.query.QueryConstructionAcceptanceTest",
                "org.ozim.db.api.schema.SchemaCatalogContractAcceptanceTest",
                "org.ozimdb.storage.ScalarValueVectorAcceptanceTest",
                "org.ozimdb.storage.SchemaDefinePayloadAcceptanceTest")) {
            assertTrue(content.contains(suite), "Windows CI must run " + suite);
        }
        // Suites (or methods) whose fixtures really open a database cannot run
        // on Windows: strict durable open is excluded there by design, so they
        // stay Linux proofs and must not be selected.
        assertFalse(content.contains("IntegrityExtensionAcceptanceTest"),
                "Windows CI must not select the durable-open integrity fixtures");
        assertFalse(content.contains("defaultsAreImmutableAndOpenPerformsNoIo"),
                "Windows CI must not select the builder test that calls open()");
        // Durable open/export/restore prove fail-fast on the real Windows host.
        assertTrue(content.contains(
                        "WindowsPreflightAcceptanceTest.windowsStrictOpenFailsWithDurabilityUnsupportedBeforeAnySideEffect"),
                "Windows CI must prove strict open fails before any side effect");
        assertTrue(content.contains(
                        "WindowsPreflightAcceptanceTest.thePlatformPreflightRunsBeforeTheProviderIsResolved"),
                "Windows CI must prove the platform preflight precedes provider resolution");
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
    }
}
