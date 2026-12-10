package org.ozim.db.internal.storage.publication;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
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
            return adopt(target, directory, checkpoint, storage);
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

    private static Path adopt(
            Path target, Path directory, Checkpoint checkpoint, DurableStorage storage) {
        long sequence = checkpoint.header().sequence();
        byte[] existing;
        try {
            existing = Files.readAllBytes(target);
        } catch (IOException exception) {
            throw new PublicationException(
                    PublicationFailure.IO_ERROR,
                    "The existing final checkpoint could not be read",
                    new PublicationDetail(
                            CheckpointLayout.relativeName(sequence), null, sequence, "readable bytes", "unreadable"),
                    exception);
        }
        if (!Arrays.equals(existing, checkpoint.encoded())) {
            throw new PublicationException(
                    PublicationFailure.CORRUPTION,
                    "An immutable checkpoint generation name contains conflicting content",
                    new PublicationDetail(
                            CheckpointLayout.relativeName(sequence), null, sequence,
                            "byte-identical frozen content", "different content"));
        }
        try {
            storage.force(target);
            storage.syncDirectory(directory);
        } catch (IOException exception) {
            throw new PublicationException(
                    PublicationFailure.AMBIGUOUS_DURABLE_OUTCOME,
                    "The identical final checkpoint could not be confirmed durable",
                    new PublicationDetail(
                            CheckpointLayout.relativeName(sequence), null, sequence,
                            "a confirmed generation", "unknown"),
                    exception);
        }
        return target;
    }
}
