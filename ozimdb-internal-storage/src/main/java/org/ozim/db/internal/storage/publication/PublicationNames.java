package org.ozim.db.internal.storage.publication;

import java.util.Optional;
import java.util.UUID;

/**
 * The recognized names of one database directory.
 *
 * <p>The names are format facts. They let creation classify a directory without
 * guessing: only the authoritative artifacts, the two subdirectories, recognized
 * temporary publication files, and retained probe residue are allowed in a
 * database directory.</p>
 */
public final class PublicationNames {

    /** The diagnostic lease-metadata file. */
    public static final String LOCK = "LOCK";

    /** The authoritative publication record. */
    public static final String MANIFEST = "MANIFEST";

    /** The mutation-log segment directory. */
    public static final String MUTATIONS = "mutations";

    /** The checkpoint generation directory. */
    public static final String CHECKPOINTS = "checkpoints";

    private static final String TEMPORARY_TAG = ".tmp-";
    private static final String PROBE_PREFIX = "probe-";

    private PublicationNames() {
    }

    /**
     * Returns the recognized same-directory temporary name of a target.
     *
     * @param targetName the target artifact name
     * @param nonce the unique nonce
     * @return {@code .<target>.tmp-<uuid>}
     * @throws IllegalArgumentException when an argument is null or the target name is empty
     */
    public static String temporaryName(String targetName, UUID nonce) {
        if (targetName == null || targetName.isEmpty()) {
            throw new IllegalArgumentException("A target name is required");
        }
        if (nonce == null) {
            throw new IllegalArgumentException("A temporary nonce is required");
        }
        return "." + targetName + TEMPORARY_TAG + nonce;
    }

    /**
     * Tells whether a name is a recognized temporary publication file.
     *
     * @param name the entry name
     * @return {@code true} for a recognized temporary
     */
    public static boolean isTemporary(String name) {
        if (name == null || name.length() < 2 || name.charAt(0) != '.') {
            return false;
        }
        int index = name.lastIndexOf(TEMPORARY_TAG);
        if (index <= 1) {
            return false;
        }
        return uuid(name.substring(index + TEMPORARY_TAG.length())).isPresent();
    }

    /**
     * Returns the recognized probe target name.
     *
     * @param nonce the unique nonce
     * @return {@code probe-<uuid>}
     * @throws IllegalArgumentException when the nonce is null
     */
    public static String probeName(UUID nonce) {
        if (nonce == null) {
            throw new IllegalArgumentException("A probe nonce is required");
        }
        return PROBE_PREFIX + nonce;
    }

    /**
     * Tells whether a name is a recognized probe target.
     *
     * @param name the entry name
     * @return {@code true} for a recognized probe
     */
    public static boolean isProbe(String name) {
        return name != null
                && name.startsWith(PROBE_PREFIX)
                && uuid(name.substring(PROBE_PREFIX.length())).isPresent();
    }

    /**
     * Tells whether a name is a recognized probe or publication residue.
     *
     * @param name the entry name
     * @return {@code true} for probe residue or a temporary publication file
     */
    public static boolean isResidue(String name) {
        return isProbe(name) || isTemporary(name);
    }

    private static Optional<UUID> uuid(String text) {
        try {
            return Optional.of(UUID.fromString(text));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }
}
