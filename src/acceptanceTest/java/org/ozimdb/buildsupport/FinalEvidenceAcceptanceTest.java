package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Proves the committed final evidence bundle of ticket 30.
 *
 * <p>The three retained Full benchmark baseline manifests (raw JMH outputs
 * stay in the generating host's {@code build/evidence/}, pinned here by
 * their SHA-256 digests) must bind to one clean Git revision, record the
 * Full profile under every Integrity Mode, and show the scenario-group and
 * Integrity Mode orders varying between runs as decisions 13 and 14
 * require. The final-evidence document must name those manifests, the
 * qualified-trial revision, and the Windows CI run.</p>
 */
class FinalEvidenceAcceptanceTest {

    private static final int BASELINE_RUNS = 3;
    private static final int TOTAL_ENTRIES = 58;
    private static final int ENTRIES_PER_MODE = 19;
    private static final int DISTINCT_BENCHMARKS = 20;

    @Test
    void threeBaselineRunsAreRetainedAtOneCleanRevision() throws IOException {
        Set<String> revisions = new HashSet<>();
        for (int run = 1; run <= BASELINE_RUNS; run++) {
            String manifest = readRunFile(run, "benchmark-full-evidence.json");

            assertEquals(String.valueOf(run), field(manifest, "runIndex"), "runIndex of run " + run);
            assertEquals("2", field(manifest, "harnessVersion"), "harnessVersion of run " + run);
            assertTrue(manifest.contains("\"gitDirty\":false"), "run " + run + " must be clean");

            String revision = field(manifest, "gitRevision");
            assertTrue(Pattern.compile("[0-9a-f]{40}").matcher(revision).find(), "run " + run + " revision");
            revisions.add(revision);
        }
        assertEquals(1, revisions.size(), "all baseline runs must share one Git revision: " + revisions);
    }

    @Test
    void baselineRunsVaryScenarioAndIntegrityModeOrder() throws IOException {
        Set<String> modeOrders = new HashSet<>();
        Set<String> scenarioSections = new HashSet<>();
        for (int run = 1; run <= BASELINE_RUNS; run++) {
            String manifest = readRunFile(run, "benchmark-full-evidence.json");
            modeOrders.add(arrayText(manifest, "integrityModeOrder"));
            scenarioSections.add(scenarioSection(manifest));
        }
        assertEquals(BASELINE_RUNS, modeOrders.size(), "Integrity Mode order must vary per run: " + modeOrders);
        assertEquals(
                BASELINE_RUNS,
                scenarioSections.size(),
                "the full scenario-group order must vary per run");
    }

    @Test
    void baselineRunsRecordFullProfileCountsDigestsAndFixtureIdentity() throws IOException {
        String fixtureIdentity = fixtureIdentity();
        for (int run = 1; run <= BASELINE_RUNS; run++) {
            String manifest = readRunFile(run, "benchmark-full-evidence.json");

            assertEquals("3", field(manifest, "forks"), "run " + run + " forks");
            assertEquals("5", field(manifest, "warmupIterations"), "run " + run + " warmup iterations");
            assertEquals("10", field(manifest, "measurementIterations"), "run " + run + " measurement iterations");
            assertEquals(String.valueOf(TOTAL_ENTRIES), field(manifest, "totalEntries"), "run " + run + " entries");
            assertEquals(
                    String.valueOf(DISTINCT_BENCHMARKS),
                    field(manifest, "distinctBenchmarks"),
                    "run " + run + " distinct benchmarks");
            assertEquals("1", field(manifest, "entriesWithoutIntegrityModeParameter"), "run " + run + " skeleton entries");
            for (String mode : new String[] {"NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"}) {
                assertEquals(
                        String.valueOf(ENTRIES_PER_MODE),
                        modeEntries(manifest, mode),
                        "run " + run + " entries in mode " + mode);
            }
            assertEquals(fixtureIdentity, field(manifest, "fixtureSeed"), "run " + run + " fixture identity");
            // JMH 1.37 hardcodes its 99.9% interval (decision 13's 99.7% is a
            // recorded deviation in final-evidence.md); the manifest must
            // record the interval the run actually used, never an aspiration.
            assertEquals("99.9", field(manifest, "jmhConfidenceIntervalPercent"), "run " + run + " confidence interval");
            int partEntries = 0;
            for (String entries : matches(manifest, "\"entries\":(\\d+)")) {
                partEntries += Integer.parseInt(entries);
            }
            assertEquals(TOTAL_ENTRIES, partEntries, "run " + run + " part entries must sum to totalEntries");
            for (int part = 1; part <= BASELINE_RUNS; part++) {
                assertTrue(
                        manifest.contains("benchmark-full-run" + run + "-part" + part + ".json"),
                        "run " + run + " part " + part + " results must be retained by name");
                assertTrue(
                        manifest.contains("benchmark-full-run" + run + "-part" + part + ".txt"),
                        "run " + run + " part " + part + " raw output must be retained by name");
            }
            String digests = manifest.substring(manifest.indexOf("\"expectedLogicalDigests\""));
            assertEquals("2", field(digests, "offlineHistory.transactions"), "run " + run + " offline transactions digest");
            assertEquals("20", field(digests, "offlineHistory.firstTransactionObjects"), "run " + run + " offline objects digest");
            assertEquals("190", field(digests, "offlineHistory.firstTransactionAgeSum"), "run " + run + " offline age-sum digest");
            assertEquals("38", field(digests, "queryIndex.equalityBalanceSum"), "run " + run + " equality digest");
            assertEquals("29", field(digests, "queryIndex.compositeBalanceSum"), "run " + run + " composite digest");
            assertEquals("5", field(digests, "queryIndex.rebuiltBalance"), "run " + run + " rebuilt-balance digest");
            assertEquals("100", field(digests, "schemaEvolution.migratedFirstBalance"), "run " + run + " migrated-balance digest");
            assertEquals("10", field(digests, "schemaEvolution.ladderObjects"), "run " + run + " ladder-objects digest");
            assertTrue(manifest.contains("\"gcProfiling\":true"), "run " + run + " must record the Full GC profile");
            assertEquals(
                    BASELINE_RUNS,
                    countMatches(manifest, "\"resultsSha256\""),
                    "run " + run + " retained result digests");
            assertEquals(
                    BASELINE_RUNS,
                    countMatches(manifest, "\"rawOutputSha256\""),
                    "run " + run + " retained raw-output digests");
            for (String hex : matches(manifest, "\"(?:resultsSha256|rawOutputSha256)\":\"([^\"]+)\"")) {
                assertTrue(Pattern.compile("[0-9a-f]{64}").matcher(hex).matches(), "SHA-256 digest: " + hex);
            }
        }
    }

    @Test
    void finalEvidenceDocumentNamesBaselinesQualificationAndWindowsRun() throws IOException {
        String document = Files.readString(repositoryDirectory().resolve("docs/testing/final-evidence.md"));

        for (int run = 1; run <= BASELINE_RUNS; run++) {
            assertTrue(
                    document.contains("benchmark-baselines/run-" + run + "/benchmark-full-evidence.json"),
                    "final evidence must name baseline run " + run);
        }
        assertTrue(document.contains("0f41d92"), "final evidence must name the qualified-trial revision");
        assertTrue(document.contains("49646838536"), "final evidence must name the Windows CI run");
        assertTrue(document.contains("./gradlew clean acceptance"), "final evidence must name the clean gate");
        assertTrue(document.contains("./gradlew qualifiedAcceptance"), "final evidence must name the qualified gate");
        assertTrue(document.contains("./gradlew benchmarkFull"), "final evidence must name the Full bundle command");
    }

    private static String fixtureIdentity() throws IOException {
        Path fixture = repositoryDirectory().resolve(
                "ozimdb-benchmarks/src/benchmark/java/org/ozimdb/benchmarks/BenchmarkFixture.java");
        Matcher matcher = Pattern.compile("FIXTURE_IDENTITY\\s*=\\s*\"([^\"]+)\"")
                .matcher(Files.readString(fixture));
        assertTrue(matcher.find(), "BenchmarkFixture must declare FIXTURE_IDENTITY");
        return matcher.group(1);
    }

    private static String readRunFile(int run, String name) throws IOException {
        Path file = repositoryDirectory().resolve("docs/testing/benchmark-baselines/run-" + run + "/" + name);
        assertTrue(Files.isRegularFile(file), "retained baseline file must exist: " + file);
        return Files.readString(file);
    }

    private static String scenarioSection(String manifest) {
        int start = manifest.indexOf("\"scenarioGroups\"");
        int end = manifest.indexOf("\"schemaVersion\"", start);
        assertTrue(start >= 0 && end > start, "manifest must record scenarioGroups before schemaVersion");
        return manifest.substring(start, end);
    }

    private static String arrayText(String json, String name) {
        int start = json.indexOf("\"" + name + "\"");
        assertTrue(start >= 0, "manifest must record " + name);
        int arrayStart = json.indexOf('[', start);
        int arrayEnd = json.indexOf(']', arrayStart);
        assertTrue(arrayStart >= 0 && arrayEnd > arrayStart, name + " must be a non-empty array");
        return json.substring(arrayStart, arrayEnd + 1);
    }

    private static String modeEntries(String manifest, String mode) {
        Matcher matcher = Pattern.compile("\"" + mode + "\":(\\d+)").matcher(manifest);
        assertTrue(matcher.find(), "manifest must record entries for mode " + mode);
        return matcher.group(1);
    }

    private static int countMatches(String text, String literal) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(literal, index)) >= 0) {
            count++;
            index += literal.length();
        }
        return count;
    }

    private static java.util.List<String> matches(String text, String regex) {
        java.util.List<String> result = new java.util.ArrayList<>();
        Matcher matcher = Pattern.compile(regex).matcher(text);
        while (matcher.find()) {
            result.add(matcher.group(1));
        }
        return result;
    }

    private static String field(String json, String name) {
        Matcher matcher = Pattern.compile("\"" + Pattern.quote(name) + "\":\"?([^,\"\\]\\s}]+)\"?")
                .matcher(json);
        assertTrue(matcher.find(), "manifest must record " + name);
        return matcher.group(1);
    }

    private static Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", ".")).toAbsolutePath().normalize();
    }
}
