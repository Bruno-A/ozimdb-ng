package org.ozimdb.buildsupport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.RegularFile;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;

/**
 * Writes the retained-evidence manifest of one Full benchmark baseline run.
 *
 * <p>The manifest binds the run to its Git revision and fixture identity,
 * records the scenario-group and Integrity Mode orders the run executed in,
 * and carries the SHA-256 of every raw JMH output part plus the entry counts
 * parsed from those parts, so a retained baseline can be checked fail-closed
 * without trusting the raw files alone. Every benchmark validates its
 * logical digest in setup or in its measured body and fails the JMH run on
 * mismatch ({@code -foe true}); the expected digests are pinned here next to
 * the validation rule that enforces them.</p>
 */
public abstract class WriteBenchmarkFullEvidence extends DefaultTask {

    /**
     * Expected logical digests the benchmarks assert fail-closed.
     *
     * <p>The literals intentionally duplicate the benchmark fixtures': this
     * map is the independently pinned expectation the committed manifest
     * records, so drift on either side is visible instead of silent.</p>
     */
    private static final Map<String, Object> EXPECTED_LOGICAL_DIGESTS = logicalDigests();

    private static Map<String, Object> logicalDigests() {
        Map<String, Object> digests = new LinkedHashMap<>();
        digests.put("offlineHistory.transactions", 2L);
        digests.put("offlineHistory.firstTransactionObjects", 20L);
        digests.put("offlineHistory.firstTransactionAgeSum", 190L);
        digests.put("queryIndex.equalityBalanceSum", 38L);
        digests.put("queryIndex.compositeBalanceSum", 29L);
        digests.put("queryIndex.rebuiltBalance", 5L);
        digests.put("schemaEvolution.migratedFirstBalance", "100");
        digests.put("schemaEvolution.ladderObjects", 10L);
        return digests;
    }

    @Input
    public abstract Property<Integer> getRunIndex();

    @Input
    public abstract Property<String> getHarnessVersion();

    @Input
    public abstract Property<String> getFixtureIdentity();

    @Input
    public abstract Property<Integer> getForks();

    @Input
    public abstract Property<Integer> getWarmupIterations();

    @Input
    public abstract Property<Integer> getMeasurementIterations();

    @Input
    public abstract Property<Boolean> getGcProfiling();

    @Input
    public abstract Property<Double> getConfidenceIntervalPercent();

    /** The Integrity Mode order, as the comma-joined {@code -p} values. */
    @Input
    public abstract Property<String> getIntegrityModeOrder();

    /** The scenario groups in execution order: {@code ;}-joined groups of {@code ,}-joined selectors. */
    @Input
    public abstract Property<String> getScenarioGroups();

    @InputFile
    public abstract RegularFileProperty getEnvironmentManifest();

    @InputFiles
    public abstract ListProperty<RegularFile> getResultFiles();

    @InputFiles
    public abstract ListProperty<RegularFile> getRawOutputFiles();

    @OutputFile
    public abstract RegularFileProperty getOutputFile();

    /** Per-run copy of the environment manifest, retained beside the baseline manifest. */
    @OutputFile
    public abstract RegularFileProperty getEnvironmentSnapshotFile();

    @TaskAction
    public void writeEvidence() throws IOException {
        Map<String, Object> environment =
                JsonSupport.readObject(getEnvironmentManifest().get().getAsFile().toPath());
        String gitRevision = JsonSupport.string(environment.get("gitRevision"), "git revision");
        boolean gitDirty = JsonSupport.bool(environment.get("gitDirty"), "gitDirty");
        if (gitDirty) {
            throw new GradleException(
                    "Full benchmark baselines must run on a clean working tree; refusing to retain a dirty-tree run");
        }

        List<Path> results = getResultFiles().get().stream()
                .map(file -> file.getAsFile().toPath())
                .toList();
        List<Path> rawOutputs = getRawOutputFiles().get().stream()
                .map(file -> file.getAsFile().toPath())
                .toList();
        if (results.isEmpty() || results.size() != rawOutputs.size()) {
            throw new GradleException("Full benchmark evidence needs one raw output per result part");
        }

        Map<String, Integer> entriesPerMode = new TreeMap<>();
        int entriesWithoutMode = 0;
        int totalEntries = 0;
        java.util.Set<String> benchmarks = new java.util.TreeSet<>();
        List<Object> parts = new ArrayList<>();
        for (int index = 0; index < results.size(); index++) {
            Path result = results.get(index);
            int partEntries = 0;
            for (Object entry : JsonSupport.readArray(result)) {
                Map<String, Object> item = JsonSupport.object(entry, "JMH result entry");
                benchmarks.add(JsonSupport.string(item.get("benchmark"), "benchmark name"));
                partEntries++;
                totalEntries++;
                Object params = item.get("params");
                Object mode = params instanceof Map<?, ?> map ? map.get("integrityMode") : null;
                if (mode instanceof String name) {
                    entriesPerMode.merge(name, 1, Integer::sum);
                } else {
                    entriesWithoutMode++;
                }
            }
            if (partEntries == 0) {
                throw new GradleException("Full benchmark part retained no JMH entries: " + result);
            }
            Map<String, Object> part = new LinkedHashMap<>();
            part.put("part", index + 1);
            part.put("results", "build/evidence/" + result.getFileName());
            part.put("resultsSha256", sha256(result));
            part.put("rawOutput", "build/evidence/" + rawOutputs.get(index).getFileName());
            part.put("rawOutputSha256", sha256(rawOutputs.get(index)));
            part.put("entries", partEntries);
            parts.add(part);
        }

        List<String> modeOrder = List.of(getIntegrityModeOrder().get().split(","));
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("schemaVersion", 1);
        manifest.put("mode", "full");
        manifest.put("status", "executed");
        manifest.put("runIndex", getRunIndex().get());
        manifest.put("harnessVersion", getHarnessVersion().get());
        manifest.put("gitRevision", gitRevision);
        manifest.put("gitDirty", gitDirty);
        manifest.put("fixtureSeed", getFixtureIdentity().get());
        manifest.put("forks", getForks().get());
        manifest.put("warmupIterations", getWarmupIterations().get());
        manifest.put("measurementIterations", getMeasurementIterations().get());
        manifest.put("gcProfiling", getGcProfiling().get());
        manifest.put("jmhConfidenceIntervalPercent", getConfidenceIntervalPercent().get());
        manifest.put("integrityModeOrder", modeOrder);
        manifest.put("scenarioGroups", scenarioGroups());
        manifest.put("parts", parts);
        manifest.put("totalEntries", totalEntries);
        manifest.put("distinctBenchmarks", benchmarks.size());
        manifest.put("entriesPerIntegrityMode", new LinkedHashMap<>(entriesPerMode));
        manifest.put("entriesWithoutIntegrityModeParameter", entriesWithoutMode);
        manifest.put(
                "logicalDigestValidation",
                "Every benchmark validates its logical digest in setup or in its measured body"
                        + " and fails the run on mismatch (JMH -foe true); no score is asserted.");
        manifest.put("expectedLogicalDigests", EXPECTED_LOGICAL_DIGESTS);
        JsonSupport.writeFile(getOutputFile().get().getAsFile().toPath(), manifest);
        // The shared environment manifest is overwritten by the next invocation;
        // snapshot this run's own copy so the retention record stays per-run.
        Path snapshot = getEnvironmentSnapshotFile().get().getAsFile().toPath();
        Path snapshotParent = snapshot.getParent();
        if (snapshotParent != null) {
            Files.createDirectories(snapshotParent);
        }
        Files.copy(
                getEnvironmentManifest().get().getAsFile().toPath(),
                snapshot,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private List<List<String>> scenarioGroups() {
        List<List<String>> groups = new ArrayList<>();
        for (String group : getScenarioGroups().get().split(";")) {
            groups.add(List.of(group.split(",")));
        }
        return groups;
    }

    private static String sha256(Path file) throws IOException {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required for benchmark evidence", exception);
        }
    }
}
