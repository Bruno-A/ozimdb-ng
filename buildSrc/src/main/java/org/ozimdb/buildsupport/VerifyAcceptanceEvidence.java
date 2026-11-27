package org.ozimdb.buildsupport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.TaskAction;

/** Verifies that the acceptance evidence package is present and machine-readable. */
public abstract class VerifyAcceptanceEvidence extends DefaultTask {

    @InputFile
    public abstract RegularFileProperty getEnvironmentManifest();

    @InputFile
    public abstract RegularFileProperty getBuildModel();

    @InputFile
    public abstract RegularFileProperty getBenchmarkEvidence();

    @InputFile
    public abstract RegularFileProperty getBenchmarkResults();

    @InputFile
    public abstract RegularFileProperty getBenchmarkRawOutput();

    @InputDirectory
    public abstract DirectoryProperty getTestResultsDirectory();

    @TaskAction
    public void verifyEvidence() throws IOException {
        requireNonEmptyJson(getEnvironmentManifest().get().getAsFile().toPath());
        requireNonEmptyJson(getBuildModel().get().getAsFile().toPath());
        requireNonEmptyJson(getBenchmarkEvidence().get().getAsFile().toPath());
        requireNonEmptyJson(getBenchmarkResults().get().getAsFile().toPath());
        requireNonEmptyFile(getBenchmarkRawOutput().get().getAsFile().toPath(), "JMH raw output");

        long xmlReports;
        try (var files = Files.walk(getTestResultsDirectory().get().getAsFile().toPath())) {
            xmlReports = files
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".xml"))
                    .count();
        }
        if (xmlReports == 0) {
            throw new GradleException("Acceptance evidence contains no JUnit XML reports");
        }
    }

    private static void requireNonEmptyJson(java.nio.file.Path path) throws IOException {
        requireNonEmptyFile(path, "JSON evidence");
        String content = Files.readString(path, StandardCharsets.UTF_8).trim();
        if (!(content.startsWith("{") || content.startsWith("["))) {
            throw new GradleException("Acceptance evidence is not JSON: " + path);
        }
    }

    private static void requireNonEmptyFile(java.nio.file.Path path, String description) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path) == 0) {
            throw new GradleException("Missing or empty " + description + ": " + path);
        }
    }
}
