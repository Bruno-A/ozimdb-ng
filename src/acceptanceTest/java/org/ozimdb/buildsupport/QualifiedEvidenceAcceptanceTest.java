package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Proves the qualified Linux evidence contract: the machine-readable profile names the
 * power-loss-reachable subset of the crash matrix, the profile document states the same
 * subset row by row, unsupported platforms are explicit, and the environment manifest
 * records the fields a qualified profile pin is checked against.
 */
class QualifiedEvidenceAcceptanceTest {

    private static final Pattern PROFILE_TABLE_ROW =
            Pattern.compile("^\\|\\s*([A-Z]{2}-\\d{2})\\s*\\|\\s*(applicable|not applicable)\\s*\\|");

    @Test
    void profileNamesThePowerLossReachableSubsetAndItsTrialVolume() throws IOException {
        Map<String, Object> profile = JsonSupport.readObject(profileJson());

        List<String> rows = JsonSupport.stringList(profile.get("applicableRows"), "applicable rows");
        assertEquals(41, rows.size(), "the applicable real-platform subset");
        assertEquals(rows.size(), new LinkedHashSet<>(rows).size(), "applicable rows are distinct");
        assertTrue(rows.contains("CR-08"), "crash after complete genesis is power-loss reachable");
        assertTrue(rows.contains("TX-05"), "final Commit Record force is power-loss reachable");
        assertTrue(rows.contains("CP-07"), "Manifest replacement is power-loss reachable");
        assertTrue(rows.contains("TL-03"), "a short torn frame is a power-loss image");
        assertTrue(rows.contains("RC-01"), "a durable Commit Record after ambiguous force is reachable");
        assertTrue(rows.stream().noneMatch(row -> row.startsWith("CO-")),
                "corruption fixtures are tamper-constructed, never power-loss images");

        List<String> modes = JsonSupport.stringList(profile.get("integrityModes"), "integrity modes");
        assertEquals(List.of("NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"), modes);
        int trialsPerCell = JsonSupport.integer(profile.get("trialsPerCell"), "trials per cell");
        assertEquals(3, trialsPerCell);
        assertEquals(123, rows.size() * modes.size(), "applicable cells");
        assertEquals(369, rows.size() * modes.size() * trialsPerCell, "minimum independent trials");

        List<String> unsupported =
                JsonSupport.stringList(profile.get("unsupportedPlatforms"), "unsupported platforms");
        for (String platform : List.of(
                "windows-strict-durable", "tmpfs", "network-filesystem", "fuse",
                "removable-storage", "unqualified-virtual-storage", "podman-container-rig")) {
            assertTrue(unsupported.contains(platform), "unsupported platform named: " + platform);
        }

        Map<String, Object> pin = JsonSupport.object(profile.get("pin"), "profile pin");
        for (String field : List.of(
                "osName", "osArch", "javaVersion", "kernelVersion", "cpuModel", "filesystemType",
                "filesystemDevice", "durabilityProfile", "hypervisor", "hostIoCache")) {
            assertNotNull(pin.get(field), "profile pin field: " + field);
        }
    }

    @Test
    void profileDocumentStatesTheSameSubsetRowByRow() throws IOException {
        Map<String, Object> profile = JsonSupport.readObject(profileJson());
        Set<String> machineRows = new LinkedHashSet<>(
                JsonSupport.stringList(profile.get("applicableRows"), "applicable rows"));

        Set<String> documentedRows = new LinkedHashSet<>();
        Set<String> applicableRows = new LinkedHashSet<>();
        for (String line : Files.readAllLines(profileMarkdown())) {
            Matcher row = PROFILE_TABLE_ROW.matcher(line);
            if (row.find()) {
                assertTrue(documentedRows.add(row.group(1)), "row documented once: " + row.group(1));
                if (row.group(2).equals("applicable")) {
                    applicableRows.add(row.group(1));
                }
            }
        }

        assertEquals(87, documentedRows.size(), "every crash-matrix row classified");
        assertEquals(machineRows, applicableRows,
                "the profile document and the machine-readable profile name the same subset");
    }

    @Test
    void environmentManifestRecordsQualificationFields() throws IOException {
        Path evidenceDirectory = Path.of(System.getProperty("ozimdb.evidenceDirectory", "build/evidence"));
        Map<String, Object> manifest = JsonSupport.readObject(evidenceDirectory.resolve("environment.json"));

        for (String field : List.of(
                "kernelVersion", "osRelease", "cpuModel", "filesystemType",
                "filesystemDevice", "filesystemMountOptions", "gradleJvmInputArguments",
                "gradleJvmCollectors", "buildJvmSettingsOutput")) {
            Object value = manifest.get(field);
            assertNotNull(value, "environment manifest field: " + field);
            assertTrue(!value.toString().isBlank(), "environment manifest field non-blank: " + field);
        }
    }

    @Test
    void verifierFailsClosedWhenNoTrialsExist(@TempDir Path workspace) throws IOException {
        Path trials = Files.createDirectory(workspace.resolve("trials"));
        QualifiedEvidence.Result result = QualifiedEvidence.verify(
                profileJson(), trials, "0123456789abcdef0123456789abcdef01234567", true, null);

        org.junit.jupiter.api.Assertions.assertFalse(result.qualified());
        assertEquals("not-qualified", result.report().get("status"));
        assertEquals(123, result.report().get("applicableCells"));
        assertEquals(0, result.report().get("validTrials"));
        assertTrue(result.gaps().stream().anyMatch(gap -> gap.contains("CR-08/NONE")),
                "every uncovered cell is a named gap: " + result.gaps().size());
        assertEquals(123, result.gaps().size(), "one gap per uncovered cell: " + result.gaps());
    }

    @Test
    void verifierAcceptsCompleteTrialsMatchingThePin(@TempDir Path workspace) throws IOException {
        Path profile = workspace.resolve("profile.json");
        JsonSupport.writeFile(profile, smallProfile("17.0.9-test"));
        Path trials = workspace.resolve("trials");
        writeTrial(trials, "t1", "CR-08", "NONE", 1, "rev-a", "17.0.9-test", "passed");
        writeTrial(trials, "t2", "CR-08", "NONE", 2, "rev-a", "17.0.9-test", "passed");
        writeTrial(trials, "t3", "CR-08", "NONE", 3, "rev-a", "17.0.9-test", "passed");
        Path testResults = Files.createDirectory(workspace.resolve("test-results"));
        Files.writeString(testResults.resolve(
                "TEST-org.ozimdb.jpms.WindowsPreflightAcceptanceTest.xml"),
                "<testsuite tests=\"3\" failures=\"0\" errors=\"0\"/>");

        QualifiedEvidence.Result result = QualifiedEvidence.verify(profile, trials, "rev-a", true, testResults);

        org.junit.jupiter.api.Assertions.assertTrue(result.qualified(), "gaps: " + result.gaps());
        assertEquals("qualified", result.report().get("status"));
        assertEquals(3, result.report().get("validTrials"));
        assertEquals(1, result.report().get("applicableCells"));
        assertTrue(JsonSupport.stringList(result.report().get("unsupportedPlatforms"), "unsupported")
                .contains("podman-container-rig"));
    }

    @Test
    void verifierAcceptsListValuedJvmProfileFields(@TempDir Path workspace) throws IOException {
        Path profile = workspace.resolve("profile.json");
        JsonSupport.writeFile(profile, smallProfile("17.0.9-test"));
        Path trials = workspace.resolve("trials");
        for (int index = 1; index <= 3; index++) {
            writeTrial(trials, "t" + index, "CR-08", "NONE", index, "rev-a", "17.0.9-test", "passed");
        }
        Path first = trials.resolve("CR-08-NONE-1.json");
        Map<String, Object> record = JsonSupport.readObject(first);
        @SuppressWarnings("unchecked")
        Map<String, Object> trialProfile = (Map<String, Object>) record.get("profile");
        trialProfile.put("jvmInputArguments", List.of("--module-path=x"));
        trialProfile.put("gcCollectors", List.of("G1 Garbage Collector"));
        JsonSupport.writeFile(first, record);

        QualifiedEvidence.Result result = QualifiedEvidence.verify(profile, trials, "rev-a", true, null);

        org.junit.jupiter.api.Assertions.assertTrue(result.qualified(), "gaps: " + result.gaps());
    }

    @Test
    void verifierRejectsMismatchedDuplicateFailedAndForeignTrials(@TempDir Path workspace) throws IOException {
        Path profile = workspace.resolve("profile.json");
        JsonSupport.writeFile(profile, smallProfile("17.0.9-test"));
        Path trials = workspace.resolve("trials");
        writeTrial(trials, "t1", "CR-08", "NONE", 1, "rev-a", "17.0.8-other", "passed");
        writeTrial(trials, "t1", "CR-08", "NONE", 2, "rev-a", "17.0.9-test", "failed");
        writeTrial(trials, "t3", "CR-08", "NONE", 3, "rev-b", "17.0.9-test", "passed");

        QualifiedEvidence.Result result = QualifiedEvidence.verify(profile, trials, "rev-a", true, null);

        org.junit.jupiter.api.Assertions.assertFalse(result.qualified());
        assertTrue(result.gaps().stream().anyMatch(gap -> gap.contains("17.0.8-other")),
                "profile mismatch named: " + result.gaps());
        assertTrue(result.gaps().stream().anyMatch(gap -> gap.contains("duplicate")),
                "duplicate trial id named: " + result.gaps());
        assertTrue(result.gaps().stream().anyMatch(gap -> gap.contains("failed")),
                "failed outcome named: " + result.gaps());
        assertTrue(result.gaps().stream().anyMatch(gap -> gap.contains("rev-b")),
                "foreign revision named: " + result.gaps());
    }

    @Test
    void verifierRejectsADirtyTree(@TempDir Path workspace) throws IOException {
        Path profile = workspace.resolve("profile.json");
        JsonSupport.writeFile(profile, smallProfile("17.0.9-test"));
        Path trials = workspace.resolve("trials");
        writeTrial(trials, "t1", "CR-08", "NONE", 1, "rev-a", "17.0.9-test", "passed");
        writeTrial(trials, "t2", "CR-08", "NONE", 2, "rev-a", "17.0.9-test", "passed");
        writeTrial(trials, "t3", "CR-08", "NONE", 3, "rev-a", "17.0.9-test", "passed");

        QualifiedEvidence.Result result = QualifiedEvidence.verify(profile, trials, "rev-a", false, null);

        org.junit.jupiter.api.Assertions.assertFalse(result.qualified());
        assertTrue(result.gaps().stream().anyMatch(gap -> gap.contains("clean")),
                "dirty tree named: " + result.gaps());
    }

    private static Map<String, Object> smallProfile(String javaVersion) {
        Map<String, Object> pin = new LinkedHashMap<>();
        pin.put("osName", "Linux");
        pin.put("osArch", "amd64");
        pin.put("javaVersion", javaVersion);
        pin.put("filesystemType", "ext4");
        pin.put("kernelVersion", "6.8.0-test");
        pin.put("cpuModel", "Test CPU");
        pin.put("filesystemDevice", "/dev/sda2");
        pin.put("durabilityProfile", "strictLocal");
        pin.put("hypervisor", "VirtualBox 7.0.16");
        pin.put("hostIoCache", "off");
        Map<String, Object> profile = new LinkedHashMap<>();
        profile.put("schemaVersion", 1);
        profile.put("profileId", "test-profile");
        profile.put("pin", pin);
        profile.put("integrityModes", List.of("NONE"));
        profile.put("trialsPerCell", 3);
        profile.put("applicableRows", List.of("CR-08"));
        profile.put("unsupportedPlatforms", List.of("podman-container-rig"));
        return profile;
    }

    private static void writeTrial(Path directory, String id, String row, String mode, int index,
            String revision, String javaVersion, String outcome) throws IOException {
        Files.createDirectories(directory);
        Map<String, Object> trialProfile = new LinkedHashMap<>();
        trialProfile.put("osName", "Linux");
        trialProfile.put("osArch", "amd64");
        trialProfile.put("javaVersion", javaVersion);
        trialProfile.put("filesystemType", "ext4");
        trialProfile.put("durabilityProfile", "strictLocal");
        trialProfile.put("kernelVersion", "6.8.0-test");
        trialProfile.put("cpuModel", "Test CPU");
        trialProfile.put("filesystemDevice", "/dev/sda2");
        trialProfile.put("filesystemMountOptions", "rw,relatime");
        trialProfile.put("javaVendor", "Ubuntu");
        trialProfile.put("jvmInputArguments", "--module-path=x");
        trialProfile.put("gcCollectors", "G1 Garbage Collector");
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("schemaVersion", 1);
        record.put("trialId", id);
        record.put("row", row);
        record.put("integrityMode", mode);
        record.put("trialIndex", index);
        record.put("gitRevision", revision);
        record.put("outcome", outcome);
        record.put("profile", trialProfile);
        Map<String, Object> harness = new LinkedHashMap<>();
        harness.put("hypervisor", "VirtualBox 7.0.16");
        harness.put("hostIoCache", "off");
        record.put("harness", harness);
        Map<String, Object> recovered = new LinkedHashMap<>();
        recovered.put("open", "ok");
        recovered.put("snapshot", "1");
        recovered.put("seed", "visible");
        recovered.put("trial", "visible");
        recovered.put("lockRetained", "true");
        record.put("recovered", recovered);
        JsonSupport.writeFile(directory.resolve(row + "-" + mode + "-" + index + ".json"), record);
    }

    private static Path profileJson() {
        return repositoryDirectory().resolve("docs/testing/qualified-profile.json");
    }

    private static Path profileMarkdown() {
        return repositoryDirectory().resolve("docs/testing/qualified-linux-profile.md");
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", ".")).toAbsolutePath().normalize();
    }
}
