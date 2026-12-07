package org.ozim.db.internal.storage.publication;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * Replaces the authoritative {@code MANIFEST} through the durable-storage seam.
 *
 * <p>The sequence is fixed by the Storage Format Contract: write a
 * same-directory temporary, force it, atomically replace {@code MANIFEST}, and
 * synchronize the database directory. There is no copy or delete fallback.</p>
 */
public final class ManifestPublication {

    private ManifestPublication() {
    }

    /**
     * Publishes a manifest as the authoritative {@code MANIFEST}.
     *
     * @param databaseDirectory the database directory
     * @param manifest the encoded manifest
     * @param storage the durable-storage seam
     * @return the authoritative manifest file
     * @throws IllegalArgumentException when an argument is null
     * @throws PublicationException with {@code PUBLICATION_FAILED} when the directory is unusable before any
     *     durable effect, or {@code AMBIGUOUS_DURABLE_OUTCOME} when a durable operation cannot be proved
     */
    public static Path replace(Path databaseDirectory, Manifest manifest, DurableStorage storage) {
        if (databaseDirectory == null || manifest == null || storage == null) {
            throw new IllegalArgumentException("The database directory, manifest, and storage are required");
        }
        if (!Files.isDirectory(databaseDirectory)) {
            throw new PublicationException(
                    PublicationFailure.PUBLICATION_FAILED,
                    "The database directory does not exist: " + databaseDirectory,
                    new PublicationDetail(
                            PublicationNames.MANIFEST,
                            null,
                            manifest.checkpointSequence(),
                            "a directory",
                            "absent"));
        }
        Path target = databaseDirectory.resolve(PublicationNames.MANIFEST);
        String temporary = PublicationNames.temporaryName(PublicationNames.MANIFEST, UUID.randomUUID());
        PublicationSequence.publish(
                databaseDirectory.resolve(temporary),
                target,
                databaseDirectory,
                manifest.encoded(),
                storage,
                new PublicationDetail(
                        PublicationNames.MANIFEST,
                        null,
                        manifest.checkpointSequence(),
                        "a durable manifest",
                        "unknown"));
        return target;
    }
}
