package org.ozim.db.internal.engine;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.ozim.db.api.Database;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.internal.schema.codec.SchemaValueCodecException;
import org.ozim.db.internal.storage.log.LogScan;
import org.ozim.db.internal.storage.log.MutationLog;
import org.ozim.db.internal.storage.log.MutationLogConfig;
import org.ozim.db.internal.storage.log.MutationLogException;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.CheckpointPublication;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.publication.ManifestPublication;
import org.ozim.db.internal.storage.publication.PublicationException;
import org.ozim.db.internal.storage.publication.PublicationFailure;
import org.ozim.db.internal.storage.publication.PublicationNames;
import org.ozim.db.internal.storage.seam.DurableStorage;
import org.ozim.db.internal.storage.seam.DurableStorageInjection;

/**
 * The engine's durable open.
 *
 * <p>It performs the static integrity preflight before any side effect, creates
 * or classifies the directory, acquires the in-process fair lock and the live OS
 * Directory Lease, runs the capability probe under that lease, and publishes the
 * durable genesis pair before returning a handle. Every failure after the lease
 * is acquired releases it through the proven-cleanup path.</p>
 */
final class DatabaseOpen {

    private DatabaseOpen() {
    }

    static Database open(EngineConfiguration configuration) {
        Path directory = configuration.directory().toAbsolutePath().normalize();
        DurabilityProfile profile = configuration.durabilityProfile();
        IntegrityKeys keys = IntegrityKeys.snapshot(configuration);
        LeaseAwareStorage leaseStorage = new LeaseAwareStorage();
        DurableStorage storage = DurableStorageInjection.decorate(leaseStorage);
        prepareTarget(directory, storage, profile);
        Path key = lockKey(directory, profile);
        DirectoryLease lease = DirectoryLease.acquire(directory, key, configuration.leaseTimeout());
        leaseStorage.attach(lease);
        try {
            DirectoryClassifier.Result classification = DirectoryClassifier.classify(directory, profile);
            if (classification.outcome() == DirectoryClassifier.Outcome.REOPEN) {
                PublishedAuthority authority = loadReopen(
                        directory, configuration.integrityMode(), keys, classification.hasSegments(), profile, storage);
                return attach(directory, authority, configuration, keys, storage, lease);
            }
            return create(directory, configuration, keys, storage, lease, profile);
        } catch (RuntimeException failure) {
            throw cleanup(directory, lease, storage, failure);
        }
    }

    private static Database create(
            Path directory,
            EngineConfiguration configuration,
            IntegrityKeys keys,
            DurableStorage storage,
            DirectoryLease lease,
            DurabilityProfile profile) {
        CapabilityProbe.run(directory, storage, profile);
        createLayoutDirectory(directory.resolve(PublicationNames.MUTATIONS), directory, profile);
        createLayoutDirectory(directory.resolve(PublicationNames.CHECKPOINTS), directory, profile);
        try {
            storage.syncDirectory(directory);
        } catch (IOException exception) {
            throw EngineFailures.ambiguous(
                    profile, directory, "The database layout could not be confirmed durable", exception);
        }
        UUID databaseUuid = UUID.randomUUID();
        Instant createdAt = Instant.now();
        lease.writeMetadata(databaseUuid, storage, profile);
        IntegrityMode mode = configuration.integrityMode();
        Checkpoint checkpoint = Checkpoint.genesis(databaseUuid, mode, Instant.now(), keys.checkpointSigner());
        Manifest manifest = Manifest.initial(
                databaseUuid, mode, createdAt, checkpoint, keys.chainHead(databaseUuid), keys.manifestSigner());
        try {
            CheckpointPublication.publish(directory, checkpoint, storage);
            ManifestPublication.replace(directory, manifest, storage);
        } catch (PublicationException exception) {
            throw EngineFailures.map(exception, profile, directory, "The genesis pair could not be published");
        }
        PublishedAuthority authority = loadReopen(directory, mode, keys, false, profile, storage);
        return attach(directory, authority, configuration, keys, storage, lease);
    }

    private static PublishedAuthority loadReopen(
            Path directory,
            IntegrityMode mode,
            IntegrityKeys keys,
            boolean hasSegments,
            DurabilityProfile profile,
            DurableStorage storage) {
        try {
            return PublishedAuthority.load(directory, mode, keys, storage);
        } catch (PublicationException failure) {
            if (failure.failure() == PublicationFailure.IO_ERROR
                    || failure.failure() == PublicationFailure.AMBIGUOUS_DURABLE_OUTCOME) {
                throw EngineFailures.map(failure, profile, directory, "The authoritative artifacts could not be read");
            }
            if (hasSegments) {
                throw EngineFailures.map(failure, profile, directory, "The authoritative artifacts are invalid");
            }
            throw EngineFailures.creationIncomplete(
                    directory, "The genesis pair is partial or invalid: " + failure.getMessage(), failure);
        }
    }

    private static Database attach(
            Path directory,
            PublishedAuthority authority,
            EngineConfiguration configuration,
            IntegrityKeys keys,
            DurableStorage storage,
            DirectoryLease lease) {
        DurabilityProfile profile = configuration.durabilityProfile();
        MutationLogConfig logConfig = MutationLogConfig.builder(
                        directory.resolve(PublicationNames.MUTATIONS),
                        authority.databaseUuid(),
                        authority.integrityMode(),
                        storage)
                .build();
        LogScan scan;
        try {
            scan = MutationLog.inspect(logConfig);
        } catch (MutationLogException exception) {
            throw EngineFailures.mapLogFailure(exception, profile, directory, "The mutation log could not be read");
        }
        CheckpointReplay.Result checkpoint;
        LogReplay.ReplayResult replay;
        try {
            checkpoint = CheckpointReplay.replay(authority.checkpoint());
            replay = LogReplay.replay(scan, checkpoint);
        } catch (SchemaValueCodecException exception) {
            throw EngineFailures.codecCorruption(
                    exception, profile, directory, "A committed schema or object payload is malformed");
        } catch (LogReplay.ReplayCorruption exception) {
            throw EngineFailures.replayCorruption(exception, profile, directory);
        }
        byte[] chainHead = chainHead(authority, scan, keys, profile, directory);
        DatabaseState replayed = DatabaseState.initial(
                replay.descriptors(),
                replay.catalogBindings(),
                replay.migrationPaths(),
                Map.of(),
                Map.of(),
                Map.of(),
                replay.indexes(),
                pendingIndexes(replay, Map.of(), configuration),
                replay.objects(),
                replay.lastCommittedTransactionId(),
                chainHead);
        StartupRegistration.Bindings startup =
                StartupRegistration.resolve(configuration.schemas(), replayed);
        DatabaseState state = startup.byClassId().isEmpty()
                        && startup.runtimeBindings().isEmpty()
                        && startup.upcasters().isEmpty()
                ? replayed
                : DatabaseState.initial(
                        replay.descriptors(),
                        replay.catalogBindings(),
                        replay.migrationPaths(),
                        startup.upcasters(),
                        startup.byClassId(),
                        startup.runtimeBindings(),
                        replay.indexes(),
                        pendingIndexes(replay, startup.upcasters(), configuration),
                        replay.objects(),
                        replay.lastCommittedTransactionId(),
                        chainHead);
        MutationLog log;
        try {
            log = MutationLog.openRecovering(logConfig, checkpoint.highWaterMarks());
        } catch (MutationLogException exception) {
            throw EngineFailures.mapLogFailure(exception, profile, directory, "The mutation log could not be recovered");
        }
        authority.confirm(storage, profile, log.activeSegmentSequence());
        return new EngineDatabase(
                directory,
                authority.databaseUuid(),
                storage,
                lease,
                log,
                state,
                keys,
                profile,
                configuration.writerTimeout(),
                authority.manifest(),
                configuration.tokenizers());
    }

    /**
     * Recomputes the internally pending definitions of the recovered generation:
     * available indexes rebuild from authoritative state, while custom-tokenizer
     * and migration-dependent definitions stay pending until matching executables
     * are registered with this handle.
     */
    private static java.util.Set<org.ozim.db.api.index.IndexId> pendingIndexes(
            LogReplay.ReplayResult replay,
            Map<org.ozim.db.api.schema.ClassId, Map<org.ozim.db.internal.schema.codec.DurableMigrationStep,
                    org.ozim.db.api.schema.Upcaster>> upcasters,
            EngineConfiguration configuration) {
        return IndexEvolution.pendingIndexes(
                replay.indexes().values(),
                classId -> new java.util.ArrayList<>(
                        replay.descriptors().getOrDefault(classId, Map.of()).values()),
                upcasters,
                configuration.tokenizers().keySet());
    }

    private static byte[] chainHead(
            PublishedAuthority authority,
            LogScan scan,
            IntegrityKeys keys,
            DurabilityProfile profile,
            Path directory) {
        return CommitChainVerifier.verify(authority, scan, keys, profile, directory);
    }

    private static void prepareTarget(Path directory, DurableStorage storage, DurabilityProfile profile) {
        if (Files.isSymbolicLink(directory)) {
            throw EngineFailures.invalidDirectory(directory, "The final database path must not be a symlink");
        }
        if (Files.exists(directory, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                throw EngineFailures.invalidDirectory(directory, "The final database path is not a directory");
            }
            return;
        }
        Path parent = directory.getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw EngineFailures.invalidDirectory(
                    directory, "The parent directory is missing; parents are never created recursively");
        }
        try {
            Files.createDirectory(directory);
        } catch (FileAlreadyExistsException exception) {
            if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                throw EngineFailures.invalidDirectory(directory, "The final database path is not a directory");
            }
        } catch (IOException exception) {
            throw EngineFailures.ioError(profile, directory, "The database directory could not be created", exception);
        }
        try {
            storage.syncDirectory(parent);
        } catch (IOException exception) {
            throw EngineFailures.ambiguous(
                    profile, parent, "The new database directory name could not be confirmed durable", exception);
        }
    }

    private static Path lockKey(Path directory, DurabilityProfile profile) {
        Path parent = directory.getParent();
        if (parent == null) {
            throw EngineFailures.invalidDirectory(directory, "The final database path has no parent directory");
        }
        try {
            return parent.toRealPath().resolve(directory.getFileName());
        } catch (IOException exception) {
            throw EngineFailures.ioError(profile, parent, "The parent directory could not be resolved", exception);
        }
    }

    private static void createLayoutDirectory(Path path, Path databaseDirectory, DurabilityProfile profile) {
        if (Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                throw EngineFailures.invalidDirectory(
                        databaseDirectory, "The layout path is not a directory: " + path.getFileName());
            }
            return;
        }
        try {
            Files.createDirectory(path);
        } catch (IOException exception) {
            throw EngineFailures.ioError(
                    profile, path, "The layout directory could not be created: " + path.getFileName(), exception);
        }
    }

    private static RuntimeException cleanup(
            Path directory, DirectoryLease lease, DurableStorage storage, RuntimeException failure) {
        try {
            storage.releaseLock(lease.lockPath());
        } catch (IOException exception) {
            failure.addSuppressed(exception);
        }
        if (!lease.isReleased()) {
            return EngineFailures.closeFailed(
                    directory,
                    null,
                    "The failed open could not release the Directory Lease",
                    lease.observations(),
                    failure);
        }
        return failure;
    }
}
