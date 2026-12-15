package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.CRC32C;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves deterministic canonical JSON export (ticket 24) through
 * {@code OfflineHistory.export} in a child JVM.
 *
 * <p>The genesis-only document is asserted byte-for-byte against a literal
 * built from the contract; the rich document is asserted against independently
 * parsed segment metadata and contract-literal value nodes. Failure cases
 * assert that no output document and no temporary residue remain.</p>
 */
class OfflineExportAcceptanceTest {

    private static final String SEGMENT = "mutations/segment-0000000000000001.log";

    @TempDir
    static Path workspace;

    private static Map<IntegrityMode, Path> databases;
    private static Map<IntegrityMode, Path> genesisDatabases;

    @BeforeAll
    static void buildDatabases() throws Exception {
        ApplicationFixtureModes.runAll(
                workspace,
                workspace.resolve("built"),
                (space, directory, options) -> runOffline(space, directory, options),
                "scenario=build");
        databases = new EnumMap<>(IntegrityMode.class);
        for (IntegrityMode mode : IntegrityModes.ALL) {
            databases.put(mode, workspace.resolve("built").resolve(mode.name()));
        }
        ApplicationFixtureModes.runAll(
                workspace,
                workspace.resolve("genesis-only"),
                (space, directory, options) -> runOffline(space, directory, options),
                "scenario=build",
                "genesisOnly=true");
        genesisDatabases = new EnumMap<>(IntegrityMode.class);
        for (IntegrityMode mode : IntegrityModes.ALL) {
            genesisDatabases.put(mode, workspace.resolve("genesis-only").resolve(mode.name()));
        }
    }

    @Test
    void genesisExportIsByteExactInEveryMode() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = genesisDatabases.get(mode);
            UUID uuid = ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid();
            Path output = workspace.resolve("genesis-" + mode + ".json");
            ModulePathProcess.Result result = runOffline(
                    workspace, database, "scenario=export", "mode=" + mode.name(), "tx=0",
                    "output=" + output);
            assertEquals("exported", result.property("outcome"), mode + ":\n" + result.output());
            byte[] bytes = Files.readAllBytes(output);
            assertTrue(bytes.length > 0 && bytes[0] != (byte) 0xEF, "No UTF-8 BOM in " + mode);
            String chainHead = mode == IntegrityMode.NONE
                    ? "null"
                    : "\"" + LogBytes.hex(LogBytes.sha256(
                            LogBytes.domain("OZimDB/HashChainGenesis/v1"), LogBytes.uuidBytes(uuid))) + "\"";
            String authenticity = mode == IntegrityMode.SIGNED_HASH_CHAIN ? "VERIFIED" : "NOT_PROVIDED";
            String expected = "{\"schemaVersion\":1,\"kind\":\"OZimDB.HistoricalState\","
                    + "\"source\":{\"databaseUuid\":\"" + uuid + "\",\"integrityMode\":\"" + mode.name() + "\"},"
                    + "\"target\":{\"selection\":{\"kind\":\"TRANSACTION\",\"transactionId\":\"0\"},"
                    + "\"resolvedTransactionId\":\"0\",\"commitTimestamp\":null,\"mutationCount\":null,"
                    + "\"mutationDigest\":null,\"chainHead\":" + chainHead + ",\"signingKeyId\":null,"
                    + "\"oidHighWater\":\"1\"},"
                    + "\"verification\":{\"schemaVersion\":1,\"status\":\"VALID\",\"authenticity\":\""
                    + authenticity + "\",\"integrityMode\":\"" + mode.name() + "\",\"databaseUuid\":\"" + uuid
                    + "\",\"checkpointSequence\":1,\"verifiedThroughTransactionId\":0,\"chainHead\":" + chainHead
                    + ",\"counts\":{\"transactions\":0,\"mutationRecords\":0,\"segments\":0,\"checkpoints\":1},"
                    + "\"warnings\":[],\"ignoredUnpublishedCheckpoints\":[],\"firstFailure\":null},"
                    + "\"schemas\":{\"descriptors\":[],\"bindings\":[],\"migrationPaths\":[]},"
                    + "\"indexes\":[],\"objects\":[]}\n";
            assertArrayEquals(
                    expected.getBytes(StandardCharsets.UTF_8), bytes, "Genesis export bytes in " + mode);
        }
    }

    @Test
    void richExportIsCanonicalDeterministicAndComplete() throws Exception {
        Path database = databases.get(IntegrityMode.HASH_CHAIN);
        Path first = workspace.resolve("rich-first.json");
        Path second = workspace.resolve("rich-second.json");
        ModulePathProcess.Result one = exportTo(database, IntegrityMode.HASH_CHAIN, "tx=7", first);
        assertEquals("exported", one.property("outcome"), one.output());
        ModulePathProcess.Result two = exportTo(database, IntegrityMode.HASH_CHAIN, "tx=7", second);
        assertEquals("exported", two.property("outcome"), two.output());
        byte[] bytes = Files.readAllBytes(first);
        assertArrayEquals(bytes, Files.readAllBytes(second), "Two exports of one target are byte-identical");
        String text = new String(bytes, StandardCharsets.UTF_8);
        assertTrue(bytes[0] != (byte) 0xEF, "No BOM");
        assertTrue(text.endsWith("]}\n") && !text.endsWith("\n\n"), "Exactly one trailing LF");
        assertTrue(
                text.startsWith("{\"schemaVersion\":1,\"kind\":\"OZimDB.HistoricalState\",\"source\":{"),
                text.substring(0, Math.min(120, text.length())));

        UUID uuid = ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid();
        SegmentView view = SegmentView.parse(Files.readAllBytes(database.resolve(SEGMENT)));
        SegmentView.Transaction head = view.transactions().stream()
                .filter(transaction -> transaction.terminal().isCommit())
                .reduce((left, right) -> right)
                .orElseThrow();
        Instant headTimestamp = commitTimestamp(head.terminal());
        assertContains(text, "\"databaseUuid\":\"" + uuid + "\"");
        assertContains(text, "\"integrityMode\":\"HASH_CHAIN\"");
        assertContains(
                text,
                "\"selection\":{\"kind\":\"TRANSACTION\",\"transactionId\":\"7\"},"
                        + "\"resolvedTransactionId\":\"7\","
                        + "\"commitTimestamp\":\"" + headTimestamp + "\","
                        + "\"mutationCount\":" + head.mutations().size() + ","
                        + "\"mutationDigest\":\"" + LogBytes.hex(commitDigest(head.terminal())) + "\","
                        + "\"chainHead\":\"" + LogBytes.hex(commitChainHead(head.terminal())) + "\","
                        + "\"signingKeyId\":null,\"oidHighWater\":\"10\"");
        long totalMutations = view.transactions().stream().mapToLong(t -> t.mutations().size()).sum();
        assertContains(
                text,
                "\"verification\":{\"schemaVersion\":1,\"status\":\"VALID\",\"authenticity\":\"NOT_PROVIDED\","
                        + "\"integrityMode\":\"HASH_CHAIN\",\"databaseUuid\":\"" + uuid
                        + "\",\"checkpointSequence\":5,\"verifiedThroughTransactionId\":7,\"chainHead\":\""
                        + LogBytes.hex(commitChainHead(head.terminal()))
                        + "\",\"counts\":{\"transactions\":7,\"mutationRecords\":" + totalMutations
                        + ",\"segments\":1,\"checkpoints\":1}");
        assertContains(text, "\"ignoredUnpublishedCheckpoints\":[");
        assertOrdered(
                text,
                "\"checkpoints/checkpoint-0000000000000002.bin\"",
                "\"checkpoints/checkpoint-0000000000000003.bin\"",
                "\"checkpoints/checkpoint-0000000000000004.bin\"");

        // Schema catalog: descriptors, bindings, migration paths.
        assertOrdered(
                text,
                "\"classId\":\"101\",\"schemaVersion\":1",
                "\"classId\":\"102\",\"schemaVersion\":1",
                "\"classId\":\"103\",\"schemaVersion\":1",
                "\"classId\":\"104\",\"schemaVersion\":1",
                "\"classId\":\"104\",\"schemaVersion\":2");
        assertContains(
                text,
                "\"superclassClassId\":null,\"javaBinaryName\":\"org.ozimdb.test.offline.Person\",\"fields\":["
                        + "{\"fieldId\":\"1\",\"name\":\"name\",\"type\":{\"kind\":\"STRING\"},"
                        + "\"adapterId\":null,\"adapterVersion\":null,\"enumNames\":null},"
                        + "{\"fieldId\":\"2\",\"name\":\"age\",\"type\":{\"kind\":\"PRIMITIVE\",\"name\":\"int\"},"
                        + "\"adapterId\":null,\"adapterVersion\":null,\"enumNames\":null}]");
        assertContains(text, "{\"kind\":\"REFERENCE\",\"targetClassId\":\"102\"}");
        assertContains(text, "{\"kind\":\"REFERENCE\",\"targetClassId\":\"101\"}");
        assertContains(text, "\"name\":\"money\",\"type\":{\"kind\":\"OPAQUE\"},\"adapterId\":\"money\","
                + "\"adapterVersion\":1,\"enumNames\":null");
        assertContains(text, "\"name\":\"shade\",\"type\":{\"kind\":\"ENUM\"},\"adapterId\":null,"
                + "\"adapterVersion\":null,\"enumNames\":[\"BLUE\",\"GREEN\",\"RED\"]");
        assertContains(text, "\"bindings\":[{\"classId\":\"101\",\"schemaVersion\":1,"
                + "\"javaBinaryName\":\"org.ozimdb.test.offline.Person\"}");
        assertContains(text, "{\"classId\":\"104\",\"schemaVersion\":2,"
                + "\"javaBinaryName\":\"org.ozimdb.test.offline.CounterV2\"}");
        assertContains(text, "\"migrationPaths\":[{\"classId\":\"104\",\"fromVersion\":1,\"toVersion\":2,"
                + "\"steps\":[{\"upcasterId\":\"counter-1-2\",\"fromVersion\":1,\"toVersion\":2}]}]");

        // Index catalog.
        assertEquals(3, occurrences(text, "\"unique\":false"));
        assertContains(text, "\"kind\":\"SINGLE_FIELD\",\"fieldIds\":[\"1\"],\"unique\":false,\"tokenizerId\":null");
        assertContains(text, "\"kind\":\"COMPOSITE\",\"fieldIds\":[\"1\",\"2\"],\"unique\":false,"
                + "\"tokenizerId\":null");
        assertContains(text, "\"kind\":\"FULL_TEXT\",\"fieldIds\":[\"1\"],\"unique\":false,"
                + "\"tokenizerId\":\"unicode\"");
        assertOrdered(text, "\"indexId\":\"1\"", "\"indexId\":\"2\"", "\"indexId\":\"3\"");

        // Objects and the closed value grammar.
        assertContains(text, "{\"oid\":\"1\",\"classId\":\"101\",\"schemaVersion\":1,\"fields\":["
                + "{\"fieldId\":\"1\",\"value\":{\"type\":\"STRING\",\"value\":\"A0\"}},"
                + "{\"fieldId\":\"2\",\"value\":{\"type\":\"INT\",\"value\":\"1\"}}]}");
        assertContains(text, "{\"type\":\"OID_REFERENCE\",\"value\":\"3\"}");
        assertContains(text, "{\"type\":\"OID_REFERENCE\",\"value\":\"1\"}");
        assertFalse(text.contains("\"oid\":\"9\""), "The deleted standalone person is absent");
        assertContains(text, "{\"type\":\"BOOLEAN\",\"value\":true}");
        assertContains(text, "{\"type\":\"BYTE\",\"value\":\"-5\"}");
        assertContains(text, "{\"type\":\"SHORT\",\"value\":\"32000\"}");
        assertContains(text, "{\"type\":\"LONG\",\"value\":\"1234567890123\"}");
        assertContains(text, "{\"type\":\"FLOAT\",\"value\":\"1.5\"}");
        assertContains(text, "{\"type\":\"DOUBLE\",\"value\":\"NaN\"}");
        assertContains(text, "{\"type\":\"CHAR\",\"value\":\"Z\"}");
        String expectedText = "h\u00e9llo \\\"q\\\" \\\\ \\n\\t \u20ac";
        assertContains(text, "{\"type\":\"STRING\",\"value\":\"" + expectedText + "\"}");
        assertContains(text, "{\"type\":\"BIG_DECIMAL\",\"value\":\"123.4500\"}");
        assertContains(text, "{\"type\":\"BIG_INTEGER\",\"value\":\"123456789012345678901234567890\"}");
        assertContains(text, "{\"type\":\"UUID\",\"value\":\"123e4567-e89b-12d3-a456-426614174000\"}");
        assertContains(text, "{\"type\":\"BYTE_ARRAY\",\"encoding\":\"BASE64\",\"value\":\"AAEC/w==\"}");
        assertContains(text, "{\"type\":\"ENUM\",\"value\":\"GREEN\"}");
        assertContains(text, "{\"type\":\"INSTANT\",\"value\":\"2026-01-02T03:04:05.123456789Z\"}");
        assertContains(text, "{\"type\":\"DURATION\",\"value\":\"PT1M30.000000005S\"}");
        assertContains(text, "{\"type\":\"PERIOD\",\"value\":\"P1Y2M3D\"}");
        assertContains(text, "{\"type\":\"LOCAL_DATE\",\"value\":\"2026-02-03\"}");
        String moneyBase64 = Base64.getEncoder().encodeToString(ByteBuffer.allocate(8).putLong(2599L).array());
        assertContains(text, "{\"type\":\"OPAQUE\",\"adapterId\":\"money\",\"adapterVersion\":1,"
                + "\"encoding\":\"BASE64\",\"value\":\"" + moneyBase64 + "\"}");
        assertContains(text, "{\"type\":\"SET\",\"values\":[{\"type\":\"STRING\",\"value\":\"a\"},"
                + "{\"type\":\"STRING\",\"value\":\"b\"},{\"type\":\"STRING\",\"value\":\"c\"}]}");
        assertContains(text, "{\"type\":\"MAP\",\"entries\":["
                + "{\"key\":{\"type\":\"STRING\",\"value\":\"a\"},\"value\":{\"type\":\"INT\",\"value\":\"2\"}},"
                + "{\"key\":{\"type\":\"STRING\",\"value\":\"z\"},\"value\":{\"type\":\"INT\",\"value\":\"1\"}}]}");
        assertContains(text, "{\"type\":\"LIST\",\"values\":[{\"type\":\"STRING\",\"value\":\"x\"},"
                + "{\"type\":\"STRING\",\"value\":\"y\"}]}");
        assertContains(text, "{\"type\":\"OPTIONAL\",\"value\":{\"type\":\"STRING\",\"value\":\"v\"}}");
        assertContains(text, "{\"type\":\"OPTIONAL_EMPTY\"}");
        assertContains(text, "{\"type\":\"ARRAY\",\"values\":[{\"type\":\"INT\",\"value\":\"3\"},"
                + "{\"type\":\"INT\",\"value\":\"1\"},{\"type\":\"INT\",\"value\":\"2\"}]}");
        assertOrdered(
                text, "\"oid\":\"1\"", "\"oid\":\"2\"", "\"oid\":\"3\"", "\"oid\":\"4\"", "\"oid\":\"5\"",
                "\"oid\":\"6\"", "\"oid\":\"7\"", "\"oid\":\"8\"");
    }

    @Test
    void signedAndTimestampExportsCarryTheirSelection() throws Exception {
        Path signed = databases.get(IntegrityMode.SIGNED_HASH_CHAIN);
        Path signedOutput = workspace.resolve("signed.json");
        ModulePathProcess.Result signedResult = exportTo(signed, IntegrityMode.SIGNED_HASH_CHAIN, "tx=1", signedOutput);
        assertEquals("exported", signedResult.property("outcome"), signedResult.output());
        String signedText = Files.readString(signedOutput);
        assertContains(signedText, "\"signingKeyId\":\"fixture-key\"");
        assertContains(signedText, "\"authenticity\":\"VERIFIED\"");

        Path database = databases.get(IntegrityMode.HASH_CHAIN);
        Instant secondCommit = commitTimestamp(SegmentView.parse(Files.readAllBytes(database.resolve(SEGMENT)))
                .transactions().get(1).terminal());
        Path timestampOutput = workspace.resolve("timestamp.json");
        ModulePathProcess.Result timestampResult = exportTo(
                database,
                IntegrityMode.HASH_CHAIN,
                new String[] {
                    "atSec=" + secondCommit.getEpochSecond(), "atNano=" + secondCommit.getNano()
                },
                timestampOutput);
        assertEquals("exported", timestampResult.property("outcome"), timestampResult.output());
        String timestampText = Files.readString(timestampOutput);
        assertContains(
                timestampText,
                "\"selection\":{\"kind\":\"TIMESTAMP\",\"instant\":\"" + secondCommit + "\"},"
                        + "\"resolvedTransactionId\":\"2\"");
        assertContains(timestampText, "\"oid\":\"4\",\"classId\":\"103\"");
        assertFalse(timestampText.contains("\"oid\":\"5\""), "tx2 predates the counter object");
    }

    @Test
    void existingOutputIsRejectedAndLeftUntouched() throws Exception {
        Path database = databases.get(IntegrityMode.HASH_CHAIN);
        Path output = workspace.resolve("existing.json");
        Files.writeString(output, "keep me");
        Map<String, String> parentBefore = parentSnapshot(output.getParent());
        ModulePathProcess.Result result = exportTo(database, IntegrityMode.HASH_CHAIN, "tx=7", output);
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("OUTPUT_EXISTS", result.property("exception.code"), result.output());
        assertEquals(output.toString(), result.property("exception.context.output"), result.output());
        assertEquals("keep me", Files.readString(output));
        assertEquals(parentBefore, parentSnapshot(output.getParent()),
                "A rejected export leaves no temporary residue");
    }

    @Test
    void aParentSyncFailureAfterPublicationIsAmbiguousNotDefinitive() throws Exception {
        Path database = databases.get(IntegrityMode.HASH_CHAIN);
        Path parent = Files.createDirectories(workspace.resolve("sync-failure"));
        Path output = parent.resolve("export.json");
        ModulePathProcess.Result result = runOffline(
                workspace, database, "scenario=exportSyncFailure", "mode=HASH_CHAIN", "tx=7",
                "output=" + output);
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("PUBLICATION_FAILED", result.property("exception.code"),
                "A post-move parent-force failure is ambiguous and must not share the pre-move "
                        + "OUTPUT_IO_ERROR code: " + result.output());
        assertTrue(result.property("exception.message").contains("ambiguous"), result.output());
        assertEquals("false", result.property("output.exists"), result.output());
        assertFalse(Files.exists(output), "The published output was removed by the cleanup attempt");
        try (var stream = Files.list(parent)) {
            assertEquals(List.of(), stream.map(entry -> entry.getFileName().toString()).sorted().toList(),
                    "No temporary residue remains beside the failed publication");
        }
    }

    @Test
    void failedExportsLeaveNoPartialDocument() throws Exception {
        Path database = databases.get(IntegrityMode.HASH_CHAIN);
        Path missingParent = workspace.resolve("no-parent").resolve("out.json");
        ModulePathProcess.Result missing = exportTo(database, IntegrityMode.HASH_CHAIN, "tx=7", missingParent);
        assertEquals("failed", missing.property("outcome"), missing.output());
        assertEquals("OUTPUT_IO_ERROR", missing.property("exception.code"), missing.output());
        assertFalse(Files.exists(workspace.resolve("no-parent")), "Missing parents are never created");

        Path unknownTarget = workspace.resolve("unknown.json");
        Map<String, String> parentBefore = parentSnapshot(unknownTarget.getParent());
        ModulePathProcess.Result unknown = exportTo(database, IntegrityMode.HASH_CHAIN, "tx=99", unknownTarget);
        assertEquals("failed", unknown.property("outcome"), unknown.output());
        assertEquals("TARGET_NOT_FOUND", unknown.property("exception.code"), unknown.output());
        assertFalse(Files.exists(unknownTarget), unknown.output());
        assertEquals(parentBefore, parentSnapshot(unknownTarget.getParent()));

        Path defective = copyOf("export-defective", database);
        tamperCheckpointCount(defective.resolve("checkpoints/checkpoint-0000000000000003.bin"));
        Path defectiveOutput = workspace.resolve("defective.json");
        ModulePathProcess.Result eligible = exportTo(defective, IntegrityMode.HASH_CHAIN, "tx=2", defectiveOutput);
        assertEquals("failed", eligible.property("outcome"), eligible.output());
        assertEquals("ELIGIBLE_CHECKPOINT_INVALID", eligible.property("exception.code"), eligible.output());
        assertFalse(Files.exists(defectiveOutput), eligible.output());
    }

    @Test
    void exportNeverModifiesTheSource() throws Exception {
        Path database = copyOf("export-read-only", databases.get(IntegrityMode.HASH_CHAIN));
        Map<String, String> before = snapshot(database);
        assertEquals(
                "exported",
                exportTo(database, IntegrityMode.HASH_CHAIN, "tx=7", workspace.resolve("ro.json"))
                        .property("outcome"));
        assertEquals(
                "failed",
                exportTo(database, IntegrityMode.HASH_CHAIN, "tx=99", workspace.resolve("ro2.json"))
                        .property("outcome"));
        assertEquals(before, snapshot(database));
    }

    // ---- helpers ----

    private static ModulePathProcess.Result exportTo(
            Path database, IntegrityMode mode, String targetOption, Path output) throws Exception {
        return exportTo(database, mode, new String[] {targetOption}, output);
    }

    private static ModulePathProcess.Result exportTo(
            Path database, IntegrityMode mode, String[] targetOptions, Path output) throws Exception {
        List<String> arguments = new ArrayList<>(List.of(targetOptions));
        arguments.add("scenario=export");
        arguments.add("mode=" + mode.name());
        arguments.add("output=" + output);
        return runOffline(workspace, database, arguments.toArray(new String[0]));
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

    private static void assertContains(String text, String expected) {
        assertTrue(text.contains(expected), "missing " + expected);
    }

    private static void assertOrdered(String text, String... fragments) {
        int previous = -1;
        for (String fragment : fragments) {
            int at = text.indexOf(fragment, previous + 1);
            assertTrue(at > previous, "fragment out of order or missing: " + fragment);
            previous = at;
        }
    }

    private static int occurrences(String text, String fragment) {
        int count = 0;
        int at = 0;
        while ((at = text.indexOf(fragment, at)) >= 0) {
            count++;
            at += fragment.length();
        }
        return count;
    }

    private static Map<String, String> parentSnapshot(Path parent) throws IOException {
        Map<String, String> files = new java.util.TreeMap<>();
        try (var stream = Files.list(parent)) {
            for (Path file : stream.toList()) {
                files.put(file.getFileName().toString(), Long.toString(Files.size(file)));
            }
        }
        return files;
    }

    private static Map<String, String> snapshot(Path database) throws IOException {
        Map<String, String> files = new java.util.TreeMap<>();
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
                    Files.copy(file, destination);
                }
            }
        }
        return target;
    }

    private static void tamperCheckpointCount(Path checkpointPath) throws IOException {
        byte[] checkpoint = Files.readAllBytes(checkpointPath);
        ByteBuffer buffer = ByteBuffer.wrap(checkpoint);
        buffer.putInt(72, buffer.getInt(72) + 1);
        CRC32C crc = new CRC32C();
        crc.update(checkpoint, 0, 108);
        long value = crc.getValue();
        checkpoint[108] = (byte) (value >>> 24);
        checkpoint[109] = (byte) (value >>> 16);
        checkpoint[110] = (byte) (value >>> 8);
        checkpoint[111] = (byte) value;
        long contentLength = buffer.getLong(100);
        int digestOffset = (int) (112 + contentLength);
        byte[] digest = LogBytes.sha256(LogBytes.slice(checkpoint, 0, digestOffset));
        System.arraycopy(digest, 0, checkpoint, digestOffset, 32);
        Files.write(checkpointPath, checkpoint);
    }
}
