package org.ozim.db.internal.engine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.ozim.db.api.Oid;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.SchemaDescriptor;
import org.ozim.db.internal.schema.codec.DurableCatalogBinding;
import org.ozim.db.internal.schema.codec.DurableMigrationPath;
import org.ozim.db.internal.schema.codec.SchemaValueCodec;
import org.ozim.db.internal.storage.log.HighWaterMarks;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.CheckpointBlock;
import org.ozim.db.internal.storage.publication.CheckpointContent;
import org.ozim.db.internal.storage.publication.CheckpointLayout;
import org.ozim.db.internal.storage.publication.CheckpointPublication;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.publication.ManifestPublication;
import org.ozim.db.internal.storage.publication.PublicationException;
import org.ozim.db.internal.storage.publication.PublicationFailure;
import org.ozim.db.internal.storage.seam.CheckpointControlInjection;

/**
 * Captures and publishes non-genesis checkpoints of one database handle.
 *
 * <p>The publisher implements the capture, single-flight, and retry policy of
 * <em>Checkpoint Publication Concurrency and Retry</em>: it takes the serialized
 * writer position briefly to freeze one immutable unit, releases that position
 * before any encoding or file work, publishes at most one generation at a time,
 * and keeps at most one coalesced follow-up. The durable artifact layout and
 * the publication order belong to <em>Version 1 Storage Format Contract</em>.</p>
 */
final class CheckpointPublisher implements CheckpointControlInjection.Listener {

    private final EngineDatabase database;
    private final Instant createdAt;
    private final CheckpointControlInjection.Control control;
    private final Object monitor = new Object();

    private long highestSequence;
    private long lastCheckpointTransactionId;
    private boolean running;
    private boolean dirty;
    private boolean closed;
    private RuntimeException failure;

    CheckpointPublisher(
            EngineDatabase database,
            Manifest initialManifest,
            CheckpointControlInjection.Control control) {
        this.database = database;
        this.createdAt = initialManifest.createdAt();
        this.control = control;
        this.lastCheckpointTransactionId = initialManifest.transactionId();
        this.highestSequence = highestFinalSequence(database.directory());
        if (control != null) {
            control.attach(this);
        }
    }

    @Override
    public void requestCheckpoint() {
        synchronized (monitor) {
            if (closed || database.isClosedOrClosing()) {
                throw EngineFailures.databaseClosed(database.directory(), database.databaseUuid(), database.stateName());
            }
            if (database.isPoisoned()) {
                throw database.poisoned(null);
            }
            if (database.isFailed()) {
                throw database.failed();
            }
            if (!database.isOpen()) {
                throw EngineFailures.databaseClosed(database.directory(), database.databaseUuid(), database.stateName());
            }
            if (running) {
                dirty = true;
                return;
            }
            running = true;
            dirty = false;
            failure = null;
            Thread worker = new Thread(this::publishFlights, "ozimdb-checkpoint-" + database.databaseUuid());
            worker.setDaemon(true);
            worker.start();
        }
    }

    @Override
    public void awaitCheckpoint() {
        RuntimeException terminal = awaitIdle();
        if (terminal != null) {
            throw terminal;
        }
    }

    void afterCommit() {
        synchronized (monitor) {
            long cadence = control == null ? 10_000L : control.cadence();
            long committed = database.state().lastCommittedTransactionId();
            if (closed || committed - lastCheckpointTransactionId < cadence) {
                return;
            }
        }
        try {
            requestCheckpoint();
        } catch (RuntimeException ignored) {
            // Checkpoint scheduling never changes the outcome of a durable commit.
        }
    }

    void close() {
        synchronized (monitor) {
            closed = true;
        }
        awaitIdle();
        if (control != null) {
            control.detach(this);
        }
    }

    private void publishFlights() {
        while (true) {
            Capture completed = null;
            try {
                completed = capture();
                publishWithOneRetry(completed);
            } catch (RuntimeException exception) {
                failure = exception;
            }
            synchronized (monitor) {
                if (failure == null && completed != null) {
                    lastCheckpointTransactionId = completed.state().lastCommittedTransactionId();
                }
                if (failure == null
                        && dirty
                        && !closed
                        && completed != null
                        && database.state().lastCommittedTransactionId()
                                > completed.state().lastCommittedTransactionId()) {
                    dirty = false;
                    continue;
                }
                dirty = false;
                running = false;
                monitor.notifyAll();
                return;
            }
        }
    }

    private RuntimeException awaitIdle() {
        boolean interrupted = false;
        synchronized (monitor) {
            while (running) {
                try {
                    monitor.wait();
                } catch (InterruptedException exception) {
                    interrupted = true;
                }
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        return failure;
    }

    private Capture capture() {
        boolean acquired = false;
        try {
            try {
                acquired = database.tryAcquireWriter();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            if (!acquired) {
                throw EngineFailures.writerTimeout(
                        database.directory(), database.databaseUuid(), database.writerTimeout());
            }
            if (database.isPoisoned()) {
                throw database.poisoned(null);
            }
            if (database.isFailed()) {
                throw database.failed();
            }
            if (!database.isOpen()) {
                throw EngineFailures.databaseClosed(database.directory(), database.databaseUuid(), database.stateName());
            }
            if (highestSequence == CheckpointLayout.maximumSequence()) {
                throw EngineFailures.publicationFailed(
                        database.durabilityProfile(),
                        database.directory(),
                        "The checkpoint generation sequence is exhausted",
                        null);
            }
            long sequence = highestSequence + 1;
            highestSequence = sequence;
            return new Capture(
                    database.state(),
                    database.log().highWaterMarks(),
                    sequence,
                    Instant.now(),
                    database.integrityKeys().checkpointSigner(),
                    database.integrityKeys().manifestSigner());
        } finally {
            if (acquired) {
                database.releaseWriter();
            }
        }
    }

    private void publishWithOneRetry(Capture capture) {
        try {
            publish(capture);
            return;
        } catch (PublicationException first) {
            if (first.failure() != PublicationFailure.PUBLICATION_FAILED) {
                throw mapPublicationFailure(first);
            }
        }
        try {
            publish(capture);
        } catch (PublicationException second) {
            throw mapPublicationFailure(second);
        }
    }

    private RuntimeException mapPublicationFailure(PublicationException exception) {
        RuntimeException mapped = EngineFailures.map(
                exception,
                database.durabilityProfile(),
                database.directory(),
                "The checkpoint generation could not be published");
        if (exception.failure() != PublicationFailure.PUBLICATION_FAILED) {
            database.poison(mapped);
        }
        return mapped;
    }

    private void publish(Capture capture) {
        DatabaseState state = capture.state();
        List<byte[]> schemaEntries = new ArrayList<>();
        long schemaCount = 0;
        for (Map<Integer, SchemaDescriptor> versions : state.descriptors().values()) {
            for (SchemaDescriptor descriptor : versions.values()) {
                schemaEntries.add(SchemaValueCodec.encodeCheckpointDescriptor(descriptor));
                schemaCount++;
            }
        }
        for (DurableCatalogBinding binding : state.catalogBindings().values()) {
            schemaEntries.add(SchemaValueCodec.encodeCheckpointBinding(binding));
        }
        for (Map.Entry<ClassId, List<DurableMigrationPath>> entry : state.migrationPaths().entrySet()) {
            for (DurableMigrationPath path : entry.getValue()) {
                schemaEntries.add(SchemaValueCodec.encodeCheckpointMigrationPath(entry.getKey(), path));
            }
        }
        List<byte[]> indexEntries = new ArrayList<>();
        for (org.ozim.db.api.index.IndexDescriptor descriptor : state.indexes().values()) {
            indexEntries.add(SchemaValueCodec.encodeCheckpointIndexDefinition(descriptor));
        }
        List<byte[]> objectEntries = new ArrayList<>();
        for (Map.Entry<Oid, IRObject> entry : state.objects().entrySet()) {
            IRObject object = entry.getValue();
            SchemaDescriptor descriptor = state.descriptor(object.classId(), object.schemaVersion());
            objectEntries.add(SchemaValueCodec.encodeCheckpointObject(entry.getKey(), object, descriptor));
        }
        HighWaterMarks marks = capture.marks();
        Checkpoint.Header header = new Checkpoint.Header(
                database.databaseUuid(),
                capture.sequence(),
                state.lastCommittedTransactionId(),
                capture.capturedAt(),
                database.integrityKeys().mode(),
                schemaCount,
                state.indexes().size(),
                state.objects().size(),
                marks.oidHighWater(),
                marks.indexHighWater(),
                marks.transactionHighWater());
        List<CheckpointBlock.Frame> blocks = new ArrayList<>();
        blocks.addAll(CheckpointContent.chunk(CheckpointBlock.TYPE_SCHEMA, schemaEntries));
        blocks.addAll(CheckpointContent.chunk(CheckpointBlock.TYPE_INDEX_DEFINITION, indexEntries));
        blocks.addAll(CheckpointContent.chunk(CheckpointBlock.TYPE_OBJECT, objectEntries));
        Checkpoint checkpoint = Checkpoint.capture(header, blocks, capture.checkpointSigner());
        Manifest manifest = Manifest.initial(
                database.databaseUuid(),
                database.integrityKeys().mode(),
                createdAt,
                checkpoint,
                state.chainHead(),
                capture.manifestSigner());
        CheckpointPublication.publish(database.directory(), checkpoint, database.storage());
        if (database.isPoisoned()) {
            throw database.poisoned(null);
        }
        ManifestPublication.replace(database.directory(), manifest, database.storage());
    }

    private static long highestFinalSequence(Path directory) {
        Path checkpoints = CheckpointLayout.directory(directory);
        if (!Files.isDirectory(checkpoints)) {
            return 0;
        }
        long highest = 0;
        try (Stream<Path> entries = Files.list(checkpoints)) {
            for (Path entry : entries.toList()) {
                var sequence = CheckpointLayout.sequenceOf(entry);
                if (sequence.isPresent()) {
                    highest = Math.max(highest, sequence.getAsLong());
                }
            }
            return highest;
        } catch (IOException exception) {
            throw new java.io.UncheckedIOException("The retained checkpoint generations could not be listed", exception);
        }
    }

    private record Capture(
            DatabaseState state,
            HighWaterMarks marks,
            long sequence,
            Instant capturedAt,
            Checkpoint.Signer checkpointSigner,
            Manifest.Signer manifestSigner) {
    }
}
