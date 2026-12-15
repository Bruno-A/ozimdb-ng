package org.ozim.db.internal.engine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.ozim.db.api.Oid;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.ResolvedHistoryTarget;
import org.ozim.db.api.index.IndexDescriptor;
import org.ozim.db.api.index.IndexId;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.storage.log.HighWaterMarks;
import org.ozim.db.internal.storage.log.LogScan;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.CheckpointLayout;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.publication.PublicationException;

/**
 * Class-independent reconstruction of one verified source at one resolved
 * target: the newest eligible final checkpoint generation at or before the
 * target is independently validated, then committed mutations after it are
 * replayed through the target. Aborted transactions are validated by the log
 * scan and never applied; checkpoints after the target, temporary files, and
 * undecodable or foreign final artifacts are ineligible and ignored.
 *
 * <p>A selected checkpoint is eligible by final name and a decodable header
 * binding it to this database at a committed transaction at or before the
 * target. Its signature, content replay (counts, high-water marks, catalog),
 * header high-water marks, and content equality with a genesis replay through
 * its own transaction are then validated; any defect fails the reconstruction
 * instead of falling back to an older generation. The source is never
 * modified. When no eligible generation exists the replay starts from the
 * empty genesis state.</p>
 */
final class OfflineReconstruction {

    /** The reconstructed durable state at one resolved target. */
    record Result(
            ResolvedHistoryTarget target,
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptors,
            Map<ClassId, DurableCatalogBinding> catalogBindings,
            Map<ClassId, List<DurableMigrationPath>> migrationPaths,
            Map<IndexId, IndexDescriptor> indexes,
            Map<Oid, IRObject> objects,
            Oid oidHighWater) {

        Result {
            Map<ClassId, Map<Integer, SchemaDescriptor>> descriptorCopy = new TreeMap<>();
            descriptors.forEach((classId, versions) ->
                    descriptorCopy.put(classId, Collections.unmodifiableMap(new TreeMap<>(versions))));
            descriptors = Collections.unmodifiableMap(descriptorCopy);
            catalogBindings = Collections.unmodifiableMap(new TreeMap<>(catalogBindings));
            Map<ClassId, List<DurableMigrationPath>> pathCopy = new TreeMap<>();
            migrationPaths.forEach((classId, paths) -> pathCopy.put(classId, List.copyOf(paths)));
            migrationPaths = Collections.unmodifiableMap(pathCopy);
            indexes = Collections.unmodifiableMap(new TreeMap<>(indexes));
            objects = Collections.unmodifiableMap(new TreeMap<>(objects));
        }
    }

    /** The newest eligible checkpoint generation is defective. */
    static final class EligibleCheckpointInvalid extends RuntimeException {

        private static final long serialVersionUID = 1L;

        EligibleCheckpointInvalid(String message) {
            super(message);
        }

        EligibleCheckpointInvalid(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private static final CheckpointReplay.Result EMPTY_GENESIS = new CheckpointReplay.Result(
            Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), 0L, new HighWaterMarks(0, 0, 0, 0));

    private OfflineReconstruction() {
    }

    static Result reconstruct(
            Path source,
            LogScan scan,
            Manifest manifest,
            HistoryEnvelopeVerifier envelopes,
            HistoryCommitIndex commitIndex,
            HistoryTarget requested) {
        ResolvedHistoryTarget resolved = commitIndex.resolve(
                requested, manifest.databaseUuid(), manifest.integrityMode());
        long targetTransaction = resolved.resolvedTransactionId().value();
        Checkpoint selected = selectEligible(source, manifest, commitIndex, targetTransaction);
        CheckpointReplay.Result base;
        if (selected == null) {
            base = EMPTY_GENESIS;
        } else {
            base = validateSelected(selected, scan, manifest, envelopes, commitIndex);
        }
        resolved = withCheckpointFloor(resolved, base);
        LogReplay.ReplayResult replayed = LogReplay.replayThrough(scan, base, targetTransaction);
        return new Result(
                resolved,
                replayed.descriptors(),
                replayed.catalogBindings(),
                replayed.migrationPaths(),
                replayed.indexes(),
                replayed.objects(),
                resolved.oidHighWater());
    }

    /**
     * Raises the resolved OID high-water to the selected checkpoint's
     * allocator floor when that floor exceeds every committed identity in
     * the log (a State Restore import checkpoint). In every database the
     * log itself wrote, the floor equals the greatest committed OID at the
     * checkpoint transaction, so the resolved value is unchanged.
     */
    private static ResolvedHistoryTarget withCheckpointFloor(
            ResolvedHistoryTarget resolved, CheckpointReplay.Result base) {
        long floor = base.highWaterMarks().oidHighWater();
        if (floor <= 0 || floor == Long.MAX_VALUE || floor + 1 <= resolved.oidHighWater().value()) {
            return resolved;
        }
        return new ResolvedHistoryTarget(
                resolved.requestedTarget(),
                resolved.resolvedTransactionId(),
                resolved.commitTimestamp(),
                resolved.mutationCount(),
                resolved.mutationDigest(),
                resolved.chainHead(),
                resolved.signingKeyId(),
                Oid.of(floor + 1));
    }

    private static Checkpoint selectEligible(
            Path source, Manifest manifest, HistoryCommitIndex commitIndex, long throughTransaction) {
        Path directory = CheckpointLayout.directory(source);
        List<Long> sequences = new ArrayList<>();
        try (var entries = Files.list(directory)) {
            entries.filter(Files::isRegularFile)
                    .map(CheckpointLayout::sequenceOf)
                    .filter(java.util.OptionalLong::isPresent)
                    .mapToLong(java.util.OptionalLong::getAsLong)
                    .sorted()
                    .forEach(sequences::add);
        } catch (IOException exception) {
            return null;
        }
        Checkpoint best = null;
        for (long sequence : sequences) {
            Checkpoint candidate = decodeCandidate(directory, sequence);
            if (candidate == null) {
                continue;
            }
            Checkpoint.Header header = candidate.header();
            if (header.sequence() != sequence
                    || !header.databaseUuid().equals(manifest.databaseUuid())
                    || header.integrityMode() != manifest.integrityMode()
                    || header.transactionId() > throughTransaction
                    || (header.transactionId() != 0 && !commitIndex.isCommitted(header.transactionId()))) {
                continue;
            }
            if (best == null
                    || header.transactionId() > best.header().transactionId()
                    || (header.transactionId() == best.header().transactionId()
                            && header.sequence() > best.header().sequence())) {
                best = candidate;
            }
        }
        return best;
    }

    private static Checkpoint decodeCandidate(Path directory, long sequence) {
        try {
            byte[] encoded = Files.readAllBytes(CheckpointLayout.fileFor(directory, sequence));
            return Checkpoint.decode(encoded, CheckpointLayout.relativeName(sequence));
        } catch (IOException | RuntimeException exception) {
            return null;
        }
    }

    private static CheckpointReplay.Result validateSelected(
            Checkpoint selected,
            LogScan scan,
            Manifest manifest,
            HistoryEnvelopeVerifier envelopes,
            HistoryCommitIndex commitIndex) {
        Checkpoint.Header header = selected.header();
        String artifact = CheckpointLayout.relativeName(header.sequence());
        if (manifest.integrityMode() == IntegrityMode.SIGNED_HASH_CHAIN
                && !envelopes.signatureValid(selected)) {
            throw new EligibleCheckpointInvalid(
                    "The eligible checkpoint " + artifact + " does not carry a verifiable signature");
        }
        CheckpointReplay.Result replayed;
        try {
            replayed = CheckpointReplay.replay(selected);
        } catch (LogReplay.ReplayCorruption exception) {
            throw new EligibleCheckpointInvalid(
                    "The eligible checkpoint " + artifact + " is defective: " + exception.getMessage(), exception);
        }
        long transaction = header.transactionId();
        // A header high-water is an allocator floor: it must cover every
        // committed identity at its transaction, and may exceed the log's
        // greatest committed identity when a State Restore import established
        // the target-visible source floors in its post-import checkpoint
        // (deleted OIDs and dropped indexes leave no import record).
        if (header.oidHighWater() < commitIndex.greatestOidAt(transaction)
                || header.indexHighWater() < commitIndex.greatestIndexAt(transaction)) {
            throw new EligibleCheckpointInvalid(
                    "The eligible checkpoint " + artifact + " high-water marks do not cover the verified history");
        }
        LogReplay.ReplayResult genesis =
                LogReplay.replayThrough(scan, EMPTY_GENESIS, transaction);
        if (!genesis.descriptors().equals(replayed.descriptors())
                || !genesis.catalogBindings().equals(replayed.catalogBindings())
                || !genesis.migrationPaths().equals(replayed.migrationPaths())
                || !genesis.indexes().equals(replayed.indexes())
                || !genesis.objects().equals(replayed.objects())) {
            throw new EligibleCheckpointInvalid(
                    "The eligible checkpoint " + artifact
                            + " content does not match the committed history at its transaction");
        }
        return replayed;
    }
}
