package org.ozim.db.internal.engine;

import static org.ozim.db.internal.engine.VerificationFailures.issue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.CRC32C;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.VerificationIssue;
import org.ozim.db.api.integrity.VerificationIssueCode;
import org.ozim.db.api.integrity.VerificationPhase;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.CheckpointLayout;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.publication.PublicationNames;

/**
 * The two source-inventory observations of full-history verification that
 * never fail it: {@code LOCK} metadata consistency and the list of valid
 * unpublished checkpoint generations.
 *
 * <p>The live OS lease, not lock-file metadata, is authoritative, so every
 * inconsistency — absent, unreadable, undecodable, or a different Database
 * UUID — is a warning. Complete valid final checkpoint generations other
 * than the Manifest-referenced one are listed as eligible Offline History
 * candidates; temporary files and invalid or ineligible finals are ignored
 * and do not affect validity.</p>
 */
final class HistorySourceInventory {

    private HistorySourceInventory() {
    }

    static VerificationIssue lockWarning(Path directory, UUID databaseUuid) {
        Path lock = directory.resolve(PublicationNames.LOCK);
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(lock);
        } catch (NoSuchFileException exception) {
            return lockIssue(databaseUuid, "absent");
        } catch (IOException exception) {
            return lockIssue(databaseUuid, "unreadable");
        }
        return lockWarningBytes(databaseUuid, bytes);
    }

    /**
     * The same warning from lock bytes already read through the lease channel,
     * so verification under a held lease never opens a second descriptor of
     * {@code LOCK} (closing one would drop the process lease on POSIX).
     */
    static VerificationIssue lockWarningBytes(UUID databaseUuid, byte[] bytes) {
        if (bytes == null) {
            return lockIssue(databaseUuid, "unreadable");
        }
        UUID recorded = decodeLock(bytes);
        if (recorded == null) {
            return lockIssue(databaseUuid, "undecodable");
        }
        return recorded.equals(databaseUuid) ? null : lockIssue(databaseUuid, recorded.toString());
    }

    static List<String> ignoredCheckpoints(
            Path directory, Manifest manifest, HistoryEnvelopeVerifier envelopes) {
        Path checkpointsDirectory = CheckpointLayout.directory(directory);
        List<Long> sequences = new ArrayList<>();
        try (var entries = Files.list(checkpointsDirectory)) {
            entries.filter(Files::isRegularFile)
                    .map(CheckpointLayout::sequenceOf)
                    .filter(java.util.OptionalLong::isPresent)
                    .mapToLong(java.util.OptionalLong::getAsLong)
                    .filter(sequence -> sequence != manifest.checkpointSequence())
                    .sorted()
                    .forEach(sequences::add);
        } catch (IOException exception) {
            return List.of();
        }
        List<String> eligible = new ArrayList<>();
        for (long sequence : sequences) {
            if (isEligibleCheckpoint(directory, sequence, manifest, envelopes)) {
                eligible.add(CheckpointLayout.relativeName(sequence));
            }
        }
        return eligible;
    }

    private static boolean isEligibleCheckpoint(
            Path directory, long sequence, Manifest manifest, HistoryEnvelopeVerifier envelopes) {
        Checkpoint candidate;
        try {
            byte[] encoded = Files.readAllBytes(
                    CheckpointLayout.fileFor(CheckpointLayout.directory(directory), sequence));
            candidate = Checkpoint.decode(encoded, CheckpointLayout.relativeName(sequence));
            CheckpointReplay.replay(candidate);
        } catch (IOException | RuntimeException exception) {
            return false;
        }
        if (!candidate.header().databaseUuid().equals(manifest.databaseUuid())
                || candidate.header().integrityMode() != manifest.integrityMode()) {
            return false;
        }
        return manifest.integrityMode() != IntegrityMode.SIGNED_HASH_CHAIN
                || envelopes.signatureValid(candidate);
    }

    private static VerificationIssue lockIssue(UUID databaseUuid, String actual) {
        return issue(
                VerificationIssueCode.LOCK_METADATA_MISMATCH,
                VerificationPhase.SEGMENT,
                PublicationNames.LOCK,
                null,
                null,
                null,
                null,
                null,
                databaseUuid.toString(),
                actual);
    }

    private static UUID decodeLock(byte[] bytes) {
        if (bytes.length != 30) {
            return null;
        }
        byte[] magic = {0x4F, 0x5A, 0x49, 0x4D, 0x44, 0x42, 0x0D, 0x0A};
        for (int index = 0; index < magic.length; index++) {
            if (bytes[index] != magic[index]) {
                return null;
            }
        }
        if (bytes[8] != 1 || bytes[9] != 0) {
            return null;
        }
        CRC32C crc = new CRC32C();
        crc.update(bytes, 0, 26);
        long stored = ((long) (bytes[26] & 0xFF) << 24)
                | ((long) (bytes[27] & 0xFF) << 16)
                | ((long) (bytes[28] & 0xFF) << 8)
                | (bytes[29] & 0xFFL);
        if (stored != crc.getValue()) {
            return null;
        }
        long most = 0;
        long least = 0;
        for (int index = 0; index < 8; index++) {
            most = (most << 8) | (bytes[10 + index] & 0xFFL);
            least = (least << 8) | (bytes[18 + index] & 0xFFL);
        }
        return new UUID(most, least);
    }
}
