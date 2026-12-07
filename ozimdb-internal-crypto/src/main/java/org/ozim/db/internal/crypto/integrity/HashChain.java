package org.ozim.db.internal.crypto.integrity;

import java.util.UUID;

/**
 * The database-bound SHA-256 commit chain.
 *
 * <p>The chain starts from a domain-separated genesis hash bound to the
 * Database UUID, advances once per committed transaction, continues across
 * segment boundaries, and is untouched by aborts and checkpoints.</p>
 */
public final class HashChain {

    /** The SHA-256 algorithm identifier used for chain heads. */
    public static final int ALGORITHM_ID_SHA256 = 1;

    /** The chain-head length in bytes. */
    public static final int HEAD_LENGTH = Sha256.LENGTH;

    private static final String GENESIS_DOMAIN = "OZimDB/HashChainGenesis/v1";
    private static final String HEAD_DOMAIN = "OZimDB/ChainHead/v1";

    /** The chain head of {@code NONE} mode, stored in the manifest. */
    private static final byte[] NONE_HEAD = new byte[HEAD_LENGTH];

    private HashChain() {
    }

    /**
     * Computes the genesis chain head of a database.
     *
     * @param databaseUuid the database identity
     * @return the 32-byte genesis head
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     */
    public static byte[] genesis(UUID databaseUuid) {
        if (databaseUuid == null) {
            throw new IllegalArgumentException("Database UUID cannot be null");
        }
        return Sha256.digest(new ByteWriter()
                .domain(GENESIS_DOMAIN)
                .uuid(databaseUuid)
                .toByteArray());
    }

    /**
     * Advances the chain for one committed transaction.
     *
     * @param previousChainHead the head before this commit, never {@code null}
     * @param databaseUuid the database identity
     * @param formatMajor the storage format major version, exactly {@code 1}
     * @param formatMinor the storage format minor version, exactly {@code 0}
     * @param transactionId the committed transaction identity
     * @param epochSeconds the commit timestamp epoch seconds
     * @param nanoseconds the commit timestamp nanoseconds, {@code 0..999999999}
     * @param mutationCount the committed net mutation count
     * @param mutationDigest the 32-byte mutation digest
     * @return the 32-byte chain head after this commit
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static byte[] advance(
            byte[] previousChainHead,
            UUID databaseUuid,
            int formatMajor,
            int formatMinor,
            long transactionId,
            long epochSeconds,
            int nanoseconds,
            int mutationCount,
            byte[] mutationDigest) {
        requireHead(previousChainHead, "Previous chain head");
        if (databaseUuid == null) {
            throw new IllegalArgumentException("Database UUID cannot be null");
        }
        requireRange("format major", formatMajor, 0, 0xFF);
        requireRange("format minor", formatMinor, 0, 0xFF);
        if (transactionId <= 0) {
            throw new IllegalArgumentException("A committed transaction identity is positive");
        }
        requireRange("nanoseconds", nanoseconds, 0, 999_999_999);
        if (mutationCount < 0) {
            throw new IllegalArgumentException("A mutation count cannot be negative");
        }
        requireHead(mutationDigest, "Mutation digest");
        return Sha256.digest(new ByteWriter()
                .domain(HEAD_DOMAIN)
                .uuid(databaseUuid)
                .u8(formatMajor)
                .u8(formatMinor)
                .u64(transactionId)
                .i64(epochSeconds)
                .u32(nanoseconds)
                .u32(mutationCount)
                .raw(mutationDigest)
                .raw(previousChainHead)
                .toByteArray());
    }

    /**
     * Returns the manifest chain head stored in {@code NONE} mode.
     *
     * @return a fresh copy of the 32 zero bytes
     */
    public static byte[] noneHead() {
        return NONE_HEAD.clone();
    }

    private static void requireHead(byte[] head, String name) {
        if (head == null || head.length != HEAD_LENGTH) {
            throw new IllegalArgumentException(name + " is exactly " + HEAD_LENGTH + " bytes");
        }
    }

    private static void requireRange(String name, int value, int minimum, int maximum) {
        if (value < minimum || value > maximum) {
            throw new IllegalArgumentException(
                    name + " must be in " + minimum + ".." + maximum + " but was " + value);
        }
    }
}
