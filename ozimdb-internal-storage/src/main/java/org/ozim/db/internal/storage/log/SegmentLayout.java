package org.ozim.db.internal.storage.log;

import java.nio.file.Path;
import java.util.OptionalLong;

/**
 * The fixed file naming of the version-1 mutation log.
 *
 * <p>Segments live in {@code mutations/} as
 * {@code segment-<16-digit-sequence>.log}. Names are final and contiguous;
 * lower segments become logically sealed when a higher contiguous segment
 * exists and are never renamed, deleted, or rewritten.</p>
 */
public final class SegmentLayout {

    /** The database-relative segment directory name. */
    public static final String DIRECTORY = "mutations";

    private static final String PREFIX = "segment-";
    private static final String SUFFIX = ".log";
    private static final int DIGITS = 16;
    private static final long MAX_SEQUENCE = 9_999_999_999_999_999L;

    private SegmentLayout() {
    }

    /**
     * Returns the segment directory of a database directory.
     *
     * @param databaseDirectory the database directory
     * @return the segment directory
     */
    public static Path directory(Path databaseDirectory) {
        return databaseDirectory.resolve(DIRECTORY);
    }

    /**
     * Returns the file of one segment.
     *
     * @param mutationsDirectory the segment directory
     * @param sequence the segment sequence
     * @return the segment file
     * @throws IllegalArgumentException when the sequence is outside
     *     {@code 1..9999999999999999}
     */
    public static Path fileFor(Path mutationsDirectory, long sequence) {
        requireSequence(sequence);
        String name = PREFIX + pad(sequence) + SUFFIX;
        return mutationsDirectory.resolve(name);
    }

    /**
     * Returns the database-relative form of a segment file.
     *
     * @param sequence the segment sequence
     * @return {@code mutations/segment-<16 digits>.log}
     * @throws IllegalArgumentException when the sequence is outside
     *     {@code 1..9999999999999999}
     */
    public static String relativeName(long sequence) {
        requireSequence(sequence);
        return DIRECTORY + "/" + PREFIX + pad(sequence) + SUFFIX;
    }

    /**
     * Parses the sequence of a segment file name.
     *
     * @param file the candidate file
     * @return the sequence, or empty when the name is not a segment name
     */
    public static OptionalLong sequenceOf(Path file) {
        if (file == null || file.getFileName() == null) {
            return OptionalLong.empty();
        }
        String name = file.getFileName().toString();
        if (!name.startsWith(PREFIX) || !name.endsWith(SUFFIX)) {
            return OptionalLong.empty();
        }
        String digits = name.substring(PREFIX.length(), name.length() - SUFFIX.length());
        if (digits.length() != DIGITS) {
            return OptionalLong.empty();
        }
        for (int index = 0; index < digits.length(); index++) {
            if (digits.charAt(index) < '0' || digits.charAt(index) > '9') {
                return OptionalLong.empty();
            }
        }
        return OptionalLong.of(Long.parseLong(digits));
    }

    /**
     * Returns the greatest representable segment sequence.
     *
     * @return {@code 9999999999999999}
     */
    public static long maximumSequence() {
        return MAX_SEQUENCE;
    }

    private static void requireSequence(long sequence) {
        if (sequence < 1 || sequence > MAX_SEQUENCE) {
            throw new IllegalArgumentException(
                    "A segment sequence is 1.." + MAX_SEQUENCE + " but was " + sequence);
        }
    }

    private static String pad(long sequence) {
        String digits = Long.toString(sequence);
        return "0".repeat(DIGITS - digits.length()) + digits;
    }
}
