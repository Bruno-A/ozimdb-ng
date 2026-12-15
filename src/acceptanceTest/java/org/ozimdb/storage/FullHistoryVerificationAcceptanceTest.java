package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
 * Proves full-history integrity verification and key trust through
 * {@code OfflineHistory.open}.
 *
 * <p>Each mode builds one quiescent database (two commits, one aborted
 * reservation, and a checkpoint captured at the first commit), verifies it, and
 * then localizes single-defect tampering of its own copies at the first failure
 * in deterministic traversal order. Expected counts and chain heads come from
 * an independent parse of the segment bytes, never from the verifier.</p>
 */
class FullHistoryVerificationAcceptanceTest {

    private static final String SEGMENT = "mutations/segment-0000000000000001.log";
    private static final String CHECKPOINT_2 = "checkpoints/checkpoint-0000000000000002.bin";
    private static final String CHECKPOINT_1 = "checkpoints/checkpoint-0000000000000001.bin";

    @TempDir
    static Path workspace;

    private static Map<IntegrityMode, Path> databases;
    private static Map<IntegrityMode, ModulePathProcess.Result> builds;
    private static Path reuseDatabase;
    private static Path rotationDatabase;

    @BeforeAll
    static void buildDatabases() throws Exception {
        builds = new EnumMap<>(IntegrityMode.class);
        databases = new EnumMap<>(IntegrityMode.class);
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path root = workspace.resolve("built").resolve(mode.name());
            ModulePathProcess.Result result = ApplicationFixtureModes.run(
                    workspace,
                    root,
                    mode,
                    (space, directory, options) -> runHistory(space, directory.resolve("database"), options),
                    "scenario=build");
            builds.put(mode, result);
            databases.put(mode, root.resolve(mode.name()).resolve("database"));
        }
        Path reuseRoot = workspace.resolve("reuse").resolve(IntegrityMode.SIGNED_HASH_CHAIN.name());
        Files.createDirectories(reuseRoot);
        runHistory(
                workspace,
                reuseRoot.resolve("database"),
                "scenario=buildReuse",
                "mode=" + IntegrityMode.SIGNED_HASH_CHAIN.name());
        reuseDatabase = reuseRoot.resolve("database");
        Path rotationRoot = workspace.resolve("rotation").resolve(IntegrityMode.SIGNED_HASH_CHAIN.name());
        Files.createDirectories(rotationRoot);
        runHistory(
                workspace,
                rotationRoot.resolve("database"),
                "scenario=buildRotation",
                "mode=" + IntegrityMode.SIGNED_HASH_CHAIN.name());
        rotationDatabase = rotationRoot.resolve("database");
    }

    @Test
    void validHistoryVerifiesInEveryModeWithExactCounts() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = databases.get(mode);
            ModulePathProcess.Result result = verify(database, mode, keysFor(mode));

            assertEquals("opened", result.property("outcome"), mode + ":\n" + result.output());
            assertEquals("VALID", result.property("report.status"), mode.name());
            assertEquals(
                    mode == IntegrityMode.SIGNED_HASH_CHAIN ? "VERIFIED" : "NOT_PROVIDED",
                    result.property("report.authenticity"),
                    "Only a valid signed history reports VERIFIED authenticity in " + mode);
            assertEquals(mode.name(), result.property("report.integrityMode"));
            assertEquals(
                    ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid().toString(),
                    result.property("report.databaseUuid"));
            assertEquals("2", result.property("report.checkpointSequence"));
            assertEquals("2", result.property("report.verifiedThrough"), "Both commits verify in " + mode);

            SegmentView segment = SegmentView.parse(Files.readAllBytes(database.resolve(SEGMENT)));
            long expectedTransactions = segment.transactions().stream()
                    .filter(transaction -> transaction.terminal().isCommit())
                    .count();
            long expectedMutations = segment.transactions().stream()
                    .mapToLong(transaction -> transaction.mutations().size())
                    .sum();
            assertEquals(2, expectedTransactions, "The fixture commits twice in " + mode);
            assertEquals(Long.toString(expectedTransactions), result.property("report.counts.transactions"));
            assertEquals(
                    Long.toString(expectedMutations),
                    result.property("report.counts.mutationRecords"),
                    "Mutation records of completed transactions, aborted included, in " + mode);
            assertEquals("1", result.property("report.counts.segments"));
            assertEquals("1", result.property("report.counts.checkpoints"));
            assertEquals("0", result.property("report.warnings.count"), mode.name());
            assertEquals("false", result.property("report.failure.present"));
            assertEquals("1", result.property("report.ignored.count"), mode.name());
            assertEquals(CHECKPOINT_1, result.property("report.ignored.0"),
                    "The superseded genesis generation remains a listed eligible candidate");

            if (mode == IntegrityMode.NONE) {
                assertEquals("null", result.property("report.chainHead"), "NONE has no chain head");
            } else {
                byte[] head = slice(extension(segment.transactions().get(1).terminal()), 38, 32);
                assertEquals(LogBytes.hex(head), result.property("report.chainHead"), mode.name());
            }
            assertEquals("UnsupportedOperationException", result.property("reconstruct.outcome"),
                    "Reconstruction arrives with ticket 24; verification is this ticket's seam");
            assertEquals("true", result.property("report.stable"));
            assertEquals("VALID", result.property("afterClose.status"),
                    "The immutable report remains usable after close");
        }
    }

    @Test
    void genesisOnlyDatabaseVerifiesWithZeroCounts() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            ApplicationFixtureModes.run(
                    workspace,
                    workspace.resolve("genesis-only"),
                    mode,
                    (space, directory, options) -> runHistory(space, directory.resolve("database"), options),
                    "scenario=build",
                    "genesisOnly=true");
            Path database = workspace.resolve("genesis-only").resolve(mode.name()).resolve("database");
            ModulePathProcess.Result verified = verify(database, mode, keysFor(mode));
            assertEquals("opened", verified.property("outcome"), mode + ":\n" + verified.output());
            assertEquals("VALID", verified.property("report.status"));
            assertEquals("0", verified.property("report.verifiedThrough"),
                    "The genesis checkpoint establishes transaction 0 in " + mode);
            assertEquals("0", verified.property("report.counts.transactions"));
            assertEquals("0", verified.property("report.counts.mutationRecords"));
            assertEquals("0", verified.property("report.counts.segments"));
            assertEquals("1", verified.property("report.counts.checkpoints"));
            assertEquals("1", verified.property("report.checkpointSequence"));
            assertEquals("0", verified.property("report.ignored.count"));
            if (mode == IntegrityMode.NONE) {
                assertEquals("null", verified.property("report.chainHead"));
            } else {
                byte[] genesis = LogBytes.sha256(
                        LogBytes.domain("OZimDB/HashChainGenesis/v1"),
                        LogBytes.uuidBytes(UUID.fromString(verified.property("report.databaseUuid"))));
                assertEquals(LogBytes.hex(genesis), verified.property("report.chainHead"), mode.name());
            }
        }
    }

    @Test
    void signedHistoryWithoutCompleteTrustFailsClosedAsUnverifiable() throws Exception {
        Path database = databases.get(IntegrityMode.SIGNED_HASH_CHAIN);

        ModulePathProcess.Result missing = verify(database, IntegrityMode.SIGNED_HASH_CHAIN, "keys=none");
        assertEquals("failed", missing.property("outcome"), missing.output());
        assertEquals("VERIFICATION_FAILED", missing.property("exception.code"));
        assertEquals("UNVERIFIABLE", missing.property("report.status"));
        assertEquals("NOT_PROVIDED", missing.property("report.authenticity"));
        assertEquals("SIGNED_HASH_CHAIN", missing.property("report.integrityMode"),
                "The manifest is readable, so the mode is known even without trust");
        assertEquals("MISSING_TRUST_CONFIGURATION", missing.property("failure.code"));
        assertEquals("CONFIGURATION", missing.property("failure.phase"));
        assertEquals("0", missing.property("report.counts.transactions"));
        assertEquals("null", missing.property("report.verifiedThrough"));

        ModulePathProcess.Result duplicate =
                verify(database, IntegrityMode.SIGNED_HASH_CHAIN, "keys=duplicate");
        assertEquals("failed", duplicate.property("outcome"), duplicate.output());
        assertEquals("UNVERIFIABLE", duplicate.property("report.status"));
        assertEquals("INVALID_KEY_CONFIGURATION", duplicate.property("failure.code"));
        assertEquals("CONFIGURATION", duplicate.property("failure.phase"));
        assertEquals("fixture-key", duplicate.property("failure.keyId"));
    }

    @Test
    void untrustedAndSubstitutedKeysLocalizeAtTheManifest() throws Exception {
        Path database = databases.get(IntegrityMode.SIGNED_HASH_CHAIN);

        ModulePathProcess.Result untrusted =
                verify(database, IntegrityMode.SIGNED_HASH_CHAIN, "keys=otherId");
        assertEquals("failed", untrusted.property("outcome"), untrusted.output());
        assertEquals("INVALID", untrusted.property("report.status"));
        assertEquals("UNTRUSTED_KEY", untrusted.property("failure.code"));
        assertEquals("KEY", untrusted.property("failure.phase"));
        assertEquals("MANIFEST", untrusted.property("failure.artifact"));
        assertEquals("fixture-key", untrusted.property("failure.keyId"));

        ModulePathProcess.Result substituted =
                verify(database, IntegrityMode.SIGNED_HASH_CHAIN, "keys=otherSameId");
        assertEquals("failed", substituted.property("outcome"), substituted.output());
        assertEquals("INVALID", substituted.property("report.status"));
        assertEquals("KEY_FINGERPRINT_MISMATCH", substituted.property("failure.code"));
        assertEquals("KEY", substituted.property("failure.phase"));
        assertEquals("MANIFEST", substituted.property("failure.artifact"));
        assertEquals("fixture-key", substituted.property("failure.keyId"));
    }

    @Test
    void expectedDatabaseUuidPinsTheSource() throws Exception {
        Path database = databases.get(IntegrityMode.HASH_CHAIN);
        String uuid = ManifestView.parse(Files.readAllBytes(database.resolve("MANIFEST"))).databaseUuid().toString();
        String wrong = "123e4567-e89b-12d3-a456-426614174000";

        ModulePathProcess.Result mismatched = verify(database, IntegrityMode.HASH_CHAIN, "expectUuid=" + wrong);
        assertEquals("failed", mismatched.property("outcome"), mismatched.output());
        assertEquals("INVALID", mismatched.property("report.status"));
        assertEquals("DATABASE_UUID_MISMATCH", mismatched.property("failure.code"));
        assertEquals("MANIFEST", mismatched.property("failure.phase"));
        assertEquals(wrong, mismatched.property("failure.expected"));
        assertEquals(uuid, mismatched.property("failure.actual"));

        ModulePathProcess.Result pinned = verify(database, IntegrityMode.HASH_CHAIN, "expectUuid=" + uuid);
        assertEquals("opened", pinned.property("outcome"), pinned.output());
        assertEquals("VALID", pinned.property("report.status"));
    }

    @Test
    void missingArtifactsAreInvalidAtTheirPhase() throws Exception {
        Path noManifest = copyOf("missing-manifest", databases.get(IntegrityMode.HASH_CHAIN));
        Files.delete(noManifest.resolve("MANIFEST"));
        ModulePathProcess.Result result = verify(noManifest, IntegrityMode.HASH_CHAIN, "keys=none");
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("INVALID", result.property("report.status"));
        assertEquals("MISSING_ARTIFACT", result.property("failure.code"));
        assertEquals("MANIFEST", result.property("failure.phase"));
        assertEquals("MANIFEST", result.property("failure.artifact"));
        assertEquals("null", result.property("report.integrityMode"),
                "No manifest means no mode, UUID, or checkpoint sequence is established");

        Path missingDirectory = workspace.resolve("no-such-database");
        ModulePathProcess.Result absent = verify(missingDirectory, IntegrityMode.NONE, "keys=none");
        assertEquals("failed", absent.property("outcome"), absent.output());
        assertEquals("INVALID", absent.property("report.status"));
        assertEquals("MISSING_ARTIFACT", absent.property("failure.code"));
        assertEquals("MANIFEST", absent.property("failure.artifact"));
    }

    @Test
    void aManifestWithoutItsSignatureIsMissingSignature() throws Exception {
        Path database = copyOf("missing-manifest-signature", databases.get(IntegrityMode.SIGNED_HASH_CHAIN));
        byte[] manifest = Files.readAllBytes(database.resolve("MANIFEST"));
        // The signature-length field starts at byte 152, outside the signed
        // prefix and its CRC, so zeroing it (and truncating the envelope)
        // removes the signature without breaking the manifest CRC.
        manifest[152] = 0;
        manifest[153] = 0;
        manifest[154] = 0;
        manifest[155] = 0;
        Files.write(database.resolve("MANIFEST"), LogBytes.slice(manifest, 0, 156));

        ModulePathProcess.Result result = verify(database, IntegrityMode.SIGNED_HASH_CHAIN, "keys=trusted");
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("INVALID", result.property("report.status"));
        assertEquals("MISSING_SIGNATURE", result.property("failure.code"));
        assertEquals("MANIFEST", result.property("failure.phase"));
        assertEquals("MANIFEST", result.property("failure.artifact"));
    }

    @Test
    void manifestTamperingLocalizesToTheHeaderCrc() throws Exception {
        Path database = copyOf("manifest-crc", databases.get(IntegrityMode.HASH_CHAIN));
        flip(database.resolve("MANIFEST"), 20);

        ModulePathProcess.Result result = verify(database, IntegrityMode.HASH_CHAIN, "keys=none");
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("INVALID", result.property("report.status"));
        assertEquals("CRC_MISMATCH", result.property("failure.code"));
        assertEquals("MANIFEST", result.property("failure.phase"));
        assertEquals("MANIFEST", result.property("failure.artifact"));
        assertEquals("148", result.property("failure.byteOffset"),
                "The header CRC covers the signed prefix through the chain head");
    }

    @Test
    void checkpointTamperingAndLossLocalizeAtTheCheckpoint() throws Exception {
        Path tampered = copyOf("checkpoint-tamper", databases.get(IntegrityMode.HASH_CHAIN));
        flip(tampered.resolve(CHECKPOINT_2), 200);
        ModulePathProcess.Result result = verify(tampered, IntegrityMode.HASH_CHAIN, "keys=none");
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("INVALID", result.property("report.status"));
        assertEquals("CRC_MISMATCH", result.property("failure.code"));
        assertEquals("CHECKPOINT", result.property("failure.phase"));
        assertEquals(CHECKPOINT_2, result.property("failure.artifact"));
        assertEquals("2", result.property("failure.checkpointSequence"));
        assertEquals("0", result.property("report.counts.checkpoints"),
                "A checkpoint that fails validation is not counted");

        Path missing = copyOf("checkpoint-missing", databases.get(IntegrityMode.HASH_CHAIN));
        Files.delete(missing.resolve(CHECKPOINT_2));
        ModulePathProcess.Result lost = verify(missing, IntegrityMode.HASH_CHAIN, "keys=none");
        assertEquals("failed", lost.property("outcome"), lost.output());
        assertEquals("INVALID", lost.property("report.status"));
        assertEquals("MISSING_ARTIFACT", lost.property("failure.code"));
        assertEquals("CHECKPOINT", lost.property("failure.phase"));
        assertEquals(CHECKPOINT_2, lost.property("failure.artifact"));
    }

    @Test
    void aManifestChainHeadMismatchLocalizesAtTheCheckpointTransaction() throws Exception {
        // HASH_CHAIN has no manifest signature, so the tampered chain head
        // survives decoding once the header CRC is recomputed; the failure
        // must surface exactly where reconstruction reaches the checkpoint
        // transaction, before that commit is counted.
        Path database = copyOf("manifest-chain-head", databases.get(IntegrityMode.HASH_CHAIN));
        byte[] manifest = Files.readAllBytes(database.resolve("MANIFEST"));
        byte[] reconstructed = slice(extension(
                        SegmentView.parse(Files.readAllBytes(database.resolve(SEGMENT)))
                                .transactions().get(0).terminal()),
                38, 32);
        manifest[116] ^= 0xFF;
        byte[] tampered = slice(manifest, 116, 32);
        rewriteCrc(manifest, 148, 148);
        Files.write(database.resolve("MANIFEST"), manifest);

        ModulePathProcess.Result result = verify(database, IntegrityMode.HASH_CHAIN, "keys=none");
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("INVALID", result.property("report.status"));
        assertEquals("CHAIN_HEAD_MISMATCH", result.property("failure.code"));
        assertEquals("CHAIN", result.property("failure.phase"));
        assertEquals("MANIFEST", result.property("failure.artifact"));
        assertEquals("2", result.property("failure.checkpointSequence"));
        assertEquals(LogBytes.hex(reconstructed), result.property("failure.expected"));
        assertEquals(LogBytes.hex(tampered), result.property("failure.actual"));
        assertEquals("0", result.property("report.counts.transactions"),
                "The checkpoint transaction is not counted before its chain head matches the Manifest");
        assertEquals("null", result.property("report.verifiedThrough"));
    }

    @Test
    void aTamperedCheckpointCountLocalizesAsCountMismatch() throws Exception {
        // Recompute every covering checksum (header CRC, trailer SHA-256,
        // Manifest binding SHA and header CRC) so only the decoded count
        // disagrees with the checkpoint content.
        Path database = copyOf("checkpoint-count", databases.get(IntegrityMode.HASH_CHAIN));
        Path checkpointPath = database.resolve(CHECKPOINT_2);
        byte[] checkpoint = Files.readAllBytes(checkpointPath);
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(checkpoint);
        int schemaCount = buffer.getInt(64);
        buffer.putInt(64, schemaCount + 1);
        rewriteCrc(checkpoint, 108, 108);
        long contentLength = buffer.getLong(100);
        int digestOffset = (int) (112 + contentLength);
        byte[] digest = LogBytes.sha256(LogBytes.slice(checkpoint, 0, digestOffset));
        System.arraycopy(digest, 0, checkpoint, digestOffset, 32);
        Files.write(checkpointPath, checkpoint);

        Path manifestPath = database.resolve("MANIFEST");
        byte[] manifest = Files.readAllBytes(manifestPath);
        System.arraycopy(digest, 0, manifest, 84, 32);
        rewriteCrc(manifest, 148, 148);
        Files.write(manifestPath, manifest);

        ModulePathProcess.Result result = verify(database, IntegrityMode.HASH_CHAIN, "keys=none");
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("INVALID", result.property("report.status"));
        assertEquals("COUNT_MISMATCH", result.property("failure.code"));
        assertEquals("CHECKPOINT", result.property("failure.phase"));
        assertEquals(CHECKPOINT_2, result.property("failure.artifact"));
        assertEquals("2", result.property("failure.checkpointSequence"));
        assertEquals("0", result.property("report.counts.checkpoints"));
    }

    @Test
    void aCorruptedMutationFrameLocalizesTheFirstRecord() throws Exception {
        for (IntegrityMode mode : IntegrityModes.ALL) {
            Path database = copyOf("mutation-crc-" + mode.name(), databases.get(mode));
            byte[] segment = Files.readAllBytes(database.resolve(SEGMENT));
            SegmentView view = SegmentView.parse(segment);
            SegmentView.Frame put = view.transactions().get(0).mutations().stream()
                    .filter(frame -> frame.typeId() == 4)
                    .findFirst()
                    .orElseThrow();
            segment[put.offset() + put.length() - 5] ^= 0xFF;
            Files.write(database.resolve(SEGMENT), segment);

            ModulePathProcess.Result result = verify(database, mode, keysFor(mode));
            assertEquals("failed", result.property("outcome"), mode + ":\n" + result.output());
            assertEquals("INVALID", result.property("report.status"), mode.name());
            assertEquals("CRC_MISMATCH", result.property("failure.code"), mode.name());
            assertEquals("RECORD", result.property("failure.phase"), mode.name());
            assertEquals(SEGMENT, result.property("failure.artifact"));
            assertEquals(Integer.toString(put.offset()), result.property("failure.byteOffset"));
            assertEquals("4", result.property("failure.recordTypeId"));
            assertEquals("1", result.property("failure.transactionId"));
            assertEquals("0", result.property("report.counts.transactions"));
            assertEquals("0", result.property("report.counts.segments"),
                    "The segment holding the failure is not fully verified");
            assertEquals("null", result.property("report.verifiedThrough"),
                    "Genesis-through-checkpoint is not established before the first commit verifies");
        }
    }

    @Test
    void chainLinkAndHeadTamperingLocalizeInTheRecord() throws Exception {
        for (IntegrityMode mode : List.of(IntegrityMode.HASH_CHAIN, IntegrityMode.SIGNED_HASH_CHAIN)) {
            Path headTampered = copyOf("chain-head-" + mode.name(), databases.get(mode));
            byte[] segment = Files.readAllBytes(headTampered.resolve(SEGMENT));
            SegmentView view = SegmentView.parse(segment);
            SegmentView.Frame secondCommit = view.transactions().get(1).terminal();
            byte[] extension = extension(secondCommit);
            byte[] expectedHead = slice(extension, 38, 32);
            int headOffset = secondCommit.offset() + 16 + 56 + 38;
            segment[headOffset] ^= 0xFF;
            byte[] tamperedHead = slice(extension, 38, 32);
            tamperedHead[0] ^= 0xFF;
            rewriteFrameCrc(segment, secondCommit);
            Files.write(headTampered.resolve(SEGMENT), segment);

            ModulePathProcess.Result result = verify(headTampered, mode, keysFor(mode));
            assertEquals("failed", result.property("outcome"), mode + ":\n" + result.output());
            assertEquals("CHAIN_HEAD_MISMATCH", result.property("failure.code"), mode.name());
            assertEquals("CHAIN", result.property("failure.phase"), mode.name());
            assertEquals(SEGMENT, result.property("failure.artifact"));
            assertEquals(Integer.toString(secondCommit.offset()), result.property("failure.byteOffset"));
            assertEquals("2", result.property("failure.transactionId"));
            assertEquals(LogBytes.hex(expectedHead), result.property("failure.expected"));
            assertEquals(LogBytes.hex(tamperedHead), result.property("failure.actual"));
            assertEquals("1", result.property("report.counts.transactions"),
                    "Only the first commit fully verified in " + mode);
            assertEquals("1", result.property("report.verifiedThrough"));

            Path linkTampered = copyOf("chain-link-" + mode.name(), databases.get(mode));
            byte[] linkSegment = Files.readAllBytes(linkTampered.resolve(SEGMENT));
            SegmentView linkView = SegmentView.parse(linkSegment);
            SegmentView.Frame firstCommit = linkView.transactions().get(0).terminal();
            byte[] firstExtension = extension(firstCommit);
            byte[] genesis = slice(firstExtension, 6, 32);
            int previousOffset = firstCommit.offset() + 16 + 56 + 6;
            linkSegment[previousOffset] ^= 0xFF;
            byte[] tamperedPrevious = slice(firstExtension, 6, 32);
            tamperedPrevious[0] ^= 0xFF;
            rewriteFrameCrc(linkSegment, firstCommit);
            Files.write(linkTampered.resolve(SEGMENT), linkSegment);

            ModulePathProcess.Result linkResult = verify(linkTampered, mode, keysFor(mode));
            assertEquals("failed", linkResult.property("outcome"), mode + ":\n" + linkResult.output());
            assertEquals("CHAIN_LINK_MISMATCH", linkResult.property("failure.code"), mode.name());
            assertEquals("CHAIN", linkResult.property("failure.phase"), mode.name());
            assertEquals(LogBytes.hex(genesis), linkResult.property("failure.expected"));
            assertEquals(LogBytes.hex(tamperedPrevious), linkResult.property("failure.actual"));
            assertEquals("1", linkResult.property("failure.transactionId"));
        }
    }

    @Test
    void aTamperedCommitSignatureLocalizesAtTheCommit() throws Exception {
        Path database = copyOf("signature-tamper", databases.get(IntegrityMode.SIGNED_HASH_CHAIN));
        byte[] segment = Files.readAllBytes(database.resolve(SEGMENT));
        SegmentView view = SegmentView.parse(segment);
        SegmentView.Frame firstCommit = view.transactions().get(0).terminal();
        byte[] extension = extension(firstCommit);
        int keyIdLength = (int) LogBytes.u32(extension, 74);
        int signatureOffset = firstCommit.offset() + 16 + 56 + 114 + keyIdLength;
        segment[signatureOffset] ^= 0xFF;
        rewriteFrameCrc(segment, firstCommit);
        Files.write(database.resolve(SEGMENT), segment);

        ModulePathProcess.Result result =
                verify(database, IntegrityMode.SIGNED_HASH_CHAIN, "keys=trusted");
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("INVALID", result.property("report.status"));
        assertEquals("SIGNATURE_MISMATCH", result.property("failure.code"));
        assertEquals("COMMIT", result.property("failure.phase"));
        assertEquals(SEGMENT, result.property("failure.artifact"));
        assertEquals(Integer.toString(firstCommit.offset()), result.property("failure.byteOffset"));
        assertEquals("1", result.property("failure.transactionId"));
        assertEquals("fixture-key", result.property("failure.keyId"));
        assertEquals("0", result.property("report.counts.transactions"));
    }

    @Test
    void keyIdReuseAcrossOpensLocalizesAtTheFirstForeignCommit() throws Exception {
        ModulePathProcess.Result result = verify(reuseDatabase, IntegrityMode.SIGNED_HASH_CHAIN, "keys=both");
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("INVALID", result.property("report.status"));
        assertEquals("KEY_ID_REUSE", result.property("failure.code"));
        assertEquals("KEY", result.property("failure.phase"));
        assertEquals("fixture-key", result.property("failure.keyId"));
        assertEquals("2", result.property("failure.transactionId"));
        assertEquals("1", result.property("report.counts.transactions"),
                "The first signer's commit verified before the reuse");
        assertEquals("1", result.property("report.verifiedThrough"));
    }

    @Test
    void signerRotationWithHistoricalKeysVerifies() throws Exception {
        ModulePathProcess.Result result =
                verify(rotationDatabase, IntegrityMode.SIGNED_HASH_CHAIN, "keys=rotation");
        assertEquals("opened", result.property("outcome"), result.output());
        assertEquals("VALID", result.property("report.status"));
        assertEquals("VERIFIED", result.property("report.authenticity"));
        assertEquals("2", result.property("report.counts.transactions"));
        assertEquals("2", result.property("report.verifiedThrough"));
    }

    @Test
    void recoverableCrashTailsWarnWithoutFailing() throws Exception {
        Path partial = copyOf("crash-tail-partial", databases.get(IntegrityMode.HASH_CHAIN));
        Path segmentPath = partial.resolve(SEGMENT);
        long completeLength = Files.size(segmentPath);
        Files.write(segmentPath, new byte[] {1, 2, 3}, java.nio.file.StandardOpenOption.APPEND);

        ModulePathProcess.Result result = verify(partial, IntegrityMode.HASH_CHAIN, "keys=none");
        assertEquals("opened", result.property("outcome"), result.output());
        assertEquals("VALID", result.property("report.status"));
        assertEquals("1", result.property("report.warnings.count"));
        assertEquals("RECOVERABLE_CRASH_TAIL", result.property("report.warning.0.code"));
        assertEquals(SEGMENT, result.property("report.warning.0.artifact"));
        assertEquals(Long.toString(completeLength), result.property("report.warning.0.byteOffset"));
        assertEquals("2", result.property("report.counts.transactions"));
        assertEquals("1", result.property("report.counts.segments"),
                "A segment whose only defect is the crash tail still counts as verified");

        Path unterminated = copyOf("crash-tail-begin", databases.get(IntegrityMode.HASH_CHAIN));
        Path secondSegment = unterminated.resolve(SEGMENT);
        long beginOffset = Files.size(secondSegment);
        Files.write(secondSegment, beginFrame(99), java.nio.file.StandardOpenOption.APPEND);

        ModulePathProcess.Result open = verify(unterminated, IntegrityMode.HASH_CHAIN, "keys=none");
        assertEquals("opened", open.property("outcome"), open.output());
        assertEquals("VALID", open.property("report.status"));
        assertEquals("1", open.property("report.warnings.count"));
        assertEquals("RECOVERABLE_CRASH_TAIL", open.property("report.warning.0.code"));
        assertEquals(Long.toString(beginOffset), open.property("report.warning.0.byteOffset"));
        assertEquals("99", open.property("report.warning.0.transactionId"));
        assertEquals("2", open.property("report.counts.transactions"),
                "The unterminated reservation is not a committed transaction");
    }

    @Test
    void lockMetadataInconsistencyWarnsWithoutFailing() throws Exception {
        Path database = copyOf("lock-mismatch", databases.get(IntegrityMode.HASH_CHAIN));
        flip(database.resolve("LOCK"), 12);

        ModulePathProcess.Result result = verify(database, IntegrityMode.HASH_CHAIN, "keys=none");
        assertEquals("opened", result.property("outcome"), result.output());
        assertEquals("VALID", result.property("report.status"),
                "The live OS lease, not lock metadata, is authoritative");
        assertEquals("1", result.property("report.warnings.count"));
        assertEquals("LOCK_METADATA_MISMATCH", result.property("report.warning.0.code"));
        assertEquals("LOCK", result.property("report.warning.0.artifact"));
    }

    @Test
    void unreadableSegmentsAreUnverifiableNotInvalid() throws Exception {
        Path database = copyOf("unreadable-segments", databases.get(IntegrityMode.HASH_CHAIN));
        Path mutations = database.resolve("mutations");
        deleteTree(mutations);
        Files.writeString(mutations, "not a directory");

        ModulePathProcess.Result result = verify(database, IntegrityMode.HASH_CHAIN, "keys=none");
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("UNVERIFIABLE", result.property("report.status"),
                "An environmental read failure is not a corruption finding");
        assertEquals("IO_ERROR", result.property("failure.code"));
        assertEquals("SEGMENT", result.property("failure.phase"));
        assertEquals("NOT_PROVIDED", result.property("report.authenticity"));
        assertEquals("1", result.property("report.counts.checkpoints"),
                "The authoritative checkpoint verified before the segment read failed");
    }

    @Test
    void missingEd25519CapabilityReportsUnverifiableWithoutDowngrade() throws Exception {
        ModulePathProcess.Result result = verify(
                databases.get(IntegrityMode.SIGNED_HASH_CHAIN),
                IntegrityMode.SIGNED_HASH_CHAIN,
                "keys=trusted",
                "removeSunEC=true");
        assertEquals("true", result.property("sunec.removed"));
        assertEquals("failed", result.property("outcome"), result.output());
        assertEquals("UNVERIFIABLE", result.property("report.status"));
        assertEquals("CRYPTO_UNAVAILABLE", result.property("failure.code"));
        assertEquals("CONFIGURATION", result.property("failure.phase"));
        assertEquals("SIGNED_HASH_CHAIN", result.property("report.integrityMode"),
                "Signed mode never downgrades when its crypto is unavailable");
    }

    @Test
    void privateKeyMaterialNeverEntersTheDatabaseDirectory() throws Exception {
        Path database = databases.get(IntegrityMode.SIGNED_HASH_CHAIN);
        byte[] privateEncoded = LogBytes.unhex(builds.get(IntegrityMode.SIGNED_HASH_CHAIN)
                .property("signed.privateEncoded"));
        try (var stream = Files.walk(database)) {
            for (Path file : stream.filter(Files::isRegularFile).toList()) {
                byte[] bytes = Files.readAllBytes(file);
                assertTrue(indexOf(bytes, privateEncoded) < 0,
                        "The encoded private key must not appear in " + file.getFileName());
            }
        }
    }

    @Test
    void verificationNeverModifiesTheSource() throws Exception {
        Path database = copyOf("read-only", databases.get(IntegrityMode.SIGNED_HASH_CHAIN));
        Map<String, String> before = snapshot(database);
        ModulePathProcess.Result result =
                verify(database, IntegrityMode.SIGNED_HASH_CHAIN, "keys=trusted");
        assertEquals("opened", result.property("outcome"), result.output());
        assertEquals(before, snapshot(database), "Verification is strictly read-only");

        Path tampered = copyOf("read-only-tampered", databases.get(IntegrityMode.HASH_CHAIN));
        flip(tampered.resolve("MANIFEST"), 20);
        Map<String, String> tamperedBefore = snapshot(tampered);
        ModulePathProcess.Result failed = verify(tampered, IntegrityMode.HASH_CHAIN, "keys=none");
        assertEquals("failed", failed.property("outcome"), failed.output());
        assertEquals(tamperedBefore, snapshot(tampered),
                "A failed verification also leaves the source byte-for-byte intact");
    }

    private static String keysFor(IntegrityMode mode) {
        return mode == IntegrityMode.SIGNED_HASH_CHAIN ? "keys=trusted" : "keys=none";
    }

    private static ModulePathProcess.Result verify(Path database, IntegrityMode mode, String... options)
            throws Exception {
        List<String> arguments = new ArrayList<>(List.of(options));
        arguments.add("scenario=verify");
        arguments.add("mode=" + mode.name());
        return runHistory(workspace, database, arguments.toArray(new String[0]));
    }

    private static ModulePathProcess.Result runHistory(Path space, Path directory, String... options) {
        return ClassPathFixture.run(
                space,
                "history",
                FullHistoryFixtureSources.mainClass(),
                FullHistoryFixtureSources::sources,
                directory,
                options);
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

    private static void deleteTree(Path root) throws IOException {
        if (!Files.exists(root)) {
            return;
        }
        try (var stream = Files.walk(root)) {
            for (Path file : stream.sorted((left, right) -> right.compareTo(left)).toList()) {
                Files.delete(file);
            }
        }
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

    private static void flip(Path file, int offset) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        bytes[offset] ^= 0xFF;
        Files.write(file, bytes);
    }

    private static byte[] extension(SegmentView.Frame commit) {
        byte[] payload = commit.payload();
        int length = (int) LogBytes.u32(payload, 52);
        return LogBytes.slice(payload, 56, length);
    }

    private static byte[] slice(byte[] bytes, int offset, int length) {
        return LogBytes.slice(bytes, offset, length);
    }

    private static void rewriteCrc(byte[] bytes, int crcOffset, int coveredLength) {
        CRC32C crc = new CRC32C();
        crc.update(bytes, 0, coveredLength);
        long value = crc.getValue();
        bytes[crcOffset] = (byte) (value >>> 24);
        bytes[crcOffset + 1] = (byte) (value >>> 16);
        bytes[crcOffset + 2] = (byte) (value >>> 8);
        bytes[crcOffset + 3] = (byte) value;
    }

    private static void rewriteFrameCrc(byte[] segment, SegmentView.Frame frame) {
        CRC32C crc = new CRC32C();
        crc.update(segment, frame.offset(), frame.length() - 4);
        long value = crc.getValue();
        int crcOffset = frame.offset() + frame.length() - 4;
        segment[crcOffset] = (byte) (value >>> 24);
        segment[crcOffset + 1] = (byte) (value >>> 16);
        segment[crcOffset + 2] = (byte) (value >>> 8);
        segment[crcOffset + 3] = (byte) value;
    }

    private static byte[] beginFrame(long transactionId) {
        byte[] frame = new byte[24];
        frame[3] = 24;
        frame[5] = 8;
        for (int index = 0; index < 8; index++) {
            frame[8 + index] = (byte) (transactionId >>> (56 - index * 8));
        }
        frame[16] = 1;
        CRC32C crc = new CRC32C();
        crc.update(frame, 0, 20);
        long value = crc.getValue();
        frame[20] = (byte) (value >>> 24);
        frame[21] = (byte) (value >>> 16);
        frame[22] = (byte) (value >>> 8);
        frame[23] = (byte) value;
        return frame;
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        outer:
        for (int index = 0; index + needle.length <= haystack.length; index++) {
            for (int offset = 0; offset < needle.length; offset++) {
                if (haystack[index + offset] != needle[offset]) {
                    continue outer;
                }
            }
            return index;
        }
        return -1;
    }
}
