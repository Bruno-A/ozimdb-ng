package org.ozimdb.buildsupport;

import groovy.json.JsonOutput;
import java.io.IOException;
import java.lang.management.ManagementFactory;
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
        manifest.put("kernelVersion", System.getProperty("os.version", "unknown"));
        manifest.put("osRelease", osRelease());
        manifest.put("cpuModel", cpuModel());
        MountEntry mount = mountEntry(repository);
        manifest.put("filesystemType", mount != null ? mount.filesystemType() : fileStoreType(repository));
        manifest.put("filesystemDevice", mount != null ? mount.device() : "unknown");
        manifest.put("filesystemMountOptions", mount != null ? mount.options() : "unknown");
        List<String> jvmArguments = new ArrayList<>();
        ManagementFactory.getRuntimeMXBean().getInputArguments()
                .forEach(argument -> jvmArguments.add(sanitize(argument, repository)));
        manifest.put("gradleJvmInputArguments", jvmArguments);
        List<String> collectors = new ArrayList<>();
        ManagementFactory.getGarbageCollectorMXBeans().forEach(bean -> collectors.add(bean.getName()));
        manifest.put("gradleJvmCollectors", collectors);
        manifest.put("buildJvmSettingsOutput",
                sanitize(run(repository, getJavaExecutable().get(), "-XshowSettings:vm", "-version"),
                        repository));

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

    /**
     * Removes user- and checkout-specific absolute paths so retained evidence stays
     * byte-for-byte reproducible across machines.
     */
    private static String sanitize(String text, Path repository) {
        String result = text.replace(Path.of(System.getProperty("user.home", "")).toString(), "<home>");
        return result.replace(repository.toAbsolutePath().toString(), "<repo>");
    }

    private record MountEntry(String filesystemType, String device, String options) {
    }

    private static MountEntry mountEntry(Path repository) {
        try {
            Path mountInfo = Path.of("/proc/self/mountinfo");
            if (!Files.isRegularFile(mountInfo)) {
                return null;
            }
            String repositoryText = repository.toAbsolutePath().toString();
            MountEntry best = null;
            int bestLength = -1;
            for (String line : Files.readAllLines(mountInfo, StandardCharsets.UTF_8)) {
                String[] sides = line.split(" - ", 2);
                if (sides.length != 2) {
                    continue;
                }
                String[] left = sides[0].split(" ");
                String[] right = sides[1].split(" ");
                if (left.length < 6 || right.length < 2) {
                    continue;
                }
                String mountPoint = left[4].replace("\\040", " ");
                if ((repositoryText + "/").startsWith(mountPoint.endsWith("/")
                        ? mountPoint : mountPoint + "/")
                        && mountPoint.length() > bestLength) {
                    bestLength = mountPoint.length();
                    String options = right.length > 2 ? left[5] + "," + right[2] : left[5];
                    best = new MountEntry(right[0], right[1], options);
                }
            }
            return best;
        } catch (IOException | RuntimeException ignored) {
            return null;
        }
    }

    private static String fileStoreType(Path repository) {
        try {
            String type = Files.getFileStore(repository).type();
            return type == null || type.isBlank() ? "unknown" : type;
        } catch (IOException | RuntimeException ignored) {
            return "unknown";
        }
    }

    private static String osRelease() {
        try {
            Path osRelease = Path.of("/etc/os-release");
            if (Files.isRegularFile(osRelease)) {
                for (String line : Files.readAllLines(osRelease, StandardCharsets.UTF_8)) {
                    if (line.startsWith("PRETTY_NAME=")) {
                        String value = line.substring("PRETTY_NAME=".length())
                                .replaceAll("^\"|\"$", "").strip();
                        if (!value.isBlank()) {
                            return value;
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Recorded below as unknown; qualification fails closed on a missing field value.
        }
        return "unknown";
    }

    private static String cpuModel() {
        try {
            Path cpuInfo = Path.of("/proc/cpuinfo");
            if (Files.isRegularFile(cpuInfo)) {
                for (String line : Files.readAllLines(cpuInfo, StandardCharsets.UTF_8)) {
                    if (line.startsWith("model name")) {
                        int colon = line.indexOf(':');
                        if (colon >= 0) {
                            String value = line.substring(colon + 1).strip();
                            if (!value.isBlank()) {
                                return value;
                            }
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Recorded below as unknown; qualification fails closed on a missing field value.
        }
        return "unknown";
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
