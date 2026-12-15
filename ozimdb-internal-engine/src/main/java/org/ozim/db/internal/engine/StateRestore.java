package org.ozim.db.internal.engine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.ozim.db.api.Database;
import org.ozim.db.api.Oid;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.config.DurabilityUnsupportedReason;
import org.ozim.db.api.exception.DurabilityException;
import org.ozim.db.api.exception.ErrorCode;
import org.ozim.db.api.exception.OfflineErrorCode;
import org.ozim.db.api.exception.OfflineHistoryException;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.history.RestoreOptions;
import org.ozim.db.api.history.RestoreResult;
import org.ozim.db.api.integrity.IntegrityConfig;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.SigningKey;
import org.ozim.db.api.integrity.VerificationKey;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.integrity.VerificationStatus;
import org.ozim.db.api.internal.ApiInternals;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;
import org.ozim.db.internal.storage.log.CommitRequest;
import org.ozim.db.internal.storage.log.LogTransaction;
import org.ozim.db.internal.storage.log.MutationRecord;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.CheckpointBlock;
import org.ozim.db.internal.storage.publication.CheckpointContent;
import org.ozim.db.internal.storage.publication.CheckpointLayout;
import org.ozim.db.internal.storage.publication.CheckpointPublication;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.publication.ManifestPublication;
import org.ozim.db.internal.storage.publication.PublicationNames;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * OID-preserving State Restore into an isolated destination (ticket 25).
 *
 * <p>The verified source is never modified and exported JSON is never a
 * restore authority. A fresh database is built in a unique sibling staging
 * directory on the destination filesystem: normal creation publishes the
 * empty genesis pair under a new Database UUID and the resolved integrity
 * mode, then one atomic initial import transaction (transaction {@code 1})
 * installs every retained schema descriptor in ascending
 * {@code (Class ID, schema version)} order, the complete Index Catalog
 * visible at the target, and every live object at its preserved OID and
 * stored schema version. Source transaction IDs, signatures, and chain head
 * are not transplanted; the import commits under the new identity's own
 * chain. A post-import checkpoint then anchors the target-visible OID and
 * index high-water marks as header allocator floors, so identities deleted
 * or dropped before the target are never reused in the restored database.
 * The staged database is verified in full, destination occupancy is
 * rechecked, and the staging directory is published by one atomic move
 * plus a parent synchronization through the durable-storage seam. A move
 * that fails is a definitive {@code DESTINATION_IO_ERROR} with the
 * destination unchanged; a parent-sync failure after the move is instead
 * the ambiguous {@code PUBLICATION_FAILED}, because the destination was
 * already published and the best-effort cleanup delete may leave it in
 * place. Every staging failure removes the staging artifacts.</p>
 */
final class StateRestore {

    private StateRestore() {
    }

    static RestoreResult restore(
            Path source,
            VerificationReport report,
            Manifest manifest,
            OfflineReconstruction.Result result,
            long indexHighWater,
            Path destination,
            RestoreOptions options,
            DurableStorage storage) {
        requireNotWindows(destination);
        IntegrityMode sourceMode = manifest.integrityMode();
        IntegrityMode override = ApiInternals.integrityMode(options);
        IntegrityMode targetMode = override != null ? override : sourceMode;
        SigningKey signingKey = targetMode == IntegrityMode.SIGNED_HASH_CHAIN
                ? signedTargetKey(source, report, result, destination, options)
                : null;
        Path dest = validateDestination(source, destination, report, result);
        Oid oidHighWater = result.oidHighWater();
        long oidFloor = oidHighWater.value() - 1;
        List<MutationRecord> records;
        try {
            records = importRecords(result);
        } catch (SchemaValueCodecException | IllegalStateException failure) {
            throw offline(
                    OfflineErrorCode.DESTINATION_IO_ERROR, source, report, result, dest,
                    "The verified historical state cannot be encoded for the restored database: "
                            + failure.getMessage(),
                    failure);
        }
        Path parent = dest.getParent();
        Path staging = parent.resolve(
                PublicationNames.temporaryName(dest.getFileName().toString(), UUID.randomUUID()));
        boolean published = false;
        try {
            UUID newUuid = buildStaging(
                    staging, targetMode, signingKey, records, result, oidFloor, indexHighWater,
                    source, report, dest);
            validateStaging(
                    staging, newUuid, targetMode, signingKey, source, report, result, dest);
            validateDestination(source, dest, report, result);
            try {
                Files.move(staging, dest, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException failure) {
                throw offline(
                        OfflineErrorCode.DESTINATION_IO_ERROR, source, report, result, dest,
                        "The restored database cannot be published atomically; the destination is "
                                + "unchanged: " + failure.getMessage(),
                        failure);
            }
            published = true;
            try {
                storage.syncDirectory(parent);
            } catch (IOException failure) {
                deleteTreeQuietly(dest);
                published = false;
                boolean present = Files.exists(dest, LinkOption.NOFOLLOW_LINKS);
                throw offline(
                        OfflineErrorCode.PUBLICATION_FAILED, source, report, result, dest,
                        "The restored database was published by atomic move but its durability is "
                                + "ambiguous: the parent directory could not be confirmed durable, and "
                                + "the destination "
                                + (present
                                        ? "is still present; the outcome is unknown and must be checked "
                                                + "at " + dest
                                        : "was removed by cleanup, but no-effect is not proved")
                                + ": " + failure.getMessage(),
                        failure);
            }
            return ApiInternals.restoreResult(
                    manifest.databaseUuid(),
                    result.target().requestedTarget(),
                    result.target(),
                    sourceMode,
                    targetMode,
                    dest,
                    new RestoreResult.Counts(
                            schemaCount(result), result.indexes().size(), result.objects().size()),
                    oidHighWater,
                    report);
        } catch (OfflineHistoryException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw offline(
                    OfflineErrorCode.DESTINATION_IO_ERROR, source, report, result, dest,
                    "The restored database could not be built in staging: " + failure.getMessage(),
                    failure);
        } finally {
            if (!published) {
                deleteTreeQuietly(staging);
            }
        }
    }

    private static SigningKey signedTargetKey(
            Path source,
            VerificationReport report,
            OfflineReconstruction.Result result,
            Path destination,
            RestoreOptions options) {
        var provider = ApiInternals.signer(options);
        if (provider == null) {
            throw offline(
                    OfflineErrorCode.DESTINATION_IO_ERROR, source, report, result, destination,
                    "A signed State Restore target requires a signer in RestoreOptions; "
                            + "the integrity mode is never silently downgraded",
                    null);
        }
        SigningKey key;
        try {
            key = provider.activeKey();
        } catch (RuntimeException failure) {
            throw offline(
                    OfflineErrorCode.DESTINATION_IO_ERROR, source, report, result, destination,
                    "The restore signing-key provider failed: " + failure.getMessage(),
                    failure);
        }
        if (key == null) {
            throw offline(
                    OfflineErrorCode.DESTINATION_IO_ERROR, source, report, result, destination,
                    "The restore signing-key provider returned no active key", null);
        }
        return key;
    }

    /**
     * Validates the source/destination safety rules and returns the absolute,
     * normalized destination. Containment is judged before occupancy, so an
     * ancestor of the source fails as aliasing even though it is also
     * nonempty.
     */
    private static Path validateDestination(
            Path source, Path destination, VerificationReport report, OfflineReconstruction.Result result) {
        Path dest = destination.toAbsolutePath().normalize();
        Path parent = dest.getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw offline(
                    OfflineErrorCode.DESTINATION_IO_ERROR, source, report, result, dest,
                    "The destination parent must exist; missing parents are not created: " + parent, null);
        }
        Path sourceReal;
        try {
            if (Files.isSymbolicLink(source) || !Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
                throw new IOException("not an existing real directory");
            }
            sourceReal = source.toRealPath();
        } catch (IOException failure) {
            throw offline(
                    OfflineErrorCode.DESTINATION_IO_ERROR, source, report, result, dest,
                    "The restore source is not an existing real directory: " + source, failure);
        }
        Path destCompared;
        try {
            destCompared = parent.toRealPath().resolve(dest.getFileName());
        } catch (IOException failure) {
            throw offline(
                    OfflineErrorCode.DESTINATION_IO_ERROR, source, report, result, dest,
                    "The destination parent could not be resolved: " + parent, failure);
        }
        if (destCompared.equals(sourceReal)
                || destCompared.startsWith(sourceReal)
                || sourceReal.startsWith(destCompared)) {
            throw offline(
                    OfflineErrorCode.DESTINATION_IO_ERROR, source, report, result, dest,
                    "The restore destination must be distinct from the source and neither may "
                            + "contain the other: " + dest,
                    null);
        }
        if (Files.exists(dest, LinkOption.NOFOLLOW_LINKS)) {
            boolean emptyDirectory = !Files.isSymbolicLink(dest)
                    && Files.isDirectory(dest, LinkOption.NOFOLLOW_LINKS)
                    && isEmpty(dest);
            if (!emptyDirectory) {
                throw offline(
                        OfflineErrorCode.DESTINATION_NOT_EMPTY, source, report, result, dest,
                        "The restore destination exists and is not a completely empty real directory: "
                                + dest,
                        null);
            }
        }
        return dest;
    }

    private static boolean isEmpty(Path directory) {
        try (Stream<Path> entries = Files.list(directory)) {
            return entries.findAny().isEmpty();
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
    }

    private static List<MutationRecord> importRecords(OfflineReconstruction.Result result)
            throws SchemaValueCodecException {
        List<MutationRecord> records = new ArrayList<>();
        for (Map.Entry<ClassId, Map<Integer, SchemaDescriptor>> entry : result.descriptors().entrySet()) {
            ClassId classId = entry.getKey();
            DurableCatalogBinding binding = result.catalogBindings().get(classId);
            if (binding == null) {
                throw new IllegalStateException(
                        "The retained catalog has no current binding for Class ID " + classId);
            }
            List<DurableMigrationPath> paths = result.migrationPaths().getOrDefault(classId, List.of());
            for (Map.Entry<Integer, SchemaDescriptor> versioned : entry.getValue().entrySet()) {
                boolean current = versioned.getKey() == binding.targetVersion();
                records.add(new MutationRecord.SchemaDefine(
                        classId.value(),
                        versioned.getKey(),
                        SchemaValueCodec.encodeSchemaDefineBody(
                                versioned.getValue(),
                                current ? binding : null,
                                current && !paths.isEmpty() ? paths : null)));
            }
        }
        for (var descriptor : result.indexes().values()) {
            records.add(new MutationRecord.IndexDefine(
                    descriptor.indexId().value(), SchemaValueCodec.encodeIndexDefineBody(descriptor)));
        }
        for (Map.Entry<Oid, org.ozim.db.api.schema.IRObject> entry : result.objects().entrySet()) {
            var object = entry.getValue();
            Map<Integer, SchemaDescriptor> versions = result.descriptors().get(object.classId());
            SchemaDescriptor descriptor = versions == null ? null : versions.get(object.schemaVersion());
            if (descriptor == null) {
                throw new IllegalStateException(
                        "The retained object " + entry.getKey() + " names a descriptor that is not retained: "
                                + object.classId() + "/" + object.schemaVersion());
            }
            records.add(new MutationRecord.ObjectPut(
                    entry.getKey().value(),
                    object.classId().value(),
                    object.schemaVersion(),
                    descriptor.fields().size(),
                    SchemaValueCodec.encodeObjectPutBody(object, descriptor)));
        }
        return records;
    }

    private static int schemaCount(OfflineReconstruction.Result result) {
        return result.descriptors().values().stream().mapToInt(Map::size).sum();
    }

    private static UUID buildStaging(
            Path staging,
            IntegrityMode targetMode,
            SigningKey signingKey,
            List<MutationRecord> records,
            OfflineReconstruction.Result result,
            long oidFloor,
            long indexFloor,
            Path source,
            VerificationReport report,
            Path dest) {
        IntegrityConfig.Builder integrity = IntegrityConfig.builder().mode(targetMode);
        if (targetMode == IntegrityMode.SIGNED_HASH_CHAIN) {
            VerificationKey trusted = new VerificationKey(signingKey.id(), signingKey.publicKey());
            integrity = integrity.signer(() -> signingKey).verifier(() -> List.of(trusted));
        }
        try (Database database = Database.builder(staging).integrity(integrity.build()).open()) {
            EngineDatabase engine = (EngineDatabase) database;
            UUID newUuid = engine.databaseUuid();
            if (!records.isEmpty()) {
                LogTransaction transaction = engine.log().beginImport();
                if (transaction.transactionId() != 1) {
                    throw new IllegalStateException(
                            "The import transaction of a fresh database must be transaction 1");
                }
                for (MutationRecord record : records) {
                    transaction.append(record);
                }
                Instant timestamp = Instant.now();
                IntegrityKeys keys = engine.integrityKeys();
                byte[] previous = keys.chainHead(newUuid);
                byte[] next = keys.advance(
                        previous, newUuid, 1, timestamp.getEpochSecond(), timestamp.getNano(),
                        transaction.mutationCount(), transaction.mutationDigest());
                byte[] extension = keys.commitExtension(previous, next, newUuid, 1);
                transaction.commit(CommitRequest.of(timestamp, extension));
                publishImportCheckpoint(
                        engine, staging, targetMode, result, oidFloor, indexFloor, next);
            }
            return newUuid;
        } catch (OfflineHistoryException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw offline(
                    OfflineErrorCode.DESTINATION_IO_ERROR, source, report, result, dest,
                    "The restored database could not be built in staging: " + failure.getMessage(),
                    failure);
        }
    }

    private static void publishImportCheckpoint(
            EngineDatabase engine,
            Path staging,
            IntegrityMode targetMode,
            OfflineReconstruction.Result result,
            long oidFloor,
            long indexFloor,
            byte[] chainHead) {
        IntegrityKeys keys = engine.integrityKeys();
        List<byte[]> schemaEntries = new ArrayList<>();
        for (Map<Integer, SchemaDescriptor> versions : result.descriptors().values()) {
            for (SchemaDescriptor descriptor : versions.values()) {
                schemaEntries.add(SchemaValueCodec.encodeCheckpointDescriptor(descriptor));
            }
        }
        for (DurableCatalogBinding binding : result.catalogBindings().values()) {
            schemaEntries.add(SchemaValueCodec.encodeCheckpointBinding(binding));
        }
        for (Map.Entry<ClassId, List<DurableMigrationPath>> entry : result.migrationPaths().entrySet()) {
            for (DurableMigrationPath path : entry.getValue()) {
                schemaEntries.add(SchemaValueCodec.encodeCheckpointMigrationPath(entry.getKey(), path));
            }
        }
        List<byte[]> indexEntries = new ArrayList<>();
        for (var descriptor : result.indexes().values()) {
            indexEntries.add(SchemaValueCodec.encodeCheckpointIndexDefinition(descriptor));
        }
        List<byte[]> objectEntries = new ArrayList<>();
        for (Map.Entry<Oid, org.ozim.db.api.schema.IRObject> entry : result.objects().entrySet()) {
            var object = entry.getValue();
            SchemaDescriptor descriptor =
                    result.descriptors().get(object.classId()).get(object.schemaVersion());
            objectEntries.add(SchemaValueCodec.encodeCheckpointObject(entry.getKey(), object, descriptor));
        }
        long sequence;
        try {
            sequence = highestSequence(staging) + 1;
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
        Checkpoint.Header header = new Checkpoint.Header(
                engine.databaseUuid(),
                sequence,
                1,
                Instant.now(),
                targetMode,
                schemaCount(result),
                result.indexes().size(),
                result.objects().size(),
                Math.max(oidFloor, greatestObject(result)),
                Math.max(indexFloor, greatestIndex(result)),
                1);
        List<CheckpointBlock.Frame> blocks = new ArrayList<>();
        blocks.addAll(CheckpointContent.chunk(CheckpointBlock.TYPE_SCHEMA, schemaEntries));
        blocks.addAll(CheckpointContent.chunk(CheckpointBlock.TYPE_INDEX_DEFINITION, indexEntries));
        blocks.addAll(CheckpointContent.chunk(CheckpointBlock.TYPE_OBJECT, objectEntries));
        Checkpoint checkpoint = Checkpoint.capture(header, blocks, keys.checkpointSigner());
        Manifest genesis;
        try {
            genesis = Manifest.decode(
                    Files.readAllBytes(staging.resolve(PublicationNames.MANIFEST)),
                    PublicationNames.MANIFEST);
        } catch (IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        }
        Manifest manifest = Manifest.initial(
                engine.databaseUuid(), targetMode, genesis.createdAt(), checkpoint, chainHead,
                keys.manifestSigner());
        CheckpointPublication.publish(staging, checkpoint, engine.storage());
        ManifestPublication.replace(staging, manifest, engine.storage());
    }

    private static long greatestObject(OfflineReconstruction.Result result) {
        return result.objects().isEmpty() ? 0 : java.util.Collections.max(result.objects().keySet()).value();
    }

    private static long greatestIndex(OfflineReconstruction.Result result) {
        return result.indexes().isEmpty() ? 0 : java.util.Collections.max(result.indexes().keySet()).value();
    }

    private static long highestSequence(Path staging) throws IOException {
        Path checkpoints = CheckpointLayout.directory(staging);
        if (!Files.isDirectory(checkpoints)) {
            return 0;
        }
        try (Stream<Path> entries = Files.list(checkpoints)) {
            long highest = 0;
            for (Path entry : entries.toList()) {
                var sequence = CheckpointLayout.sequenceOf(entry);
                if (sequence.isPresent()) {
                    highest = Math.max(highest, sequence.getAsLong());
                }
            }
            return highest;
        }
    }

    private static void validateStaging(
            Path staging,
            UUID newUuid,
            IntegrityMode targetMode,
            SigningKey signingKey,
            Path source,
            VerificationReport report,
            OfflineReconstruction.Result result,
            Path dest) {
        OfflineOptions.Builder options = OfflineOptions.builder().expectDatabaseUuid(newUuid);
        if (targetMode == IntegrityMode.SIGNED_HASH_CHAIN) {
            VerificationKey trusted = new VerificationKey(signingKey.id(), signingKey.publicKey());
            options = options.verificationKeys(() -> List.of(trusted));
        }
        VerificationReport staged = new FullHistoryVerifier(staging, options.build()).verify();
        if (staged.status() != VerificationStatus.VALID) {
            throw new OfflineHistoryException(
                    OfflineErrorCode.DESTINATION_IO_ERROR,
                    "restore",
                    EngineOfflineHistory.context(
                            source, result.target().requestedTarget(), result.target(), null, dest, staged),
                    "The staged restored database failed validation: " + staged.firstFailure()
                            .map(failure -> failure.code() + " at " + failure.artifact())
                            .orElse(staged.status().name()),
                    null);
        }
    }

    private static void requireNotWindows(Path destination) {
        String osName = System.getProperty("os.name");
        if (osName == null || !osName.toLowerCase(Locale.ROOT).startsWith("windows")) {
            return;
        }
        throw new DurabilityException(
                ErrorCode.DURABILITY_UNSUPPORTED,
                "restore",
                new DurabilityException.Context(
                        DurabilityProfile.strictLocal(),
                        destination,
                        osName,
                        DurabilityUnsupportedReason.WINDOWS_DIRECTORY_SYNC_UNAVAILABLE),
                "State Restore publishes by atomic move and directory synchronization, which Java 17 "
                        + "cannot synchronize on " + osName + ".",
                null);
    }

    private static OfflineHistoryException offline(
            OfflineErrorCode code,
            Path source,
            VerificationReport report,
            OfflineReconstruction.Result result,
            Path destination,
            String message,
            Throwable cause) {
        return new OfflineHistoryException(
                code,
                "restore",
                EngineOfflineHistory.context(
                        source,
                        result == null ? null : result.target().requestedTarget(),
                        result == null ? null : result.target(),
                        null,
                        destination,
                        report),
                message,
                cause);
    }

    private static void deleteTreeQuietly(Path path) {
        try {
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                return;
            }
            try (Stream<Path> walk = Files.walk(path)) {
                for (Path entry : walk.sorted((a, b) -> b.compareTo(a)).toList()) {
                    try {
                        Files.deleteIfExists(entry);
                    } catch (IOException | RuntimeException ignored) {
                        // Best-effort residue cleanup; the primary failure is already reported.
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
            // Best-effort residue cleanup; the primary failure is already reported.
        }
    }
}
