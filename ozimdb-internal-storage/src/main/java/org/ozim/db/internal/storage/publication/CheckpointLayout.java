package org.ozim.db.internal.storage.publication;

import java.nio.file.Path;
import java.util.Locale;
import java.util.OptionalLong;

/**
 * The naming and layout of checkpoint generations.
 *
 * <p>Version 1 fixes the directory {@code checkpoints} and the generation name
 * {@code checkpoint-<16-digit-sequence>.bin}. Generations are unique,
 * immutable, and never renamed.</p>
 */
public final class CheckpointLayout {

    /** The checkpoint generation directory name. */
    public static final String DIRECTORY = PublicationNames.CHECKPOINTS;

    /** The zero-padded sequence width of a generation name. */
    public static final int SEQUENCE_DIGITS = 16;

    private static final String PREFIX = "checkpoint-";
    private static final String SUFFIX = ".bin";
    private static final long MAXIMUM_SEQUENCE = 9_999_999_999_999_999L;

    private CheckpointLayout() {
    }

    /**
     * Returns the greatest sequence representable by the 16-digit final name.
     *
     * @return the maximum generation sequence
     */
    public static long maximumSequence() {
        return MAXIMUM_SEQUENCE;
    }

    /**
     * Returns the checkpoint directory of a database directory.
     *
     * @param databaseDirectory the database directory
     * @return the checkpoint directory
     * @throws IllegalArgumentException when the database directory is null
     */
    public static Path directory(Path databaseDirectory) {
        if (databaseDirectory == null) {
            throw new IllegalArgumentException("A database directory is required");
        }
        return databaseDirectory.resolve(DIRECTORY);
    }

    /**
     * Returns the database-relative generation name of a sequence.
     *
     * @param sequence the checkpoint sequence, at least {@code 1}
     * @return {@code checkpoints/checkpoint-<16-digit-sequence>.bin}
     * @throws IllegalArgumentException when the sequence is outside the representable range
     */
    public static String relativeName(long sequence) {
        requireSequence(sequence);
        return DIRECTORY + "/" + fileName(sequence);
    }

    /**
     * Returns the generation file of a sequence inside a checkpoint directory.
     *
     * @param checkpointsDirectory the checkpoint directory
     * @param sequence the checkpoint sequence, at least {@code 1}
     * @return the generation file
     * @throws IllegalArgumentException when an argument is null or the sequence is outside the range
     */
    public static Path fileFor(Path checkpointsDirectory, long sequence) {
        if (checkpointsDirectory == null) {
            throw new IllegalArgumentException("A checkpoints directory is required");
        }
        return checkpointsDirectory.resolve(fileName(sequence));
    }

    /**
     * Parses the sequence of a generation file name.
     *
     * @param file the file
     * @return the sequence, or empty when the name is not a generation name
     */
    public static OptionalLong sequenceOf(Path file) {
        if (file == null) {
            return OptionalLong.empty();
        }
        String name = file.getFileName() == null ? "" : file.getFileName().toString();
        if (!name.startsWith(PREFIX) || !name.endsWith(SUFFIX)) {
            return OptionalLong.empty();
        }
        String digits = name.substring(PREFIX.length(), name.length() - SUFFIX.length());
        if (digits.length() != SEQUENCE_DIGITS) {
            return OptionalLong.empty();
        }
        for (int index = 0; index < digits.length(); index++) {
            char character = digits.charAt(index);
            if (character < '0' || character > '9') {
                return OptionalLong.empty();
            }
        }
        long sequence = Long.parseLong(digits);
        if (sequence < 1 || sequence > MAXIMUM_SEQUENCE) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(sequence);
    }

    private static String fileName(long sequence) {
        requireSequence(sequence);
        return PREFIX + String.format(Locale.ROOT, "%0" + SEQUENCE_DIGITS + "d", sequence) + SUFFIX;
    }

    private static void requireSequence(long sequence) {
        if (sequence < 1 || sequence > MAXIMUM_SEQUENCE) {
            throw new IllegalArgumentException(
                    "A checkpoint sequence is in 1.." + MAXIMUM_SEQUENCE + " but was " + sequence);
        }
    }
}
