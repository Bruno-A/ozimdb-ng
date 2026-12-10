package org.ozimdb.buildsupport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.TaskAction;

/** Verifies that the acceptance evidence package is present and machine-readable. */
public abstract class VerifyAcceptanceEvidence extends DefaultTask {

    public VerifyAcceptanceEvidence() {
        BuildSupportTools.ensureLoaded();
    }

    @InputFile
    public abstract RegularFileProperty getEnvironmentManifest();

    @InputFile
    public abstract RegularFileProperty getBuildModel();

    @InputFile
    public abstract RegularFileProperty getApiManifest();

    @InputFile
    public abstract RegularFileProperty getModuleManifest();

    @InputFile
    public abstract RegularFileProperty getApiCompatibility();

    @InputFile
    public abstract RegularFileProperty getBenchmarkEvidence();

    @InputFile
    public abstract RegularFileProperty getBenchmarkResults();

    @InputFile
    public abstract RegularFileProperty getBenchmarkRawOutput();

    @InputFile
    public abstract RegularFileProperty getCrashMatrixLedger();

    @InputDirectory
    public abstract DirectoryProperty getTestResultsDirectory();

    @TaskAction
    public void verifyEvidence() throws IOException {
        requireNonEmptyJson(getEnvironmentManifest().get().getAsFile().toPath());
        requireNonEmptyJson(getBuildModel().get().getAsFile().toPath());
        requireNonEmptyJson(getApiManifest().get().getAsFile().toPath());
        requireNonEmptyJson(getModuleManifest().get().getAsFile().toPath());
        requireCompatibleApiReport(getApiCompatibility().get().getAsFile().toPath());
        requireNonEmptyJson(getBenchmarkEvidence().get().getAsFile().toPath());
        requireNonEmptyJson(getBenchmarkResults().get().getAsFile().toPath());
        requireNonEmptyFile(getBenchmarkRawOutput().get().getAsFile().toPath(), "JMH raw output");
        requireCompleteCrashMatrix(getCrashMatrixLedger().get().getAsFile().toPath());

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

    private static void requireCompatibleApiReport(java.nio.file.Path path) throws IOException {
        requireNonEmptyFile(path, "API compatibility evidence");
        try {
            Map<String, Object> report = JsonSupport.readObject(path);
            if (!"compatible".equals(JsonSupport.string(report.get("status"), "API compatibility status"))) {
                throw new GradleException("API compatibility evidence is not compatible: " + path);
            }
        } catch (IllegalArgumentException exception) {
            throw new GradleException("Invalid API compatibility evidence: " + path, exception);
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

    private static void requireCompleteCrashMatrix(java.nio.file.Path path) throws IOException {
        requireNonEmptyFile(path, "crash coverage ledger");
        Map<String, Object> ledger = JsonSupport.readObject(path);
        if (!"executed".equals(ledger.get("status"))) {
            throw new GradleException("The crash coverage ledger did not execute every cell: " + path);
        }
        List<String> modes = JsonSupport.stringList(ledger.get("integrityModes"), "integrity modes");
        if (modes.size() != 3) {
            throw new GradleException("The crash coverage ledger must name the three Integrity Modes: " + path);
        }
        List<Map<String, Object>> rows = JsonSupport.objectList(ledger.get("rows"), "crash matrix rows");
        if (rows.isEmpty()) {
            throw new GradleException("The crash coverage ledger retains no crash-matrix row: " + path);
        }
        int cases = 0;
        for (Map<String, Object> row : rows) {
            List<Map<String, Object>> rowCases = JsonSupport.objectList(row.get("cases"), "row cases");
            if (rowCases.isEmpty()) {
                throw new GradleException("A crash-matrix row retains no case: " + path);
            }
            for (Map<String, Object> rowCase : rowCases) {
                cases++;
                List<String> executed = JsonSupport.stringList(rowCase.get("modes"), "case modes");
                if (executed.size() != modes.size() || !executed.containsAll(modes)) {
                    throw new GradleException("The crash-matrix case " + rowCase.get("case")
                            + " did not run in every Integrity Mode: " + path);
                }
            }
        }
        List<Map<String, Object>> cells = JsonSupport.objectList(ledger.get("cells"), "crash matrix cells");
        if (cells.size() != cases * modes.size()) {
            throw new GradleException("The crash coverage ledger holds " + cells.size()
                    + " cells for " + cases + " cases and " + modes.size()
                    + " Integrity Modes; every case must run in every mode: " + path);
        }
        for (Map<String, Object> cell : cells) {
            if (cell.get("row") == null || cell.get("case") == null || cell.get("integrityMode") == null) {
                throw new GradleException("The crash coverage ledger holds a cell without a row, case, or mode: "
                        + path);
            }
        }
    }
}
