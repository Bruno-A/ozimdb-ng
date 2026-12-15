package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.buildsupport.NamedModules;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the CLI routing, stream discipline, and exit codes (ticket 26) by
 * running {@code ozimdb.cli} as a real subprocess on the module path.
 *
 * <p>Every invocation asserts all three channels exactly: the exit code, the
 * full standard output, and the full standard error. Expected reports are
 * built from the contracts and independent segment/manifest parses, never
 * from the CLI output under test. The Windows cases fake {@code os.name} in
 * the child JVM on this Linux host: they prove the fail-fast code paths, not
 * real Windows execution.</p>
 */
class CliAcceptanceTest {

    private static final String MAIN = "org.ozim.db.cli.Main";
    private static final String SEGMENT = "mutations/segment-0000000000000001.log";
    private static final String FIXTURE_KEY_ID = "fixture-key";
    private static final String WRONG_UUID = "123e4567-e89b-12d3-a456-426614174000";

    @TempDir
    static Path workspace;

    private static Map<IntegrityMode, Path> genesisDatabases;
    private static Map<IntegrityMode, Path> richDatabases;
    private static Path fixturePublicPem;
    private static Path fixturePrivatePem;
    private static Path rsaPublicPem;
    private static Path rsaPrivatePem;
    private static Path malformedPem;

    @BeforeAll
    static void buildDatabases() throws Exception {
        ApplicationFixtureModes.runAll(
                workspace,
                workspace.resolve("cli-genesis"),
                (space, directory, options) -> runHistory(space, directory.resolve("database"), options),
                "scenario=build",
                "genesisOnly=true");
        genesisDatabases = new EnumMap<>(IntegrityMode.class);
        for (IntegrityMode mode : IntegrityModes.ALL) {
            genesisDatabases.put(mode, workspace.resolve("cli-genesis").resolve(mode.name()).resolve("database"));
        }
        ApplicationFixtureModes.runAll(
                workspace,
                workspace.resolve("cli-rich"),
                (space, directory, options) -> runOffline(space, directory, options),
                "scenario=build");
        richDatabases = new EnumMap<>(IntegrityMode.class);
        for (IntegrityMode mode : IntegrityModes.ALL) {
            richDatabases.put(mode, workspace.resolve("cli-rich").resolve(mode.name()));
        }
        writeKeyFiles();
    }

    // ---- verify ----

    @Test
    void verifyGenesisReportsAreByteExactInEveryMode() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = genesisDatabases.get(mode);
            List<String> arguments = new ArrayList<>(List.of("verify", database.toString()));
            if (mode == IntegrityMode.SIGNED_HASH_CHAIN) {
                arguments.add("--verification-key");
                arguments.add(FIXTURE_KEY_ID + "=" + fixturePublicPem);
            }
            ModulePathProcess.SeparatedResult result = runCli(arguments);
            assertRun(result, 0, expectedGenesisReport(mode, database) + "\n", "", mode.name());
        }
    }

    @Test
    void verifyRichStdoutMatchesTheExportEmbeddedReportExactly() throws Exception {
        Path database = richDatabases.get(IntegrityMode.HASH_CHAIN);
        ModulePathProcess.SeparatedResult verified = runCli(List.of("verify", database.toString()));
        assertEquals(0, verified.exitCode(), verified.stderr());
        assertEquals("", verified.stderr());
        Path output = workspace.resolve("rich-verify-export.json");
        ModulePathProcess.SeparatedResult exported = runCli(List.of(
                "export", database.toString(), "--transaction-id", "7", "--output", output.toString()));
        assertRun(exported, 0, "", "");
        String exportedText = Files.readString(output);
        assertTrue(
                exportedText.contains("\"verification\":" + verified.stdout().strip()),
                "verify stdout must be the export verification object byte for byte");
        assertTrue(verified.stdout().startsWith(
                "{\"schemaVersion\":1,\"status\":\"VALID\",\"authenticity\":\"NOT_PROVIDED\","
                        + "\"integrityMode\":\"HASH_CHAIN\",\"databaseUuid\":\""));
    }

    @Test
    void verifyWithExpectedUuidAndTrustedKeySucceeds() throws Exception {
        Path database = genesisDatabases.get(IntegrityMode.SIGNED_HASH_CHAIN);
        UUID uuid = ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid();
        ModulePathProcess.SeparatedResult result = runCli(List.of(
                "verify", database.toString(),
                "--expect-uuid", uuid.toString(),
                "--verification-key", FIXTURE_KEY_ID + "=" + fixturePublicPem));
        assertRun(result, 0, expectedGenesisReport(IntegrityMode.SIGNED_HASH_CHAIN, database) + "\n", "");
    }

    @Test
    void failedVerifyStillEmitsItsUnverifiableReport() throws Exception {
        Path database = genesisDatabases.get(IntegrityMode.SIGNED_HASH_CHAIN);
        UUID uuid = ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid();
        String expected = "{\"schemaVersion\":1,\"status\":\"UNVERIFIABLE\",\"authenticity\":\"NOT_PROVIDED\","
                + "\"integrityMode\":\"SIGNED_HASH_CHAIN\",\"databaseUuid\":\"" + uuid + "\","
                + "\"checkpointSequence\":1,\"verifiedThroughTransactionId\":null,\"chainHead\":null,"
                + "\"counts\":{\"transactions\":0,\"mutationRecords\":0,\"segments\":0,\"checkpoints\":0},"
                + "\"warnings\":[],\"ignoredUnpublishedCheckpoints\":[],"
                + "\"firstFailure\":{\"code\":\"MISSING_TRUST_CONFIGURATION\",\"phase\":\"CONFIGURATION\","
                + "\"artifact\":null,\"byteOffset\":null,\"segmentSequence\":null,\"recordTypeId\":null,"
                + "\"transactionId\":null,\"checkpointSequence\":null,\"keyId\":null,"
                + "\"expected\":null,\"actual\":null}}";
        ModulePathProcess.SeparatedResult result = runCli(List.of("verify", database.toString()));
        assertRun(result, 3, expected + "\n",
                "ozimdb verify: VERIFICATION_FAILED: source failed verification; "
                        + "see the verification report on stdout\n");
    }

    @Test
    void failedVerifyStillEmitsItsInvalidReportOnUuidMismatch() throws Exception {
        Path database = genesisDatabases.get(IntegrityMode.HASH_CHAIN);
        UUID uuid = ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid();
        String expected = "{\"schemaVersion\":1,\"status\":\"INVALID\",\"authenticity\":\"NOT_PROVIDED\","
                + "\"integrityMode\":\"HASH_CHAIN\",\"databaseUuid\":\"" + uuid + "\","
                + "\"checkpointSequence\":1,\"verifiedThroughTransactionId\":null,\"chainHead\":null,"
                + "\"counts\":{\"transactions\":0,\"mutationRecords\":0,\"segments\":0,\"checkpoints\":0},"
                + "\"warnings\":[],\"ignoredUnpublishedCheckpoints\":[],"
                + "\"firstFailure\":{\"code\":\"DATABASE_UUID_MISMATCH\",\"phase\":\"MANIFEST\","
                + "\"artifact\":\"MANIFEST\",\"byteOffset\":null,\"segmentSequence\":null,\"recordTypeId\":null,"
                + "\"transactionId\":null,\"checkpointSequence\":1,\"keyId\":null,"
                + "\"expected\":\"" + WRONG_UUID + "\",\"actual\":\"" + uuid + "\"}}";
        ModulePathProcess.SeparatedResult result = runCli(List.of(
                "verify", database.toString(), "--expect-uuid", WRONG_UUID));
        assertRun(result, 3, expected + "\n",
                "ozimdb verify: VERIFICATION_FAILED: source failed verification; "
                        + "see the verification report on stdout\n");
    }

    @Test
    void verifyOfLiveSourceFailsSourceBusyWithoutAReport() throws Exception {
        Path database = copyOf("busy", richDatabases.get(IntegrityMode.HASH_CHAIN));
        try (ModulePathProcess.Running holder =
                     LeaseFixture.start(workspace, database, IntegrityMode.HASH_CHAIN, "hold", "60000")) {
            assertTrue(holder.awaitLine("held=true", 30_000), "the holder must own the lease");
            ModulePathProcess.SeparatedResult result = runCli(List.of("verify", database.toString()));
            assertRun(result, 3, "",
                    "ozimdb verify: SOURCE_BUSY: source is in use; close it and retry\n");
        }
    }

    // ---- usage ----

    @Test
    void commandAndPositionalUsageErrorsAreExact() throws Exception {
        assertUsage(List.of(), "missing command");
        assertUsage(List.of("frobnicate"), "unknown command: frobnicate");
        assertUsage(List.of("verify"), "missing source argument");
        assertUsage(List.of("verify", "a", "b"), "unexpected argument: b");
        assertUsage(List.of("export"), "missing source argument");
        assertUsage(List.of("restore"), "missing source argument");
        assertUsage(List.of("restore", "only-source"), "missing destination argument");
        assertUsage(List.of("restore", "a", "b", "c"), "unexpected argument: c");
    }

    @Test
    void optionUsageErrorsAreExact() throws Exception {
        String source = genesisDatabases.get(IntegrityMode.HASH_CHAIN).toString();
        assertUsage(List.of("verify", source, "--bogus"), "unknown option: --bogus");
        assertUsage(List.of("verify", source, "--output"), "option not allowed for verify: --output");
        assertUsage(List.of("verify", source, "--transaction-id", "1"),
                "option not allowed for verify: --transaction-id");
        assertUsage(List.of("export", source, "--integrity-mode", "NONE"),
                "option not allowed for export: --integrity-mode");
        assertUsage(List.of("restore", source, "dest", "--output", "x"),
                "option not allowed for restore: --output");
        assertUsage(List.of("export", source, "--transaction-id", "1", "--output"),
                "missing value for --output");
        assertUsage(List.of("export", source, "--transaction-id", "1",
                        "--output", "a", "--output", "b"),
                "duplicate option: --output");
        assertUsage(List.of("export", source, "--transaction-id", "1"),
                "missing required option: --output");
        assertUsage(List.of("export", source, "--output", "a"),
                "exactly one of --transaction-id or --at is required");
        assertUsage(List.of("restore", source, "dest"),
                "exactly one of --transaction-id or --at is required");
        assertUsage(List.of("export", source, "--transaction-id", "1", "--at", "2026-01-01T00:00:00Z",
                        "--output", "a"),
                "--transaction-id and --at are mutually exclusive");
        assertUsage(List.of("restore", source, "dest", "--transaction-id", "1",
                        "--signing-key", "k=a", "--signing-key", "k=b"),
                "duplicate option: --signing-key");
    }

    @Test
    void malformedOptionValuesAreUsageErrors() throws Exception {
        String source = genesisDatabases.get(IntegrityMode.HASH_CHAIN).toString();
        assertUsage(List.of("export", source, "--transaction-id", "abc", "--output", "a"),
                "invalid --transaction-id: abc");
        assertUsage(List.of("export", source, "--transaction-id", "-1", "--output", "a"),
                "invalid --transaction-id: -1");
        assertUsage(List.of("export", source, "--transaction-id", "9999999999999999999999",
                        "--output", "a"),
                "invalid --transaction-id: 9999999999999999999999");
        assertUsage(List.of("export", source, "--at", "2026-01-01", "--output", "a"),
                "invalid --at: 2026-01-01");
        assertUsage(List.of("export", source, "--at", "2026-01-01T00:00:00+00:00", "--output", "a"),
                "invalid --at: 2026-01-01T00:00:00+00:00");
        assertUsage(List.of("export", source, "--at", "2026-01-01T00:00:00.1234567890Z", "--output", "a"),
                "invalid --at: 2026-01-01T00:00:00.1234567890Z");
        assertUsage(List.of("verify", source, "--expect-uuid", "not-a-uuid"),
                "invalid --expect-uuid: not-a-uuid");
        assertUsage(List.of("restore", source, "dest", "--transaction-id", "1",
                        "--integrity-mode", "BOGUS"),
                "invalid --integrity-mode: BOGUS");
        assertUsage(List.of("verify", source, "--verification-key", "no-equals-sign"),
                "invalid --verification-key: expected <key-id>=<path>");
        assertUsage(List.of("restore", source, "dest", "--transaction-id", "1",
                        "--signing-key", "no-equals-sign"),
                "invalid --signing-key: expected <key-id>=<path>");
    }

    // ---- export ----

    @Test
    void exportSuccessKeepsStdoutEmptyAndIsDeterministic() throws Exception {
        Path database = richDatabases.get(IntegrityMode.HASH_CHAIN);
        Path first = workspace.resolve("export-first.json");
        Path second = workspace.resolve("export-second.json");
        assertRun(runCli(List.of("export", database.toString(), "--transaction-id", "7",
                "--output", first.toString())), 0, "", "");
        assertRun(runCli(List.of("export", database.toString(), "--transaction-id", "7",
                "--output", second.toString())), 0, "", "");
        assertArrayEquals(Files.readAllBytes(first), Files.readAllBytes(second));
    }

    @Test
    void exportAtTimestampResolvesThroughTheSharedApi() throws Exception {
        Path database = richDatabases.get(IntegrityMode.HASH_CHAIN);
        SegmentView.Transaction second = committed(database, 2);
        Instant at = commitTimestamp(second.terminal());
        Path output = workspace.resolve("export-at.json");
        assertRun(runCli(List.of("export", database.toString(), "--at", at.toString(),
                "--output", output.toString())), 0, "", "");
        String text = Files.readString(output);
        assertTrue(text.contains("\"selection\":{\"kind\":\"TIMESTAMP\",\"instant\":\"" + at + "\"}"), text);
        assertTrue(text.contains("\"resolvedTransactionId\":\"2\""), text);
        Path genesis = workspace.resolve("export-at-genesis.json");
        assertRun(runCli(List.of("export", database.toString(), "--at", "1970-01-01T00:00:00Z",
                "--output", genesis.toString())), 0, "", "");
        assertTrue(Files.readString(genesis).contains("\"resolvedTransactionId\":\"0\""));
    }

    @Test
    void exportToExistingOutputFailsWithExit4AndLeavesItUntouched() throws Exception {
        Path database = richDatabases.get(IntegrityMode.HASH_CHAIN);
        Path output = workspace.resolve("export-exists.json");
        Files.writeString(output, "sentinel\n");
        assertRun(runCli(List.of("export", database.toString(), "--transaction-id", "1",
                        "--output", output.toString())),
                4, "", "ozimdb export: OUTPUT_EXISTS: output already exists; choose a new output path\n");
        assertEquals("sentinel\n", Files.readString(output));
    }

    @Test
    void exportToUnknownTargetFailsWithExit3AndCreatesNothing() throws Exception {
        Path database = richDatabases.get(IntegrityMode.HASH_CHAIN);
        Path parent = workspace.resolve("export-missing-target");
        Files.createDirectories(parent);
        Path output = parent.resolve("out.json");
        assertRun(runCli(List.of("export", database.toString(), "--transaction-id", "99",
                        "--output", output.toString())),
                3, "", "ozimdb export: TARGET_NOT_FOUND: target not found; "
                        + "check the transaction id or timestamp\n");
        assertEquals(List.of(), directoryNames(parent));
    }

    @Test
    void failedExportOfUnverifiableSourceEmitsNoDocument() throws Exception {
        Path database = genesisDatabases.get(IntegrityMode.SIGNED_HASH_CHAIN);
        Path parent = workspace.resolve("export-unverifiable");
        Files.createDirectories(parent);
        Path output = parent.resolve("out.json");
        assertRun(runCli(List.of("export", database.toString(), "--transaction-id", "0",
                        "--output", output.toString())),
                3, "", "ozimdb export: VERIFICATION_FAILED: source failed verification; "
                        + "see the verification report on stdout\n");
        assertEquals(List.of(), directoryNames(parent));
    }

    // ---- restore ----

    @Test
    void restoreGenesisReportIsByteExact() throws Exception {
        Path database = genesisDatabases.get(IntegrityMode.HASH_CHAIN);
        Path destination = workspace.resolve("restored-genesis").resolve("database");
        Files.createDirectories(destination.getParent());
        UUID uuid = ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid();
        String genesisHead = LogBytes.hex(LogBytes.sha256(
                LogBytes.domain("OZimDB/HashChainGenesis/v1"), LogBytes.uuidBytes(uuid)));
        String expected = "{\"schemaVersion\":1,\"kind\":\"OZimDB.RestoreResult\","
                + "\"sourceDatabaseUuid\":\"" + uuid + "\","
                + "\"requestedTarget\":{\"kind\":\"TRANSACTION\",\"transactionId\":\"0\"},"
                + "\"resolvedTarget\":{\"selection\":{\"kind\":\"TRANSACTION\",\"transactionId\":\"0\"},"
                + "\"resolvedTransactionId\":\"0\",\"commitTimestamp\":null,\"mutationCount\":null,"
                + "\"mutationDigest\":null,\"chainHead\":\"" + genesisHead + "\",\"signingKeyId\":null,"
                + "\"oidHighWater\":\"1\"},"
                + "\"sourceIntegrityMode\":\"HASH_CHAIN\",\"targetIntegrityMode\":\"HASH_CHAIN\","
                + "\"destination\":\"" + destination + "\","
                + "\"counts\":{\"schemas\":0,\"indexes\":0,\"objects\":0},\"oidHighWater\":\"1\","
                + "\"verification\":" + expectedGenesisReport(IntegrityMode.HASH_CHAIN, database) + "}";
        assertRun(runCli(List.of("restore", database.toString(), destination.toString(),
                "--transaction-id", "0")), 0, expected + "\n", "");
        assertRun(runCli(List.of("verify", destination.toString())), 0,
                expectedGenesisReport(IntegrityMode.HASH_CHAIN, destination) + "\n", "");
    }

    @Test
    void restoreRichPreservesStateAndReportsExactly() throws Exception {
        Path database = richDatabases.get(IntegrityMode.HASH_CHAIN);
        Path destination = workspace.resolve("restored-rich").resolve("database");
        Files.createDirectories(destination.getParent());
        ModulePathProcess.SeparatedResult result = runCli(List.of(
                "restore", database.toString(), destination.toString(), "--transaction-id", "1"));
        String expectedPrefix = expectedRestorePrefix(database, destination, IntegrityMode.HASH_CHAIN,
                IntegrityMode.HASH_CHAIN, 1, null);
        assertRun(result, 0, expectedPrefix + verifiedReportJson(database) + "}\n", "");
        ModulePathProcess.SeparatedResult verified = runCli(List.of("verify", destination.toString()));
        assertEquals(0, verified.exitCode(), verified.stderr());
        assertTrue(verified.stdout().contains("\"status\":\"VALID\""), verified.stdout());
        assertFalse(verified.stdout().contains(
                ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid().toString()),
                "the restored database carries a new identity");
    }

    @Test
    void restoreToNonEmptyDestinationFailsWithExit4WithoutResidue() throws Exception {
        Path database = richDatabases.get(IntegrityMode.HASH_CHAIN);
        Path parent = workspace.resolve("restored-nonempty");
        Path destination = parent.resolve("database");
        Files.createDirectories(destination);
        Files.writeString(destination.resolve("keep.txt"), "keep\n");
        assertRun(runCli(List.of("restore", database.toString(), destination.toString(),
                        "--transaction-id", "1")),
                4, "", "ozimdb restore: DESTINATION_NOT_EMPTY: destination is not an empty directory; "
                        + "choose an empty destination\n");
        assertEquals(List.of("keep.txt"), directoryNames(destination));
        assertEquals(List.of("database"), directoryNames(parent));
    }

    @Test
    void restoreToUnknownTargetFailsWithExit3AndCreatesNothing() throws Exception {
        Path database = richDatabases.get(IntegrityMode.HASH_CHAIN);
        Path parent = workspace.resolve("restored-missing-target");
        Files.createDirectories(parent);
        Path destination = parent.resolve("database");
        assertRun(runCli(List.of("restore", database.toString(), destination.toString(),
                        "--transaction-id", "99")),
                3, "", "ozimdb restore: TARGET_NOT_FOUND: target not found; "
                        + "check the transaction id or timestamp\n");
        assertEquals(List.of(), directoryNames(parent));
    }

    @Test
    void signedRestoreWithSigningKeySucceedsAndVerifies() throws Exception {
        Path database = richDatabases.get(IntegrityMode.SIGNED_HASH_CHAIN);
        Path destination = workspace.resolve("restored-signed").resolve("database");
        Files.createDirectories(destination.getParent());
        ModulePathProcess.SeparatedResult result = runCli(List.of(
                "restore", database.toString(), destination.toString(),
                "--transaction-id", "1",
                "--verification-key", FIXTURE_KEY_ID + "=" + fixturePublicPem,
                "--integrity-mode", "SIGNED_HASH_CHAIN",
                "--signing-key", FIXTURE_KEY_ID + "=" + fixturePrivatePem));
        String expectedPrefix = expectedRestorePrefix(database, destination,
                IntegrityMode.SIGNED_HASH_CHAIN, IntegrityMode.SIGNED_HASH_CHAIN, 1, FIXTURE_KEY_ID);
        assertRun(result, 0, expectedPrefix + verifiedReportJson(database, fixturePublicPem) + "}\n", "");
        ModulePathProcess.SeparatedResult verified = runCli(List.of(
                "verify", destination.toString(),
                "--verification-key", FIXTURE_KEY_ID + "=" + fixturePublicPem));
        assertEquals(0, verified.exitCode(), verified.stderr());
        assertTrue(verified.stdout().contains("\"authenticity\":\"VERIFIED\""), verified.stdout());
    }

    @Test
    void signedRestoreWithoutSignerFailsWithExit4() throws Exception {
        Path database = richDatabases.get(IntegrityMode.SIGNED_HASH_CHAIN);
        Path parent = workspace.resolve("restored-nosigner");
        Files.createDirectories(parent);
        Path destination = parent.resolve("database");
        assertRun(runCli(List.of(
                        "restore", database.toString(), destination.toString(),
                        "--transaction-id", "1",
                        "--verification-key", FIXTURE_KEY_ID + "=" + fixturePublicPem)),
                4, "", "ozimdb restore: DESTINATION_IO_ERROR: destination is not usable; "
                        + "check the destination path and signing key\n");
        assertEquals(List.of(), directoryNames(parent));
    }

    @Test
    void restoreIntegrityOverrideDowngradesExplicitly() throws Exception {
        Path database = richDatabases.get(IntegrityMode.HASH_CHAIN);
        Path destination = workspace.resolve("restored-downgrade").resolve("database");
        Files.createDirectories(destination.getParent());
        ModulePathProcess.SeparatedResult result = runCli(List.of(
                "restore", database.toString(), destination.toString(),
                "--transaction-id", "1", "--integrity-mode", "NONE"));
        assertEquals(0, result.exitCode(), result.stderr());
        assertEquals("", result.stderr());
        assertTrue(result.stdout().contains("\"targetIntegrityMode\":\"NONE\""), result.stdout());
        ModulePathProcess.SeparatedResult verified = runCli(List.of("verify", destination.toString()));
        assertEquals(0, verified.exitCode(), verified.stderr());
        assertTrue(verified.stdout().contains("\"integrityMode\":\"NONE\""), verified.stdout());
        assertTrue(verified.stdout().contains("\"chainHead\":null"), verified.stdout());
    }

    // ---- key files ----

    @Test
    void malformedDuplicateAndNonEd25519KeysFailClosed() throws Exception {
        Path signed = genesisDatabases.get(IntegrityMode.SIGNED_HASH_CHAIN);
        assertRun(runCli(List.of("verify", signed.toString(),
                        "--verification-key", FIXTURE_KEY_ID + "=" + malformedPem)),
                3, "", "ozimdb verify: invalid key configuration: malformed PEM in "
                        + "verification key file: " + malformedPem + "\n");
        assertRun(runCli(List.of("verify", signed.toString(),
                        "--verification-key", FIXTURE_KEY_ID + "=" + rsaPublicPem)),
                3, "", "ozimdb verify: invalid key configuration: verification key is not Ed25519: "
                        + rsaPublicPem + "\n");
        assertRun(runCli(List.of("verify", signed.toString(),
                        "--verification-key", FIXTURE_KEY_ID + "=" + fixturePublicPem,
                        "--verification-key", FIXTURE_KEY_ID + "=" + fixturePublicPem)),
                3, "", "ozimdb verify: invalid key configuration: duplicate verification key id: "
                        + FIXTURE_KEY_ID + "\n");
        Path missing = workspace.resolve("keys").resolve("absent.pem");
        assertRun(runCli(List.of("verify", signed.toString(),
                        "--verification-key", FIXTURE_KEY_ID + "=" + missing)),
                3, "", "ozimdb verify: invalid key configuration: cannot read verification key file: "
                        + missing + "\n");
    }

    @Test
    void malformedSigningKeyFailsClosedBeforeAnyDestinationWork() throws Exception {
        Path database = richDatabases.get(IntegrityMode.SIGNED_HASH_CHAIN);
        Path parent = workspace.resolve("restored-badsigner");
        Files.createDirectories(parent);
        Path destination = parent.resolve("database");
        assertRun(runCli(List.of(
                        "restore", database.toString(), destination.toString(),
                        "--transaction-id", "1",
                        "--verification-key", FIXTURE_KEY_ID + "=" + fixturePublicPem,
                        "--integrity-mode", "SIGNED_HASH_CHAIN",
                        "--signing-key", FIXTURE_KEY_ID + "=" + malformedPem)),
                3, "", "ozimdb restore: invalid key configuration: malformed PEM in "
                        + "signing key file: " + malformedPem + "\n");
        assertRun(runCli(List.of(
                        "restore", database.toString(), destination.toString(),
                        "--transaction-id", "1",
                        "--verification-key", FIXTURE_KEY_ID + "=" + fixturePublicPem,
                        "--integrity-mode", "SIGNED_HASH_CHAIN",
                        "--signing-key", FIXTURE_KEY_ID + "=" + rsaPrivatePem)),
                3, "", "ozimdb restore: invalid key configuration: signing key is not Ed25519: "
                        + rsaPrivatePem + "\n");
        assertEquals(List.of(), directoryNames(parent));
    }

    // ---- internal failure ----

    @Test
    void missingEngineProviderIsAnInternalFailure() throws Exception {
        Path database = genesisDatabases.get(IntegrityMode.HASH_CHAIN);
        ModulePathProcess.SeparatedResult result = ModulePathProcess.runSeparatedClassPath(
                List.of(NamedModules.artifact("ozimdb-api")),
                List.of(NamedModules.artifact("ozimdb-cli")),
                MAIN,
                List.of("verify", database.toString()),
                List.of());
        assertRun(result, 1, "", "ozimdb verify: internal failure: ConfigurationException\n");
    }

    // ---- Windows posture under a faked os.name (Linux host; code paths only) ----

    @Test
    void windowsReadOnlyVerifySucceedsWithoutTouchingTheSource() throws Exception {
        Path database = copyOf("windows-verify", genesisDatabases.get(IntegrityMode.HASH_CHAIN));
        Map<String, String> before = snapshot(database);
        ModulePathProcess.SeparatedResult result = runCliWindows(
                List.of("verify", database.toString()));
        assertRun(result, 0, expectedGenesisReport(IntegrityMode.HASH_CHAIN, database) + "\n", "");
        assertEquals(before, snapshot(database));
    }

    @Test
    void windowsExportFailsFastBeforeCreatingAnything() throws Exception {
        Path database = genesisDatabases.get(IntegrityMode.HASH_CHAIN);
        Path parent = workspace.resolve("windows-export");
        Files.createDirectories(parent);
        Path output = parent.resolve("out.json");
        assertRun(runCliWindows(List.of("export", database.toString(), "--transaction-id", "0",
                        "--output", output.toString())),
                4, "", "ozimdb export: DURABILITY_UNSUPPORTED: durable publication is not "
                        + "supported on this platform\n");
        assertEquals(List.of(), directoryNames(parent));
    }

    @Test
    void windowsRestoreFailsFastBeforeCreatingAnything() throws Exception {
        Path database = genesisDatabases.get(IntegrityMode.HASH_CHAIN);
        Path parent = workspace.resolve("windows-restore");
        Files.createDirectories(parent);
        Path destination = parent.resolve("database");
        assertRun(runCliWindows(List.of("restore", database.toString(), destination.toString(),
                        "--transaction-id", "0")),
                4, "", "ozimdb restore: DURABILITY_UNSUPPORTED: durable publication is not "
                        + "supported on this platform\n");
        assertEquals(List.of(), directoryNames(parent));
    }

    // ---- helpers ----

    private static ModulePathProcess.SeparatedResult runCli(List<String> arguments)
            throws IOException, InterruptedException {
        return ModulePathProcess.runSeparated(
                NamedModules.allArtifacts(), "ozimdb.cli", MAIN, arguments, List.of());
    }

    private static ModulePathProcess.SeparatedResult runCliWindows(List<String> arguments)
            throws IOException, InterruptedException {
        return ModulePathProcess.runSeparated(
                NamedModules.allArtifacts(), "ozimdb.cli", MAIN, arguments,
                List.of("-Dos.name=Windows 11"));
    }

    private static void assertRun(
            ModulePathProcess.SeparatedResult result, int exitCode, String stdout, String stderr) {
        assertRun(result, exitCode, stdout, stderr, null);
    }

    private static void assertRun(
            ModulePathProcess.SeparatedResult result, int exitCode, String stdout, String stderr,
            String context) {
        String where = context == null ? "" : context + ": ";
        assertEquals(exitCode, result.exitCode(),
                where + "exit code; stdout was: " + result.stdout() + "; stderr was: " + result.stderr());
        assertEquals(stdout, result.stdout(), where + "stdout");
        assertEquals(stderr, result.stderr(), where + "stderr");
    }

    private static void assertUsage(List<String> arguments, String detail) throws Exception {
        assertRun(runCli(arguments), 2, "", "ozimdb: usage error: " + detail + "\n");
    }

    private static String expectedGenesisReport(IntegrityMode mode, Path database) throws Exception {
        UUID uuid = ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid();
        String chainHead = mode == IntegrityMode.NONE
                ? "null"
                : "\"" + LogBytes.hex(LogBytes.sha256(
                        LogBytes.domain("OZimDB/HashChainGenesis/v1"), LogBytes.uuidBytes(uuid))) + "\"";
        String authenticity = mode == IntegrityMode.SIGNED_HASH_CHAIN ? "VERIFIED" : "NOT_PROVIDED";
        return "{\"schemaVersion\":1,\"status\":\"VALID\",\"authenticity\":\"" + authenticity + "\","
                + "\"integrityMode\":\"" + mode.name() + "\",\"databaseUuid\":\"" + uuid + "\","
                + "\"checkpointSequence\":1,\"verifiedThroughTransactionId\":0,\"chainHead\":" + chainHead + ","
                + "\"counts\":{\"transactions\":0,\"mutationRecords\":0,\"segments\":0,\"checkpoints\":1},"
                + "\"warnings\":[],\"ignoredUnpublishedCheckpoints\":[],\"firstFailure\":null}";
    }

    private static String verifiedReportJson(Path database) throws Exception {
        ModulePathProcess.SeparatedResult verified = runCli(List.of("verify", database.toString()));
        assertRun(verified, 0, verified.stdout(), "");
        return verified.stdout().strip();
    }

    private static String verifiedReportJson(Path database, Path publicPem) throws Exception {
        ModulePathProcess.SeparatedResult verified = runCli(List.of(
                "verify", database.toString(),
                "--verification-key", FIXTURE_KEY_ID + "=" + publicPem));
        assertEquals(0, verified.exitCode(), verified.stderr());
        assertEquals("", verified.stderr());
        return verified.stdout().strip();
    }

    private static String expectedRestorePrefix(
            Path database, Path destination, IntegrityMode sourceMode, IntegrityMode targetMode,
            long transactionId, String signingKeyId) throws Exception {
        UUID uuid = ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid();
        SegmentView.Transaction transaction = committed(database, transactionId);
        String chainHead = sourceMode == IntegrityMode.NONE
                ? "null"
                : "\"" + LogBytes.hex(commitChainHead(transaction.terminal())) + "\"";
        String signing = signingKeyId == null ? "null" : "\"" + signingKeyId + "\"";
        long oidHighWater = transactionId == 1 ? 3 : 1;
        int objects = transactionId == 1 ? 2 : 0;
        return "{\"schemaVersion\":1,\"kind\":\"OZimDB.RestoreResult\","
                + "\"sourceDatabaseUuid\":\"" + uuid + "\","
                + "\"requestedTarget\":{\"kind\":\"TRANSACTION\",\"transactionId\":\"" + transactionId + "\"},"
                + "\"resolvedTarget\":{\"selection\":{\"kind\":\"TRANSACTION\",\"transactionId\":\""
                + transactionId + "\"},"
                + "\"resolvedTransactionId\":\"" + transactionId + "\","
                + "\"commitTimestamp\":\"" + commitTimestamp(transaction.terminal()) + "\","
                + "\"mutationCount\":" + transaction.mutations().size() + ","
                + "\"mutationDigest\":\"" + LogBytes.hex(commitDigest(transaction.terminal())) + "\","
                + "\"chainHead\":" + chainHead + ",\"signingKeyId\":" + signing + ","
                + "\"oidHighWater\":\"" + oidHighWater + "\"},"
                + "\"sourceIntegrityMode\":\"" + sourceMode.name() + "\","
                + "\"targetIntegrityMode\":\"" + targetMode.name() + "\","
                + "\"destination\":\"" + destination + "\","
                + "\"counts\":{\"schemas\":1,\"indexes\":0,\"objects\":" + objects + "},"
                + "\"oidHighWater\":\"" + oidHighWater + "\","
                + "\"verification\":";
    }

    private static SegmentView.Transaction committed(Path database, long transactionId) throws Exception {
        SegmentView view = SegmentView.parse(Files.readAllBytes(database.resolve(SEGMENT)));
        return view.transactions().stream()
                .filter(transaction -> transaction.transactionId() == transactionId
                        && transaction.terminal().isCommit())
                .findFirst()
                .orElseThrow(() -> new AssertionError("missing commit " + transactionId));
    }

    private static Instant commitTimestamp(SegmentView.Frame commit) {
        byte[] payload = commit.payload();
        long epoch = ByteBuffer.wrap(payload).getLong(4);
        int nano = ByteBuffer.wrap(payload).getInt(12);
        return Instant.ofEpochSecond(epoch, nano);
    }

    private static byte[] commitDigest(SegmentView.Frame commit) {
        return LogBytes.slice(commit.payload(), 20, 32);
    }

    private static byte[] commitChainHead(SegmentView.Frame commit) {
        byte[] payload = commit.payload();
        int length = (int) LogBytes.u32(payload, 52);
        return LogBytes.slice(LogBytes.slice(payload, 56, length), 38, 32);
    }

    private static List<String> directoryNames(Path directory) throws IOException {
        try (var stream = Files.list(directory)) {
            return stream.map(entry -> entry.getFileName().toString()).sorted().toList();
        }
    }

    private static Map<String, String> snapshot(Path database) throws IOException {
        Map<String, String> files = new TreeMap<>();
        try (var stream = Files.walk(database)) {
            for (Path file : stream.filter(Files::isRegularFile).toList()) {
                files.put(
                        database.relativize(file).toString().replace('\\', '/'),
                        LogBytes.hex(LogBytes.sha256(Files.readAllBytes(file))));
            }
        }
        return files;
    }

    private static Path copyOf(String name, Path source) throws IOException {
        Path target = workspace.resolve("cases").resolve(name).resolve("database");
        Files.createDirectories(target.getParent());
        try (var stream = Files.walk(source)) {
            for (Path file : stream.toList()) {
                Path destination = target.resolve(source.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(destination);
                } else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(file, destination);
                }
            }
        }
        return target;
    }

    private static void writeKeyFiles() throws Exception {
        Path keys = workspace.resolve("keys");
        Files.createDirectories(keys);
        // The shared fixed fixture signing key (RFC 8032 vector 1), so the PEM
        // files the CLI trusts are the very keys the fixture databases were
        // signed with. See SigningKeySource.
        fixturePublicPem = keys.resolve("fixture-public.pem");
        Files.writeString(fixturePublicPem, pem("PUBLIC KEY", LogBytes.unhex(
                "302a300506032b6570032100"
                        + "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a")));
        fixturePrivatePem = keys.resolve("fixture-private.pem");
        Files.writeString(fixturePrivatePem, pem("PRIVATE KEY", LogBytes.unhex(
                "302e020100300506032b657004220420"
                        + "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60")));
        KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
        rsa.initialize(2048);
        KeyPair rsaPair = rsa.generateKeyPair();
        rsaPublicPem = keys.resolve("rsa-public.pem");
        Files.writeString(rsaPublicPem, pem("PUBLIC KEY", rsaPair.getPublic().getEncoded()));
        rsaPrivatePem = keys.resolve("rsa-private.pem");
        Files.writeString(rsaPrivatePem, pem("PRIVATE KEY", rsaPair.getPrivate().getEncoded()));
        malformedPem = keys.resolve("malformed.pem");
        Files.writeString(malformedPem,
                "-----BEGIN PUBLIC KEY-----\nnot!base64!\n-----END PUBLIC KEY-----\n");
    }

    private static String pem(String label, byte[] der) {
        String body = Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(der);
        return "-----BEGIN " + label + "-----\n" + body + "\n-----END " + label + "-----\n";
    }

    private static ModulePathProcess.Result runHistory(Path space, Path directory, String... options) {
        return ClassPathFixture.run(
                space,
                "full-history",
                FullHistoryFixtureSources.mainClass(),
                FullHistoryFixtureSources::sources,
                directory,
                options);
    }

    private static ModulePathProcess.Result runOffline(Path space, Path directory, String... options) {
        return ClassPathFixture.run(
                space,
                "offline-history",
                OfflineHistoryFixtureSources.mainClass(),
                OfflineHistoryFixtureSources::sources,
                directory,
                options);
    }
}
