package org.ozim.db.internal.engine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.internal.storage.log.SegmentLayout;
import org.ozim.db.internal.storage.publication.CheckpointLayout;
import org.ozim.db.internal.storage.publication.PublicationNames;

/**
 * The race-safe classification of a database directory under the Directory
 * Lease.
 *
 * <p>Only the authoritative artifacts, the two layout subdirectories, recognized
 * probe or publication residue, and no unrelated entries are accepted. A
 * directory with a valid manifest reopens; a directory with no authoritative
 * artifact creates; every partial-genesis form fails closed.</p>
 */
final class DirectoryClassifier {

    enum Outcome {
        CREATE,
        REOPEN
    }

    /**
     * The classification of one directory.
     *
     * @param outcome whether the directory is created or reopened
     * @param hasSegments whether any mutation segment exists
     */
    record Result(Outcome outcome, boolean hasSegments) {
    }

    private DirectoryClassifier() {
    }

    static Result classify(Path directory, DurabilityProfile profile) {
        boolean manifestPresent = false;
        boolean mutationsPresent = false;
        boolean checkpointsPresent = false;
        boolean unrelated = false;
        for (String name : names(directory, profile)) {
            Path path = directory.resolve(name);
            if (name.equals(PublicationNames.LOCK)) {
                unrelated |= !regular(path);
            } else if (name.equals(PublicationNames.MANIFEST)) {
                manifestPresent = regular(path);
                unrelated |= !manifestPresent;
            } else if (name.equals(PublicationNames.MUTATIONS)) {
                mutationsPresent = Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS);
                unrelated |= !mutationsPresent;
            } else if (name.equals(PublicationNames.CHECKPOINTS)) {
                checkpointsPresent = Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS);
                unrelated |= !checkpointsPresent;
            } else if (PublicationNames.isResidue(name)) {
                unrelated |= !regular(path);
            } else {
                unrelated = true;
            }
        }

        boolean hasSegments = false;
        if (mutationsPresent) {
            for (String name : names(directory.resolve(PublicationNames.MUTATIONS), profile)) {
                Path path = directory.resolve(PublicationNames.MUTATIONS).resolve(name);
                if (SegmentLayout.sequenceOf(path).isPresent()) {
                    hasSegments = true;
                    unrelated |= !regular(path);
                } else if (PublicationNames.isResidue(name)) {
                    unrelated |= !regular(path);
                } else {
                    unrelated = true;
                }
            }
        }

        boolean hasCheckpointGeneration = false;
        if (checkpointsPresent) {
            for (String name : names(directory.resolve(PublicationNames.CHECKPOINTS), profile)) {
                Path path = directory.resolve(PublicationNames.CHECKPOINTS).resolve(name);
                if (CheckpointLayout.sequenceOf(path).isPresent()) {
                    hasCheckpointGeneration = true;
                    unrelated |= !regular(path);
                } else if (PublicationNames.isResidue(name)) {
                    unrelated |= !regular(path);
                } else {
                    unrelated = true;
                }
            }
        }

        if (unrelated) {
            throw EngineFailures.invalidDirectory(
                    directory, "The database directory contains unrelated non-OZimDB entries");
        }
        if (manifestPresent) {
            return new Result(Outcome.REOPEN, hasSegments);
        }
        if (hasSegments) {
            throw EngineFailures.creationIncomplete(
                    directory, "The database directory has mutation history but no MANIFEST", null);
        }
        if (hasCheckpointGeneration) {
            throw EngineFailures.creationIncomplete(
                    directory, "The database directory has a checkpoint but no MANIFEST", null);
        }
        return new Result(Outcome.CREATE, false);
    }

    private static boolean regular(Path path) {
        return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS);
    }

    private static List<String> names(Path directory, DurabilityProfile profile) {
        try (Stream<Path> entries = Files.list(directory)) {
            List<Path> paths = new ArrayList<>(entries.toList());
            paths.sort(Comparator.comparing(path -> path.getFileName().toString()));
            List<String> names = new ArrayList<>(paths.size());
            for (Path path : paths) {
                names.add(path.getFileName().toString());
            }
            return names;
        } catch (IOException exception) {
            throw EngineFailures.ioError(
                    profile, directory, "The database directory could not be listed", exception);
        }
    }
}
