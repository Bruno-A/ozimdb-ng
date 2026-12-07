package org.ozim.db.internal.storage.publication;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * Publishes one checkpoint generation through the durable-storage seam.
 *
 * <p>The sequence is fixed by the Storage Format Contract: write a
 * same-directory temporary, force it, atomically move it to its immutable
 * generation name, and synchronize the checkpoint directory. There is no copy
 * or delete fallback, and every published generation is retained.</p>
 *
 * <p>The final generation name is published only while the exclusive Directory
 * Lease is held, so the existence check and the move cannot race with another
 * writer. The seam's move operation can replace an existing target because the
 * mutable {@code MANIFEST} needs that capability; this immutable name never
 * relies on it.</p>
 */
public final class CheckpointPublication {

    private CheckpointPublication() {
    }

    /**
     * Publishes a new immutable checkpoint generation.
     *
     * @param databaseDirectory the database directory
     * @param checkpoint the encoded checkpoint
     * @param storage the durable-storage seam
     * @return the published generation file
     * @throws IllegalArgumentException when an argument is null
     * @throws PublicationException with {@code PUBLICATION_FAILED} when the layout or generation name is unusable
     *     before any durable effect, or {@code AMBIGUOUS_DURABLE_OUTCOME} when a durable operation cannot be proved
     */
    public static Path publish(Path databaseDirectory, Checkpoint checkpoint, DurableStorage storage) {
        if (databaseDirectory == null || checkpoint == null || storage == null) {
            throw new IllegalArgumentException("The database directory, checkpoint, and storage are required");
        }
        Path directory = CheckpointLayout.directory(databaseDirectory);
        long sequence = checkpoint.header().sequence();
        if (!Files.isDirectory(directory)) {
            throw new PublicationException(
                    PublicationFailure.PUBLICATION_FAILED,
                    "The checkpoint directory does not exist: " + directory,
                    new PublicationDetail(CheckpointLayout.DIRECTORY, null, sequence, "a directory", "absent"));
        }
        Path target = CheckpointLayout.fileFor(directory, sequence);
        if (Files.exists(target)) {
            throw new PublicationException(
                    PublicationFailure.PUBLICATION_FAILED,
                    "The checkpoint generation already exists: " + target,
                    new PublicationDetail(CheckpointLayout.relativeName(sequence), null, sequence, "absent", "present"));
        }
        String temporary = PublicationNames.temporaryName(target.getFileName().toString(), UUID.randomUUID());
        PublicationSequence.publish(
                directory.resolve(temporary),
                target,
                directory,
                checkpoint.encoded(),
                storage,
                new PublicationDetail(CheckpointLayout.relativeName(sequence), null, sequence, "a durable generation", "unknown"));
        return target;
    }
}
