package org.ozimdb.buildsupport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Verifies qualified real-platform trial evidence against the pinned profile.
 *
 * <p>A trial record counts only when it is unique, passed, recorded at the expected Git
 * revision, and its detected profile matches every established pin field. Anything else is
 * a named gap, and any gap makes the whole evidence package {@code not-qualified}: missing
 * or mismatched trials block the claim and are never counted as passes.
 */
final class QualifiedEvidence {

    private static final List<String> PIN_FIELDS = List.of(
            "osName", "osArch", "javaVersion", "kernelVersion", "cpuModel", "filesystemType",
            "filesystemDevice", "durabilityProfile", "hypervisor", "hostIoCache");

    private static final List<String> TRIAL_PIN_FIELDS = List.of(
            "osName", "osArch", "javaVersion", "kernelVersion", "cpuModel", "filesystemType",
            "filesystemDevice", "durabilityProfile");

    private static final List<String> REQUIRED_TRIAL_PROFILE_FIELDS = List.of(
            "osName", "osArch", "javaVersion", "javaVendor", "kernelVersion", "cpuModel",
            "filesystemType", "filesystemDevice", "filesystemMountOptions", "durabilityProfile",
            "jvmInputArguments", "gcCollectors");

    record Result(boolean qualified, List<String> gaps, Map<String, Object> report) {
    }

    private QualifiedEvidence() {
    }

    static Result verify(Path profileJson, Path trialsDirectory, String gitRevision, boolean gitClean,
            Path testResultsDirectory) throws IOException {
        Map<String, Object> profile = JsonSupport.readObject(profileJson);
        List<String> rows = JsonSupport.stringList(profile.get("applicableRows"), "applicable rows");
        List<String> modes = JsonSupport.stringList(profile.get("integrityModes"), "integrity modes");
        int trialsPerCell = JsonSupport.integer(profile.get("trialsPerCell"), "trials per cell");
        List<String> unsupported =
                JsonSupport.stringList(profile.get("unsupportedPlatforms"), "unsupported platforms");
        Map<String, Object> pin = JsonSupport.object(profile.get("pin"), "profile pin");

        List<String> gaps = new ArrayList<>();
        if (!gitClean) {
            gaps.add("the working tree is not clean at the qualified Git revision");
        }
        for (String field : PIN_FIELDS) {
            Object value = pin.get(field);
            if (!(value instanceof String text) || text.isBlank()) {
                gaps.add("profile pin field " + field + " is not established");
            }
        }

        if (testResultsDirectory != null) {
            requireWindowsEvidence(testResultsDirectory, gaps);
        }

        Map<String, Integer> validPerCell = new TreeMap<>();
        int validTrials = 0;
        if (!Files.isDirectory(trialsDirectory)) {
            gaps.add("trial directory does not exist: " + displayPath(trialsDirectory));
        } else {
            Set<String> seenTrialIds = new LinkedHashSet<>();
            List<Path> records;
            try (var files = Files.list(trialsDirectory)) {
                records = files.filter(path -> path.getFileName().toString().endsWith(".json"))
                        .sorted()
                        .toList();
            }
            for (Path recordPath : records) {
                String fileName = recordPath.getFileName().toString();
                Map<String, Object> record;
                try {
                    record = JsonSupport.readObject(recordPath);
                } catch (RuntimeException exception) {
                    gaps.add(fileName + ": unreadable trial record (" + exception.getMessage() + ")");
                    continue;
                }
                String trialId = stringOrNull(record.get("trialId"));
                String label = trialId != null ? trialId : fileName;
                boolean valid = true;
                if (trialId == null || trialId.isBlank()) {
                    gaps.add(fileName + ": trial record without a trialId");
                    valid = false;
                } else if (!seenTrialIds.add(trialId)) {
                    gaps.add(label + ": duplicate trialId");
                    valid = false;
                }
                String outcome = stringOrNull(record.get("outcome"));
                if (!"passed".equals(outcome)) {
                    gaps.add(label + ": outcome is " + outcome + ", not passed");
                    valid = false;
                }
                String revision = stringOrNull(record.get("gitRevision"));
                if (!gitRevision.equals(revision)) {
                    gaps.add(label + ": recorded at Git revision " + revision
                            + ", expected " + gitRevision);
                    valid = false;
                }
                String row = stringOrNull(record.get("row"));
                String mode = stringOrNull(record.get("integrityMode"));
                if (row == null || !rows.contains(row) || mode == null || !modes.contains(mode)) {
                    gaps.add(label + ": names a cell outside the profile: " + row + "/" + mode);
                    valid = false;
                }
                Map<String, Object> trialProfile;
                try {
                    trialProfile = JsonSupport.object(record.get("profile"), "trial profile");
                } catch (RuntimeException exception) {
                    gaps.add(label + ": " + exception.getMessage());
                    trialProfile = Map.of();
                    valid = false;
                }
                for (String field : REQUIRED_TRIAL_PROFILE_FIELDS) {
                    Object value = trialProfile.get(field);
                    boolean present = value instanceof String text && !text.isBlank()
                            || value instanceof List<?> list && !list.isEmpty()
                            && list.stream().allMatch(item -> item instanceof String text
                                    && !text.isBlank());
                    if (!present) {
                        gaps.add(label + ": trial profile field " + field + " is missing");
                        valid = false;
                    }
                }
                for (String field : TRIAL_PIN_FIELDS) {
                    Object expected = pin.get(field);
                    Object actual = trialProfile.get(field);
                    if (expected instanceof String text && !text.isBlank()
                            && !text.equals(actual)) {
                        gaps.add(label + ": trial profile " + field + " is " + actual
                                + ", pin requires " + text);
                        valid = false;
                    }
                }
                Map<String, Object> recovered;
                try {
                    recovered = JsonSupport.object(record.get("recovered"), "recovered state");
                } catch (RuntimeException exception) {
                    gaps.add(label + ": " + exception.getMessage());
                    recovered = Map.of();
                    valid = false;
                }
                String open = stringOrNull(recovered.get("open"));
                if (open == null || open.isBlank()) {
                    gaps.add(label + ": recovered state without an open outcome");
                    valid = false;
                } else if (open.equals("ok")) {
                    if (stringOrNull(recovered.get("snapshot")) == null) {
                        gaps.add(label + ": recovered state without a snapshot transaction");
                        valid = false;
                    }
                } else if (open.startsWith("failure:")) {
                    if (!"absent".equals(stringOrNull(recovered.get("seed")))
                            || !"absent".equals(stringOrNull(recovered.get("trial")))) {
                        gaps.add(label + ": a failed open cannot report visible seed/trial state");
                        valid = false;
                    }
                }
                if (!"true".equals(stringOrNull(recovered.get("lockRetained")))) {
                    gaps.add(label + ": LOCK is not retained after the crash");
                    valid = false;
                }
                Map<String, Object> harness;
                try {
                    harness = JsonSupport.object(record.get("harness"), "harness");
                } catch (RuntimeException exception) {
                    gaps.add(label + ": " + exception.getMessage());
                    harness = Map.of();
                    valid = false;
                }
                for (String field : List.of("hypervisor", "hostIoCache")) {
                    Object expected = pin.get(field);
                    Object actual = harness.get(field);
                    if (expected instanceof String text && !text.isBlank() && !text.equals(actual)) {
                        gaps.add(label + ": harness " + field + " is " + actual
                                + ", pin requires " + text);
                        valid = false;
                    }
                }
                if (valid) {
                    validTrials++;
                    validPerCell.merge(row + "/" + mode, 1, Integer::sum);
                }
            }
        }

        for (String row : rows) {
            for (String mode : modes) {
                String cell = row + "/" + mode;
                int count = validPerCell.getOrDefault(cell, 0);
                if (count < trialsPerCell) {
                    gaps.add(cell + " has " + count + " of " + trialsPerCell + " required trials");
                }
            }
        }

        boolean qualified = gaps.isEmpty();
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("schemaVersion", 1);
        report.put("status", qualified ? "qualified" : "not-qualified");
        report.put("profileId", profile.get("profileId"));
        report.put("gitRevision", gitRevision);
        report.put("gitClean", gitClean);
        report.put("applicableCells", rows.size() * modes.size());
        report.put("trialsPerCell", trialsPerCell);
        report.put("validTrials", validTrials);
        report.put("unsupportedPlatforms", unsupported);
        report.put("gaps", new ArrayList<>(gaps));
        return new Result(qualified, List.copyOf(gaps), report);
    }

    private static String stringOrNull(Object value) {
        return value instanceof String text ? text : null;
    }

    private static String displayPath(Path path) {
        try {
            return Path.of("").toAbsolutePath().relativize(path.toAbsolutePath()).toString();
        } catch (RuntimeException exception) {
            Path fileName = path.getFileName();
            return fileName == null ? "trials" : fileName.toString();
        }
    }

    private static void requireWindowsEvidence(Path testResultsDirectory, List<String> gaps)
            throws IOException {
        Path report = testResultsDirectory.resolve(
                "TEST-org.ozimdb.jpms.WindowsPreflightAcceptanceTest.xml");
        if (!Files.isRegularFile(report)) {
            gaps.add("Windows strict-open evidence is missing from the test results: "
                    + report.getFileName());
            return;
        }
        String content = Files.readString(report);
        if (!content.contains("failures=\"0\"") || !content.contains("errors=\"0\"")) {
            gaps.add("Windows strict-open evidence does not pass: " + report.getFileName());
        }
    }
}
