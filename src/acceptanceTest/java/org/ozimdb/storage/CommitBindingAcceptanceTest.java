package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the commit binding, the canonical mutation order, the empty-commit
 * rule, and the commit-before-publication ordering.
 *
 * <p>The fixture takes the Integrity Mode under test, so every commit carries
 * the extension its mode requires and the binding proves the same outcome in
 * all three modes.</p>
 */
class CommitBindingAcceptanceTest {

    private static final String EMPTY_DIGEST =
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;
    private static Map<IntegrityMode, SegmentView> segment;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("sequence", directory);
        segment = new EnumMap<>(IntegrityMode.class);
        for (Map.Entry<IntegrityMode, ModulePathProcess.Result> entry : result.entrySet()) {
            segment.put(entry.getKey(),
                    SegmentView.parse(LogBytes.unhex(entry.getValue().property("segment.0.hex"))));
        }
    }

    @Test
    void theCommitIsPublishedOnlyAfterItsRecordHasBeenForced() {
        IntegrityModes.each(result, (mode, output) ->
                assertEquals(
                        "FORCE,WRITE,FORCE,PUBLISH_COMMIT",
                        output.property("commit.kinds"),
                        "The mutation segment is forced, the commit is written and forced, and only then "
                                + "published"));
    }

    @Test
    void anEmptyCommitIsRejectedAndResolvedWithAForcedExplicitAbort() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("EMPTY_TRANSACTION", output.property("empty.outcome"));

            SegmentView view = segment.get(mode);
            SegmentView.Transaction empty = view.transactions().stream()
                    .filter(transaction -> transaction.mutations().isEmpty())
                    .findFirst()
                    .orElseThrow(() -> new AssertionError(
                            "The empty transaction must be resolved durably"));
            assertTrue(empty.terminal().isAbort(), "An empty commit never writes a COMMIT record");
            assertEquals(1, LogBytes.u8(empty.terminal().payload(), 4),
                    "The resolution is abort reason 1");
            assertEquals(0, LogBytes.u32(empty.terminal().payload(), 6),
                    "The abort counts zero mutations");
            assertEquals(EMPTY_DIGEST, LogBytes.hex(LogBytes.slice(empty.terminal().payload(), 10, 32)),
                    "The abort binds the SHA-256 digest of the empty input");
        });
    }

    @Test
    void theCanonicalMetadataAndObjectOrderIsEnforced() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("ORDERING_VIOLATION", output.property("unordered.outcome"),
                    "Object mutations must ascend by OID");
            assertEquals("ORDERING_VIOLATION", output.property("metadata.outcome"),
                    "Metadata mutations must precede object mutations");
            assertEquals("ORDERING_VIOLATION", output.property("duplicate.outcome"),
                    "Schema defines for one Class ID must ascend by schema version within a transaction");
            assertEquals("ORDERING_VIOLATION", output.property("liveMulti.outcome"),
                    "A live transaction publishes at most one SCHEMA_DEFINE per Class ID, even ascending");
            assertEquals("committed", output.property("importWriter.outcome"),
                    "The State Restore import transaction may publish ascending defines for one Class ID");
            assertEquals("1", output.property("importScan.commits"),
                    "The read-only scan accepts the import-shaped first transaction");
        });
    }

    @Test
    void everyCommittedTransactionBindsItsOwnMutationFrames() {
        IntegrityModes.each(result, (mode, output) -> {
            SegmentView view = segment.get(mode);
            long commits = view.transactions().stream()
                    .filter(transaction -> transaction.terminal().isCommit())
                    .count();
            assertEquals(2, commits, "The scenario commits two transactions");
            for (SegmentView.Transaction transaction : view.transactions()) {
                if (!transaction.terminal().isCommit()) {
                    continue;
                }
                assertEquals(
                        transaction.mutations().size(),
                        LogBytes.u32(transaction.terminal().payload(), 16),
                        "The commit carries its own mutation count");
                assertTrue(java.util.Arrays.equals(
                                SegmentView.mutationDigest(transaction.mutations()),
                                LogBytes.slice(transaction.terminal().payload(), 20, 32)),
                        "The commit carries the digest of its own mutation frames");
            }
        });
    }

    @Test
    void everyCommittedTransactionCarriesTheExtensionItsModeRequires() {
        IntegrityModes.each(result, (mode, output) -> {
            SegmentView view = segment.get(mode);
            assertEquals(Integer.toString(LogFixtureModes.expectedExtensionLength(mode)),
                    output.property("mode.extension.length"),
                    "The fixture builds the extension its mode requires");
            long commits = 0;
            for (SegmentView.Transaction transaction : view.transactions()) {
                if (!transaction.terminal().isCommit()) {
                    continue;
                }
                LogFixtureModes.assertModeExtension(mode, transaction);
                commits++;
            }
            assertEquals(2, commits, "Both commits carry the mode extension");
        });
    }
}
