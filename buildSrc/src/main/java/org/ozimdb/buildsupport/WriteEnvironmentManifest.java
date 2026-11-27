package org.ozimdb.buildsupport;

import groovy.json.JsonOutput;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;

/** Writes the environment manifest and collects Git state at execution time. */
public abstract class WriteEnvironmentManifest extends DefaultTask {

    @Input
    public abstract Property<String> getProjectName();

    @Input
    public abstract Property<String> getProjectVersion();

    @Input
    public abstract Property<String> getGradleVersion();

    @Input
    public abstract Property<String> getWrapperVersion();

    @Input
    public abstract Property<Integer> getTargetRelease();

    @Input
    public abstract Property<String> getCompileToolchainVersion();

    @Input
    public abstract Property<String> getCompileToolchainVendor();

    @Input
    public abstract Property<String> getJavaExecutable();

    @Input
    public abstract Property<String> getRuntimeJavaVersion();

    @Input
    public abstract Property<String> getRuntimeJavaVendor();

    @Input
    public abstract Property<String> getOsName();

    @Input
    public abstract Property<String> getOsArch();

    @Input
    public abstract ListProperty<String> getTaskRequests();

    @Internal
    public abstract DirectoryProperty getRepositoryDirectory();

    @OutputFile
    public abstract RegularFileProperty getOutputFile();

    public WriteEnvironmentManifest() {
        getOutputs().upToDateWhen(spec -> false);
    }

    @TaskAction
    public void writeManifest() throws IOException {
        Path repository = getRepositoryDirectory().get().getAsFile().toPath();
        List<String> taskRequests = getTaskRequests().get();
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("schemaVersion", 1);
        manifest.put("project", getProjectName().get());
        manifest.put("projectVersion", getProjectVersion().get());
        manifest.put("gitRevision", git(repository, "rev-parse", "HEAD"));
        manifest.put("gitBranch", git(repository, "rev-parse", "--abbrev-ref", "HEAD"));
        manifest.put("gitDirty", !git(repository, "status", "--porcelain").isEmpty());
        manifest.put("gradleVersion", getGradleVersion().get());
        manifest.put("wrapperVersion", getWrapperVersion().get());
        manifest.put("targetRelease", getTargetRelease().get());
        String buildJavaOutput = run(repository, getJavaExecutable().get(), "-version");
        manifest.put("buildJavaVersion", javaVersion(buildJavaOutput));
        manifest.put("buildJavaVendor", buildJavaOutput.contains("OpenJDK") ? "OpenJDK" : "unknown");
        manifest.put("buildJavaVersionOutput", buildJavaOutput);
        manifest.put("compileToolchainVersion", getCompileToolchainVersion().get());
        manifest.put("compileToolchainVendor", getCompileToolchainVendor().get());
        manifest.put("gradleRuntimeJavaVersion", getRuntimeJavaVersion().get());
        manifest.put("gradleRuntimeJavaVendor", getRuntimeJavaVendor().get());
        manifest.put("osName", getOsName().get());
        manifest.put("osArch", getOsArch().get());
        manifest.put("taskRequests", taskRequests);
        manifest.put("cleanRequested", taskRequests.contains("clean"));

        Path output = getOutputFile().get().getAsFile().toPath();
        Path parent = output.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(output, JsonOutput.toJson(manifest) + "\n", StandardCharsets.UTF_8);
    }

    private static String git(Path repository, String... arguments) throws IOException {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(List.of(arguments));
        return run(repository, command);
    }

    private static String run(Path repository, String executable, String... arguments) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(executable);
        command.addAll(List.of(arguments));
        return run(repository, command);
    }

    private static String run(Path repository, List<String> command) throws IOException {
        Process process = new ProcessBuilder(command)
                .directory(repository.toFile())
                .redirectErrorStream(true)
                .start();
        String output;
        try (var input = process.getInputStream()) {
            output = new String(input.readAllBytes(), StandardCharsets.UTF_8).trim();
        }
        try {
            int exitCode = process.waitFor();
            if (exitCode != 0) {
                throw new GradleException("Evidence command failed: " + String.join(" ", command)
                        + (output.isEmpty() ? "" : ": " + output));
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new GradleException("Interrupted while collecting environment evidence", interrupted);
        }
        return output;
    }

    private static String javaVersion(String output) {
        int versionStart = output.indexOf("version \"");
        if (versionStart < 0) {
            return "unknown";
        }
        int valueStart = versionStart + "version \"".length();
        int valueEnd = output.indexOf('"', valueStart);
        return valueEnd < 0 ? "unknown" : output.substring(valueStart, valueEnd);
    }
}
