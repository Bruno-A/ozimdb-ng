package org.ozim.db.internal.engine;

import java.io.IOException;
import java.nio.file.Path;
import java.util.UUID;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.internal.storage.log.SegmentLayout;
import org.ozim.db.internal.storage.publication.Checkpoint;
import org.ozim.db.internal.storage.publication.CheckpointLayout;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.publication.PublicationDetail;
import org.ozim.db.internal.storage.publication.PublicationException;
import org.ozim.db.internal.storage.publication.PublicationFailure;
import org.ozim.db.internal.storage.publication.PublicationNames;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * The reopened authoritative manifest and the checkpoint it references.
 *
 * <p>Loading is strictly read-only: it decodes both artifacts, validates their
 * exact binding, checks the configured mode and identity, and verifies the
 * signatures in signed mode. It never writes, negotiates, or falls back to
 * another generation.</p>
 *
 * @param databaseUuid the database identity
 * @param integrityMode the fixed integrity mode
 * @param manifest the authoritative manifest
 * @param checkpoint the referenced checkpoint
 * @param manifestFile the manifest artifact
 * @param checkpointFile the referenced checkpoint artifact
 */
record PublishedAuthority(
        UUID databaseUuid,
        IntegrityMode integrityMode,
        Manifest manifest,
        Checkpoint checkpoint,
        Path manifestFile,
        Path checkpointFile) {

    /**
     * Loads and validates the authoritative pair of a database directory.
     *
     * @param directory the database directory
     * @param configured the configured integrity mode
     * @param keys the integrity-key snapshot
     * @param storage the durable-storage seam the verification reads go through
     * @return the validated authority
     * @throws PublicationException when an artifact is missing or invalid
     * @throws org.ozim.db.api.exception.ConfigurationException when the configured mode differs
     * @throws org.ozim.db.api.exception.IntegrityException when a signed artifact cannot be verified
     */
    static PublishedAuthority load(
            Path directory, IntegrityMode configured, IntegrityKeys keys, DurableStorage storage) {
        Path manifestFile = directory.resolve(PublicationNames.MANIFEST);
        Manifest manifest =
                Manifest.decode(read(manifestFile, storage), PublicationNames.MANIFEST);
        Path checkpointFile = CheckpointLayout.fileFor(
                CheckpointLayout.directory(directory), manifest.checkpointSequence());
        Checkpoint checkpoint = Checkpoint.decode(
                read(checkpointFile, storage), CheckpointLayout.relativeName(manifest.checkpointSequence()));
        manifest.requireBinds(checkpoint);
        if (manifest.integrityMode() != configured) {
            throw EngineFailures.integrityMismatch(directory, configured, manifest.integrityMode());
        }
        if (!checkpoint.header().databaseUuid().equals(manifest.databaseUuid())) {
            throw new PublicationException(
                    PublicationFailure.CORRUPTION,
                    "The database UUID differs between the manifest and its checkpoint",
                    new PublicationDetail(
                            PublicationNames.MANIFEST,
                            null,
                            manifest.checkpointSequence(),
                            manifest.databaseUuid().toString(),
                            checkpoint.header().databaseUuid().toString()));
        }
        keys.verify(manifest);
        keys.verify(checkpoint);
        return new PublishedAuthority(
                manifest.databaseUuid(), manifest.integrityMode(), manifest, checkpoint, manifestFile, checkpointFile);
    }

    /**
     * Runs the durability-confirmation pass over the authoritative pair.
     *
     * <p>It re-forces every segment in ascending order, confirms the mutation
     * directory, re-forces the checkpoint, confirms the checkpoint directory,
     * re-forces the manifest, and confirms the database directory. No handle is
     * returned before every barrier succeeds.</p>
     *
     * @param storage the durable-storage seam
     * @param profile the durability profile
     * @param activeSegmentSequence the highest contiguous segment sequence, or {@code 0}
     * @throws org.ozim.db.api.exception.DurabilityException when a barrier cannot be proved
     */
    void confirm(DurableStorage storage, DurabilityProfile profile, long activeSegmentSequence) {
        Path directory = manifestFile.getParent();
        Path mutations = SegmentLayout.directory(directory);
        try {
            for (long sequence = 1; sequence <= activeSegmentSequence; sequence++) {
                storage.force(SegmentLayout.fileFor(mutations, sequence));
            }
            storage.syncDirectory(mutations);
            storage.force(checkpointFile);
            storage.syncDirectory(CheckpointLayout.directory(directory));
            storage.force(manifestFile);
            storage.syncDirectory(directory);
        } catch (IOException exception) {
            throw EngineFailures.ambiguous(
                    profile, directory, "The authoritative artifacts could not be confirmed durable", exception);
        }
    }

    private static byte[] read(Path artifact, DurableStorage storage) {
        try {
            return storage.read(artifact);
        } catch (java.nio.file.NoSuchFileException exception) {
            throw new PublicationException(
                    PublicationFailure.PUBLICATION_FAILED,
                    "The authoritative artifact is missing: " + artifact,
                    new PublicationDetail(
                            artifact.getFileName() == null ? null : artifact.getFileName().toString(),
                            null,
                            null,
                            "the artifact",
                            "absent"),
                    exception);
        } catch (IOException exception) {
            throw new PublicationException(
                    PublicationFailure.IO_ERROR,
                    "The authoritative artifact could not be read: " + artifact,
                    new PublicationDetail(
                            artifact.getFileName() == null ? null : artifact.getFileName().toString(),
                            null,
                            null,
                            "readable bytes",
                            "unreadable"),
                    exception);
        }
    }
}
