package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", "."));
    }
}
